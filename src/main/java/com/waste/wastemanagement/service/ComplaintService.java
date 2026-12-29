package com.waste.wastemanagement.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import com.waste.wastemanagement.dto.ComplaintDTO;
import com.waste.wastemanagement.model.Complaint;
import com.waste.wastemanagement.repository.ComplaintRepository;

@Service
public class ComplaintService {

    public static final double MERGE_RADIUS_METERS = 50.0;
    public static final double VERIFY_RADIUS_METERS = 100.0;
    private static final int MAX_PHOTO_DATA_URL_LENGTH = 5_500_000; // ~4 MB binary image
    private static final double EARTH_RADIUS_METERS = 6_371_000.0;

    public record SubmitResult(ComplaintDTO complaint, boolean merged) {}

    private final ComplaintRepository repository;
    private final RewardsService rewardsService;

    public ComplaintService(ComplaintRepository repository, RewardsService rewardsService) {
        this.repository = repository;
        this.rewardsService = rewardsService;
    }

    // Legacy entry point (kept for UserController)
    @CacheEvict(value = {"complaints", "worker-complaints"}, allEntries = true)
    public ComplaintDTO saveComplaint(ComplaintDTO complaintDTO) {
        return submitOrMergeComplaint(complaintDTO, complaintDTO.getUserName()).complaint();
    }

    // Save a new complaint or merge into an open task within 50 m with the same wasteType
    @CacheEvict(value = {"complaints", "worker-complaints"}, allEntries = true)
    public SubmitResult submitOrMergeComplaint(ComplaintDTO dto, String reporterUsername) {
        String wasteType = normalizeWasteType(dto.getWasteType());
        String reporter = (reporterUsername != null && !reporterUsername.isBlank())
                ? reporterUsername.trim()
                : dto.getUserName();

        if ((dto.getLatitude() != null || dto.getLongitude() != null)
                && !validCoordinates(dto.getLatitude(), dto.getLongitude())) {
            throw new IllegalArgumentException("Invalid complaint coordinates");
        }
        if (dto.getLatitude() != null && dto.getLongitude() != null) {
            List<Complaint> candidates = repository.findByStatusInAndWasteType(List.of("NEW", "ASSIGNED"), wasteType);
            for (Complaint existing : candidates) {
                if (!validCoordinates(existing.getLatitude(), existing.getLongitude())) {
                    continue;
                }
                double distance = haversineMeters(
                        dto.getLatitude(), dto.getLongitude(),
                        existing.getLatitude(), existing.getLongitude());
                if (distance <= MERGE_RADIUS_METERS) {
                    List<String> reporters = ensureReporters(existing);
                    if (reporter != null && !reporter.isBlank() && !reporters.contains(reporter)) {
                        reporters.add(reporter);
                    }
                    existing.setReporters(reporters);
                    existing.setPriority(computePriority(reporters.size()));
                    Complaint saved = repository.save(existing);
                    return new SubmitResult(convertToDTO(saved), true);
                }
            }
        }

        Complaint complaint = convertToEntity(dto);
        // New reports must not carry client-supplied IDs or worker assignments.
        complaint.setId(null);
        complaint.setAssignedWorker(null);
        complaint.setUserName(reporter);
        complaint.setWasteType(wasteType);
        complaint.setStatus("NEW");
        List<String> reporters = new ArrayList<>();
        if (reporter != null && !reporter.isBlank()) {
            reporters.add(reporter);
        }
        complaint.setReporters(reporters);
        complaint.setPriority(computePriority(reporters.size()));
        Complaint saved = repository.save(complaint);
        return new SubmitResult(convertToDTO(saved), false);
    }

    // Get all complaints - Cache result
    @Cacheable(value = "complaints", key = "'all'")
    public List<ComplaintDTO> getAllComplaints() {
        return repository.findAll().stream()
                .map(this::convertToDTO)
                .collect(Collectors.toList());
    }

    // Get complaints reported by a citizen (including merged duplicate reports)
    public List<ComplaintDTO> getComplaintsByReporter(String username) {
        return repository.findByReportersContainingOrUserName(username, username).stream()
                .map(this::convertToDTO)
                .collect(Collectors.toList());
    }

