package com.waste.wastemanagement.controller;

import com.waste.wastemanagement.dto.ComplaintDTO;
import com.waste.wastemanagement.model.AppUser;
import com.waste.wastemanagement.model.Coupon;
import com.waste.wastemanagement.model.CouponRedemption;
import com.waste.wastemanagement.model.WorkerLocation;
import com.waste.wastemanagement.repository.WorkerLocationRepository;
import com.waste.wastemanagement.service.BinService;
import com.waste.wastemanagement.service.ComplaintService;
import com.waste.wastemanagement.service.RewardsService;
import com.waste.wastemanagement.service.UserService;
import com.waste.wastemanagement.service.WorkerLocationService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

// This is the main data API controller that the Vue frontend uses
// All endpoints are under /api to clearly separate them from the old Thymeleaf routes
@RestController
@RequestMapping("/api")
public class ApiController {

    private final ComplaintService complaintService;
    private final UserService userService;
    private final WorkerLocationService locationService;
    private final WorkerLocationRepository locationRepository;
    private final RewardsService rewardsService;
    private final BinService binService;

    public ApiController(ComplaintService complaintService,
                         UserService userService,
                         WorkerLocationService locationService,
                         WorkerLocationRepository locationRepository,
                         RewardsService rewardsService,
                         BinService binService) {
        this.complaintService = complaintService;
        this.userService = userService;
        this.locationService = locationService;
        this.locationRepository = locationRepository;
        this.rewardsService = rewardsService;
        this.binService = binService;
    }

    // ─────────────────────────────────────────────────────────
    // CITIZEN (USER role)
    // ─────────────────────────────────────────────────────────

