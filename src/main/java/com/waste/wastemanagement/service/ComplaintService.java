package com.waste.wastemanagement.service;

import java.util.ArrayList;
import java.util.List;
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

        if (dto.getLatitude() != null && dto.getLongitude() != null) {
            List<Complaint> candidates = repository.findByStatusNotAndWasteType("CLEANED", wasteType);
            for (Complaint existing : candidates) {
                if (existing.getLatitude() == null || existing.getLongitude() == null) {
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

    // Mark as cleaned - Clear cache when status changes; awards Green Points only when photoVerified is true
    @CacheEvict(value = {"complaints", "worker-complaints"}, allEntries = true)
    public void markCleaned(String id) {
        markCleaned(id, false, null);
    }

    @CacheEvict(value = {"complaints", "worker-complaints"}, allEntries = true)
    public ComplaintDTO markCleaned(String id, boolean photoVerified, String afterPhotoUrl) {
        Complaint c = repository.findById(id).orElseThrow();
        c.setStatus("CLEANED");
        c.setPhotoVerified(photoVerified);
        if (afterPhotoUrl != null && !afterPhotoUrl.isBlank()) {
            c.setAfterPhotoUrl(afterPhotoUrl);
        }
        if (photoVerified) {
            rewardsService.awardForVerifiedComplaint(c);
        }
        Complaint saved = repository.save(c);
        return convertToDTO(saved);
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
        return wasteType.trim().toUpperCase();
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

    public static double haversineMeters(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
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
        dto.setAfterPhotoUrl(complaint.getAfterPhotoUrl());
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
        return complaint;
    }
}