    // Assign worker - Clear cache when assignment changes
    @CacheEvict(value = {"complaints", "worker-complaints"}, allEntries = true)
    public void assignWorker(String id, String worker) {
        Complaint c = repository.findById(id).orElseThrow();
        c.setAssignedWorker(worker);
        c.setStatus("ASSIGNED");
        repository.save(c);
    }

    // Mark as cleaned with mandatory after photo + server-side 100 m geofence check
    @CacheEvict(value = {"complaints", "worker-complaints"}, allEntries = true)
    public void markCleaned(String id) {
        throw new IllegalStateException("After photo and GPS coordinates are required to mark a task cleaned");
    }

    @CacheEvict(value = {"complaints", "worker-complaints"}, allEntries = true)
    public ComplaintDTO markCleanedWithVerification(String id,
                                                    String afterPhotoUrl,
                                                    Double workerLat,
                                                    Double workerLng,
                                                    String workerUsername) {
        Complaint c = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Complaint not found"));

        if (workerUsername == null || !workerUsername.equals(c.getAssignedWorker())) {
            throw new SecurityException("Only the assigned worker may complete this task");
        }
        if (!"ASSIGNED".equals(c.getStatus())) {
            throw new IllegalStateException("Only assigned tasks can be completed");
        }

        if (afterPhotoUrl == null || afterPhotoUrl.isBlank()) {
            throw new IllegalArgumentException("An after photo is required to complete this task");
        }
        if (!afterPhotoUrl.startsWith("data:image/")) {
            throw new IllegalArgumentException("After photo must be a valid image upload");
        }
        if (afterPhotoUrl.length() > MAX_PHOTO_DATA_URL_LENGTH) {
            throw new IllegalArgumentException("After photo exceeds the maximum allowed size (~4 MB)");
        }

        if (!validCoordinates(c.getLatitude(), c.getLongitude())) {
            throw new IllegalArgumentException("Valid task coordinates are required to verify proximity");
        }
        if (!validCoordinates(workerLat, workerLng)) {
            throw new IllegalArgumentException("Valid worker GPS coordinates are required to verify proximity within 100 m");
        }
        double distanceMeters = haversineMeters(c.getLatitude(), c.getLongitude(), workerLat, workerLng);
        if (distanceMeters > VERIFY_RADIUS_METERS) {
            long rounded = Math.round(distanceMeters);
            throw new IllegalStateException(
                    "You must be within 100 m of the task location (currently " + rounded + " m away)");
        }
        distanceMeters = Math.round(distanceMeters * 10.0) / 10.0;

        c.setStatus("CLEANED");
        c.setPhotoVerified(true);
        c.setAfterPhotoUrl(afterPhotoUrl);
        c.setVerifiedDistanceMeters(distanceMeters);
        c.setCitizenConfirmation("PENDING");
        c.setReopenReason(null);
        rewardsService.awardForVerifiedComplaint(c);

        Complaint saved = repository.save(c);
        return convertToDTO(saved);
    }

    // Reporting citizen confirms cleanup
    @CacheEvict(value = {"complaints", "worker-complaints"}, allEntries = true)
    public ComplaintDTO confirmCleaned(String id, String username) {
        Complaint c = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Complaint not found"));
        ensureReporter(c, username);
        if (!"CLEANED".equals(c.getStatus())) {
            throw new IllegalStateException("Only CLEANED tasks can be confirmed");
        }
        c.setCitizenConfirmation("CONFIRMED");
        return convertToDTO(repository.save(c));
    }