    // POST /api/complaints
    // Citizen submits a waste complaint (merges into open task within 50 m with same wasteType)
    // Body: { userName, location, issue, wasteType, latitude, longitude }
    @PostMapping("/complaints")
    public ResponseEntity<?> submitComplaint(@RequestBody Map<String, Object> body,
                                             Authentication authentication) {
        ComplaintDTO dto = new ComplaintDTO();
        String authUser = authentication != null ? authentication.getName() : null;
        dto.setUserName(authUser);
        dto.setIssue(body.get("issue") != null ? body.get("issue").toString() : "");
        dto.setWasteType(body.get("wasteType") != null ? body.get("wasteType").toString() : "MIXED");

        Double lat = parseDouble(body.get("latitude"));
        Double lng = parseDouble(body.get("longitude"));
        dto.setLatitude(lat);
        dto.setLongitude(lng);
        if (body.get("beforePhotoUrl") != null) {
            dto.setBeforePhotoUrl(body.get("beforePhotoUrl").toString());
        }

        String location = body.get("location") != null ? body.get("location").toString() : "";
        if (lat != null && lng != null && !location.contains("GPS:") && !location.contains("Lat:")) {
            location += " (Lat: " + lat + ", Lng: " + lng + ")";
        }
        dto.setLocation(location);

        ComplaintService.SubmitResult result;
        try {
            result = complaintService.submitOrMergeComplaint(dto, authUser);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
        ComplaintDTO saved = result.complaint();
        String message = result.merged()
                ? "Added to an existing nearby report (" + saved.getReportCount() + " people reported this)"
                : "Complaint submitted successfully";

        return ResponseEntity.ok(Map.of(
                "success", true,
                "merged", result.merged(),
                "reportCount", saved.getReportCount(),
                "priority", saved.getPriority(),
                "complaint", saved,
                "message", message
        ));
    }

    // GET /api/my-complaints
    // Returns all complaints reported by the currently logged-in citizen (including merged ones)
    @GetMapping("/my-complaints")
    public ResponseEntity<List<ComplaintDTO>> getMySubmittedComplaints(Authentication authentication) {
        return ResponseEntity.ok(complaintService.getComplaintsByReporter(authentication.getName()));
    }

    // POST /api/complaints/{id}/confirm
    // Reporting citizen confirms the cleanup
    @PostMapping("/complaints/{id}/confirm")
    public ResponseEntity<?> confirmComplaint(@PathVariable String id, Authentication authentication) {
        try {
            ComplaintDTO updated = complaintService.confirmCleaned(id, authentication.getName());
            return ResponseEntity.ok(Map.of("success", true, "complaint", updated));
        } catch (SecurityException e) {
            return ResponseEntity.status(403).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    // POST /api/complaints/{id}/reopen
    // Reporting citizen reopens the complaint with a reason
    @PostMapping("/complaints/{id}/reopen")
    public ResponseEntity<?> reopenComplaint(@PathVariable String id,
                                             @RequestBody Map<String, String> body,
                                             Authentication authentication) {
        try {
            ComplaintDTO updated = complaintService.reopenComplaint(
                    id, authentication.getName(), body.get("reason"));
            return ResponseEntity.ok(Map.of("success", true, "complaint", updated));
        } catch (SecurityException e) {
            return ResponseEntity.status(403).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    private Double parseDouble(Object value) {
        if (value == null) return null;
        if (value instanceof Number n) return n.doubleValue();
        String s = value.toString().trim();
        if (s.isEmpty()) return null;
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ─────────────────────────────────────────────────────────
    // ADMIN role
    // ─────────────────────────────────────────────────────────

    // GET /api/admin/complaints
    // Returns all complaints in the system
    @GetMapping("/admin/complaints")
    public ResponseEntity<List<ComplaintDTO>> getAllComplaints() {
        return ResponseEntity.ok(complaintService.getAllComplaints());
    }

    // GET /api/admin/workers
    // Returns all users with WORKER role
    @GetMapping("/admin/workers")
    public ResponseEntity<List<AppUser>> getAllWorkers() {
        return ResponseEntity.ok(userService.getAllWorkers());
    }

    // POST /api/admin/assign
    // Assigns a worker to a complaint
    // Body: { complaintId, workerName }
    @PostMapping("/admin/assign")
    public ResponseEntity<?> assignWorker(@RequestBody Map<String, String> body) {
        complaintService.assignWorker(body.get("complaintId"), body.get("workerName"));
        return ResponseEntity.ok(Map.of("success", true));
    }

    // GET /api/admin/worker/{username}/locations
    // Returns location history for a specific worker (shown on the GPS map page)
    @GetMapping("/admin/worker/{username}/locations")
    public ResponseEntity<List<WorkerLocation>> getWorkerLocations(@PathVariable String username) {
        List<WorkerLocation> locations = locationRepository
                .findTop10ByWorkerUsernameOrderByTimestampDesc(username);
        return ResponseEntity.ok(locations);
    }

    // GET /api/admin/workers/locations
    // Returns the latest GPS position for every worker (used by 3D city map)
    @GetMapping("/admin/workers/locations")
    public ResponseEntity<List<Map<String, Object>>> getAllWorkersLatestLocations() {
        List<AppUser> workers = userService.getAllWorkers();
        List<Map<String, Object>> result = new java.util.ArrayList<>();
        for (AppUser w : workers) {
            List<WorkerLocation> recent = locationRepository
                    .findTop10ByWorkerUsernameOrderByTimestampDesc(w.getUsername());
            if (!recent.isEmpty()) {
                WorkerLocation latest = recent.get(0);
                result.add(Map.of(
                        "username", w.getUsername(),
                        "displayName", w.getDisplayName() != null ? w.getDisplayName() : w.getUsername(),
                        "latitude", latest.getLatitude(),
                        "longitude", latest.getLongitude(),
                        "timestamp", latest.getTimestamp() != null ? latest.getTimestamp().toString() : ""
                ));
            }
        }
        return ResponseEntity.ok(result);
    }

    // ─────────────────────────────────────────────────────────
    // WORKER role
    // ─────────────────────────────────────────────────────────

    // GET /api/worker/complaints
    // Returns complaints assigned to the currently logged-in worker
    @GetMapping("/worker/complaints")
    public ResponseEntity<List<ComplaintDTO>> getMyComplaints(Authentication authentication) {
        String workerName = authentication.getName();
        return ResponseEntity.ok(complaintService.getComplaintsByWorker(workerName));
    }

    // POST /api/worker/clean
    // Worker must upload an after photo and be within 100 m of the task (checked on server)
    // Body: { complaintId, afterPhotoUrl, lat, lng }
    @PostMapping("/worker/clean")
    public ResponseEntity<?> markCleaned(@RequestBody Map<String, Object> body, Authentication authentication) {
        try {
            String id = body.get("complaintId") != null ? body.get("complaintId").toString() : null;
            String afterPhotoUrl = body.get("afterPhotoUrl") != null ? body.get("afterPhotoUrl").toString() : null;
            Double workerLat = parseDouble(body.get("lat"));
            Double workerLng = parseDouble(body.get("lng"));
            ComplaintDTO updated = complaintService.markCleanedWithVerification(
                    id, afterPhotoUrl, workerLat, workerLng, authentication.getName());
            return ResponseEntity.ok(Map.of("success", true, "complaint", updated));
        } catch (SecurityException e) {
            return ResponseEntity.status(403).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    // ─────────────────────────────────────────────────────────
    // GREEN POINTS REWARDS (authenticated users)
    // ─────────────────────────────────────────────────────────

    // GET /api/rewards
    @GetMapping("/rewards")
    public ResponseEntity<Map<String, Object>> getRewards(Authentication authentication) {
        return ResponseEntity.ok(rewardsService.getUserRewardsSummary(authentication.getName()));
    }

    // POST /api/rewards/redeem
    // Body: { couponId }
    @PostMapping("/rewards/redeem")
    public ResponseEntity<?> redeemCoupon(@RequestBody Map<String, String> body,
                                          Authentication authentication) {
        try {
            CouponRedemption r = rewardsService.redeemCoupon(authentication.getName(), body.get("couponId"));
            return ResponseEntity.ok(Map.of("success", true, "redemption", r));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    // ─────────────────────────────────────────────────────────
    // CANTEEN role
    // ─────────────────────────────────────────────────────────

    // POST /api/canteen/redeem
    // Body: { code }
    @PostMapping("/canteen/redeem")
    public ResponseEntity<?> consumeCouponCode(@RequestBody Map<String, String> body,
                                               Authentication authentication) {
        try {
            CouponRedemption used = rewardsService.consumeCode(body.get("code"), authentication.getName());
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "couponName", used.getCouponName(),
                    "code", used.getCode(),
                    "cost", used.getCost(),
                    "usedAt", used.getUsedAt().toString(),
                    "message", "Coupon marked as used"
            ));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    // ─────────────────────────────────────────────────────────
    // ADMIN: Reject report, Coupons, and CANTEEN account creation
    // ─────────────────────────────────────────────────────────

    // POST /api/admin/reject
    // Body: { complaintId, reason }
    @PostMapping("/admin/reject")
    public ResponseEntity<?> rejectComplaint(@RequestBody Map<String, String> body) {
        int reversed = complaintService.rejectComplaint(body.get("complaintId"), body.get("reason"));
        return ResponseEntity.ok(Map.of("success", true, "reversedPoints", reversed));
    }

    // GET /api/admin/coupons
    @GetMapping("/admin/coupons")
    public ResponseEntity<List<Coupon>> getAdminCoupons() {
        return ResponseEntity.ok(rewardsService.getAllCoupons());
    }

    // POST /api/admin/coupons
    @PostMapping("/admin/coupons")
    public ResponseEntity<?> createCoupon(@RequestBody Coupon coupon) {
        try {
            return ResponseEntity.ok(rewardsService.saveCoupon(coupon));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    // PUT /api/admin/coupons/{id}
    @PutMapping("/admin/coupons/{id}")
    public ResponseEntity<?> updateCoupon(@PathVariable String id, @RequestBody Map<String, Object> body) {
        try {
            return ResponseEntity.ok(rewardsService.updateCoupon(id, body));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    // POST /api/admin/users/canteen
    // Body: { username, password, displayName }
    @PostMapping("/admin/users/canteen")
    public ResponseEntity<?> createCanteenAccount(@RequestBody Map<String, String> body) {
        try {
            AppUser created = userService.createCanteenUser(
                    body.get("username"),
                    body.get("password"),
                    body.get("displayName"));
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "username", created.getUsername(),
                    "role", created.getRole()
            ));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    // ─────────────────────────────────────────────────────────
    // ADMIN: Simulated Smart Bin Overflow Prediction
    // ─────────────────────────────────────────────────────────

    // GET /api/admin/bins
    @GetMapping("/admin/bins")
    public ResponseEntity<List<Map<String, Object>>> getBins() {
        return ResponseEntity.ok(binService.getAllBinPredictions());
    }

    // POST /api/admin/bins/{binId}/reading
    // Body: { fillPercent, emptied }
    @PostMapping("/admin/bins/{binId}/reading")
    public ResponseEntity<?> addBinReading(@PathVariable String binId,
                                           @RequestBody Map<String, Object> body) {
        try {
            boolean emptied = Boolean.TRUE.equals(body.get("emptied"))
                    || "true".equalsIgnoreCase(String.valueOf(body.get("emptied")));
            Double fill = parseDouble(body.get("fillPercent"));
            double fillVal = fill != null ? fill : 0.0;
            return ResponseEntity.ok(binService.addReading(binId, fillVal, emptied));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    // POST /api/worker/location
    // Worker's browser sends GPS coordinates every 30 seconds
    // Body: { lat, lng }
    @PostMapping("/worker/location")
    public ResponseEntity<?> updateLocation(@RequestBody Map<String, Double> body,
                                             Authentication authentication) {
        Double lat = body.get("lat");
        Double lng = body.get("lng");
        if (lat == null || lng == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "lat and lng are required"));
        }
        locationService.saveLocation(authentication.getName(), lat, lng);
        return ResponseEntity.ok(Map.of("success", true));
    }
}
