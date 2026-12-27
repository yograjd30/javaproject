package com.waste.wastemanagement.controller;

import com.waste.wastemanagement.dto.ComplaintDTO;
import com.waste.wastemanagement.model.AppUser;
import com.waste.wastemanagement.model.Coupon;
import com.waste.wastemanagement.model.CouponRedemption;
import com.waste.wastemanagement.model.WorkerLocation;
import com.waste.wastemanagement.repository.WorkerLocationRepository;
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

    public ApiController(ComplaintService complaintService,
                         UserService userService,
                         WorkerLocationService locationService,
                         WorkerLocationRepository locationRepository,
                         RewardsService rewardsService) {
        this.complaintService = complaintService;
        this.userService = userService;
        this.locationService = locationService;
        this.locationRepository = locationRepository;
        this.rewardsService = rewardsService;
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
        String displayName = body.get("userName") != null ? body.get("userName").toString() : authUser;
        dto.setUserName(displayName);
        dto.setIssue(body.get("issue") != null ? body.get("issue").toString() : "");
        dto.setWasteType(body.get("wasteType") != null ? body.get("wasteType").toString() : "MIXED");

        Double lat = parseDouble(body.get("latitude"));
        Double lng = parseDouble(body.get("longitude"));
        dto.setLatitude(lat);
        dto.setLongitude(lng);

        String location = body.get("location") != null ? body.get("location").toString() : "";
        if (lat != null && lng != null && !location.contains("GPS:") && !location.contains("Lat:")) {
            location += " (Lat: " + lat + ", Lng: " + lng + ")";
        }
        dto.setLocation(location);

        ComplaintService.SubmitResult result = complaintService.submitOrMergeComplaint(dto, authUser);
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
    // Worker marks a complaint as cleaned (Green Points awarded only when photoVerified=true)
    // Body: { complaintId, photoVerified, afterPhotoUrl }
    @PostMapping("/worker/clean")
    public ResponseEntity<?> markCleaned(@RequestBody Map<String, Object> body) {
        String id = body.get("complaintId") != null ? body.get("complaintId").toString() : null;
        boolean photoVerified = Boolean.TRUE.equals(body.get("photoVerified"))
                || "true".equalsIgnoreCase(String.valueOf(body.get("photoVerified")));
        String afterPhotoUrl = body.get("afterPhotoUrl") != null ? body.get("afterPhotoUrl").toString() : null;
        ComplaintDTO updated = complaintService.markCleaned(id, photoVerified, afterPhotoUrl);
        return ResponseEntity.ok(Map.of("success", true, "complaint", updated));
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