    // Reporting citizen reopens cleanup with a reason
    @CacheEvict(value = {"complaints", "worker-complaints"}, allEntries = true)
    public ComplaintDTO reopenComplaint(String id, String username, String reason) {
        Complaint c = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Complaint not found"));
        ensureReporter(c, username);
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("A reason is required to reopen a report");
        }
        c.setStatus(c.getAssignedWorker() != null && !c.getAssignedWorker().isBlank() ? "ASSIGNED" : "NEW");
        c.setCitizenConfirmation("REOPENED");
        c.setReopenReason(reason.trim());
        return convertToDTO(repository.save(c));
    }

    private void ensureReporter(Complaint c, String username) {
        List<String> reporters = ensureReporters(c);
        boolean isReporter = reporters.contains(username) || username.equals(c.getUserName());
        if (!isReporter) {
            throw new SecurityException("Only a reporting citizen for this task can confirm or reopen it");
        }
    }

    // Admin rejects a fake report and reverses any previously awarded points
    @CacheEvict(value = {"complaints", "worker-complaints"}, allEntries = true)
    public int rejectComplaint(String id, String reason) {
        Complaint c = repository.findById(id).orElseThrow();
        c.setStatus("REJECTED");
        c.setRejectionReason(reason);
        repository.save(c);
        return rewardsService.reversePointsForRejectedComplaint(id, reason);
    }

    // Get complaints assigned to a worker - Cache by worker name
    @Cacheable(value = "worker-complaints", key = "#worker")
    public List<ComplaintDTO> getComplaintsByWorker(String worker) {
        return repository.findByAssignedWorker(worker).stream()
                .map(this::convertToDTO)
                .collect(Collectors.toList());
    }

    private String normalizeWasteType(String wasteType) {
        if (wasteType == null || wasteType.isBlank()) {
            return "MIXED";
        }
        return wasteType.trim().toUpperCase(Locale.ROOT);
    }

    private List<String> ensureReporters(Complaint c) {
        List<String> reporters = c.getReporters() != null ? new ArrayList<>(c.getReporters()) : new ArrayList<>();
        if (reporters.isEmpty() && c.getUserName() != null && !c.getUserName().isBlank()) {
            reporters.add(c.getUserName());
        }
        return reporters;
    }

    private String computePriority(int reportCount) {
        if (reportCount >= 3) return "URGENT";
        if (reportCount == 2) return "HIGH";
        return "NORMAL";
    }

    private static boolean validCoordinates(Double lat, Double lng) {
        return lat != null && lng != null && Double.isFinite(lat) && Double.isFinite(lng)
                && lat >= -90 && lat <= 90 && lng >= -180 && lng <= 180;
    }

    public static double haversineMeters(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double clamped = Math.max(0.0, Math.min(1.0, a));
        double c = 2 * Math.atan2(Math.sqrt(clamped), Math.sqrt(1 - clamped));
        return EARTH_RADIUS_METERS * c;
    }

    private ComplaintDTO convertToDTO(Complaint complaint) {
        ComplaintDTO dto = new ComplaintDTO();
        dto.setId(complaint.getId());
        dto.setUserName(complaint.getUserName());
        dto.setLocation(complaint.getLocation());
        dto.setIssue(complaint.getIssue());
        dto.setStatus(complaint.getStatus());
        dto.setAssignedWorker(complaint.getAssignedWorker());
        dto.setWasteType(complaint.getWasteType() != null ? complaint.getWasteType() : "MIXED");
        dto.setLatitude(complaint.getLatitude());
        dto.setLongitude(complaint.getLongitude());
        List<String> reporters = ensureReporters(complaint);
        dto.setReporters(reporters);
        dto.setReportCount(Math.max(1, reporters.size()));
        dto.setPriority(complaint.getPriority() != null ? complaint.getPriority() : computePriority(reporters.size()));
        dto.setPhotoVerified(complaint.isPhotoVerified());
        dto.setBeforePhotoUrl(complaint.getBeforePhotoUrl());
        dto.setAfterPhotoUrl(complaint.getAfterPhotoUrl());
        dto.setVerifiedDistanceMeters(complaint.getVerifiedDistanceMeters());
        dto.setCitizenConfirmation(complaint.getCitizenConfirmation());
        dto.setReopenReason(complaint.getReopenReason());
        dto.setRewardsProcessed(complaint.isRewardsProcessed());
        dto.setRejectionReason(complaint.getRejectionReason());
        return dto;
    }

    private Complaint convertToEntity(ComplaintDTO dto) {
        Complaint complaint = new Complaint();
        complaint.setId(dto.getId());
        complaint.setUserName(dto.getUserName());
        complaint.setLocation(dto.getLocation());
        complaint.setIssue(dto.getIssue());
        complaint.setStatus(dto.getStatus());
        complaint.setAssignedWorker(dto.getAssignedWorker());
        complaint.setWasteType(dto.getWasteType());
        complaint.setLatitude(dto.getLatitude());
        complaint.setLongitude(dto.getLongitude());
        if (dto.getBeforePhotoUrl() != null && dto.getBeforePhotoUrl().startsWith("data:image/")
                && dto.getBeforePhotoUrl().length() <= MAX_PHOTO_DATA_URL_LENGTH) {
            complaint.setBeforePhotoUrl(dto.getBeforePhotoUrl());
        }
        return complaint;
    }
}
