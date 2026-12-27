package com.waste.wastemanagement.service;

import com.waste.wastemanagement.model.AppUser;
import com.waste.wastemanagement.model.Complaint;
import com.waste.wastemanagement.model.Coupon;
import com.waste.wastemanagement.model.CouponRedemption;
import com.waste.wastemanagement.model.PointLedger;
import com.waste.wastemanagement.repository.CouponRedemptionRepository;
import com.waste.wastemanagement.repository.CouponRepository;
import com.waste.wastemanagement.repository.PointLedgerRepository;
import com.waste.wastemanagement.repository.UserRepository;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class RewardsService {

    public static final int PRIMARY_REPORT_POINTS = 10;
    public static final int MERGED_REPORT_POINTS = 3;
    public static final int MAX_REWARDED_REPORTS_PER_DAY = 3;
    public static final int COUPON_TTL_HOURS = 24;

    private static final String REASON_PRIMARY = "REPORT_VERIFIED_PRIMARY";
    private static final String REASON_MERGED = "REPORT_VERIFIED_MERGED";
    private static final String REASON_REVERSAL = "REPORT_REJECTED_REVERSAL";
    private static final String REASON_REDEEM = "COUPON_REDEEMED";
    private static final String REASON_REFUND = "COUPON_EXPIRED_REFUND";
    private static final List<String> EARN_REASONS = List.of(REASON_PRIMARY, REASON_MERGED);

    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final MongoTemplate mongoTemplate;
    private final UserRepository userRepository;
    private final PointLedgerRepository ledgerRepository;
    private final CouponRepository couponRepository;
    private final CouponRedemptionRepository redemptionRepository;

    public RewardsService(MongoTemplate mongoTemplate,
                          UserRepository userRepository,
                          PointLedgerRepository ledgerRepository,
                          CouponRepository couponRepository,
                          CouponRedemptionRepository redemptionRepository) {
        this.mongoTemplate = mongoTemplate;
        this.userRepository = userRepository;
        this.ledgerRepository = ledgerRepository;
        this.couponRepository = couponRepository;
        this.redemptionRepository = redemptionRepository;
    }

    // ─────────────────────────────────────────────────────────
    // EARNING & REVERSAL
    // ─────────────────────────────────────────────────────────

    /**
     * Awards Green Points only when a task is CLEANED with photo proof.
     * Primary reporter gets 10 pts, merged reporters get 3 pts each.
     * Enforces: once per task per user, max 3 rewarded reports per user per day.
     */
    public void awardForVerifiedComplaint(Complaint complaint) {
        if (complaint == null || !complaint.isPhotoVerified() || complaint.isRewardsProcessed()) {
            return;
        }
        if (!"CLEANED".equals(complaint.getStatus())) {
            return;
        }

        List<String> reporters = complaint.getReporters() != null && !complaint.getReporters().isEmpty()
                ? complaint.getReporters()
                : (complaint.getUserName() != null ? List.of(complaint.getUserName()) : List.of());

        String today = LocalDate.now().toString();
        String yearMonth = YearMonth.now().toString();

        for (int i = 0; i < reporters.size(); i++) {
            String username = reporters.get(i);
            if (username == null || username.isBlank()) continue;

            // Only award if the account exists in our system
            AppUser existing = userRepository.findByUsername(username);
            if (existing == null) continue;

            // Once per task per user
            if (ledgerRepository.existsByUsernameAndReferenceIdAndReasonIn(
                    username, complaint.getId(), EARN_REASONS)) {
                continue;
            }

            // Maximum 3 rewarded reports per user per day
            long awardedToday = ledgerRepository.countByUsernameAndAwardDateAndReasonIn(
                    username, today, EARN_REASONS);
            if (awardedToday >= MAX_REWARDED_REPORTS_PER_DAY) {
                continue;
            }

            int points = (i == 0) ? PRIMARY_REPORT_POINTS : MERGED_REPORT_POINTS;
            String reason = (i == 0) ? REASON_PRIMARY : REASON_MERGED;
            String desc = (i == 0)
                    ? "Verified cleanup report (" + complaint.getWasteType() + ")"
                    : "Verified merged duplicate report (" + complaint.getWasteType() + ")";

            applyPointChange(username, points, reason, desc, complaint.getId(), today, yearMonth);
        }

        complaint.setRewardsProcessed(true);
    }

    /**
     * Reverses any previously awarded points when an admin rejects a fake report.
     */
    public int reversePointsForRejectedComplaint(String complaintId, String rejectionReason) {
        List<PointLedger> entries = ledgerRepository.findByReferenceId(complaintId);
        int totalReversed = 0;
        String today = LocalDate.now().toString();
        String yearMonth = YearMonth.now().toString();

        for (PointLedger entry : entries) {
            if (!EARN_REASONS.contains(entry.getReason())) continue;
            if (ledgerRepository.existsByUsernameAndReferenceIdAndReason(
                    entry.getUsername(), complaintId, REASON_REVERSAL)) {
                continue;
            }

            int reversal = -entry.getDelta();
            String desc = "Points reversed — report rejected" +
                    (rejectionReason != null && !rejectionReason.isBlank() ? ": " + rejectionReason : "");
            applyPointChange(entry.getUsername(), reversal, REASON_REVERSAL, desc, complaintId, today, yearMonth);
            totalReversed += entry.getDelta();
        }
        return totalReversed;
    }

    private int applyPointChange(String username, int delta, String reason,
                                 String description, String referenceId,
                                 String awardDate, String yearMonth) {
        Query q = Query.query(Criteria.where("username").is(username));
        Update u = new Update().inc("greenPoints", delta);
        AppUser updated = mongoTemplate.findAndModify(
                q, u, FindAndModifyOptions.options().returnNew(true), AppUser.class);
        int balanceAfter = updated != null ? updated.getGreenPoints() : 0;

        PointLedger ledger = new PointLedger();
        ledger.setUsername(username);
        ledger.setDelta(delta);
        ledger.setBalanceAfter(balanceAfter);
        ledger.setReason(reason);
        ledger.setDescription(description);
        ledger.setReferenceId(referenceId);
        ledger.setAwardDate(awardDate);
        ledger.setYearMonth(yearMonth);
        ledger.setCreatedAt(LocalDateTime.now());
        ledgerRepository.save(ledger);

        return balanceAfter;
    }

    // ─────────────────────────────────────────────────────────
    // EXPIRY & REFUNDS
    // ─────────────────────────────────────────────────────────

    /**
     * Atomically transitions expired ACTIVE redemptions to EXPIRED_REFUNDED and refunds points.
     * Safe to invoke concurrently: only the caller winning findAndModify issues the refund.
     */
    public int expireAndRefundOverdueCoupons() {
        LocalDateTime now = LocalDateTime.now();
        List<CouponRedemption> overdue = redemptionRepository.findByStatusAndExpiresAtBefore("ACTIVE", now);
        int refundedCount = 0;

        for (CouponRedemption candidate : overdue) {
            Query q = Query.query(
                    Criteria.where("id").is(candidate.getId())
                            .and("status").is("ACTIVE")
                            .and("expiresAt").lte(now));
            Update u = new Update()
                    .set("status", "EXPIRED_REFUNDED")
                    .set("refundedAt", now);

            CouponRedemption transitioned = mongoTemplate.findAndModify(
                    q, u, FindAndModifyOptions.options().returnNew(true), CouponRedemption.class);
            if (transitioned != null) {
                applyPointChange(
                        transitioned.getUsername(),
                        transitioned.getCost(),
                        REASON_REFUND,
                        "Refund for expired coupon: " + transitioned.getCouponName(),
                        transitioned.getId(),
                        LocalDate.now().toString(),
                        YearMonth.now().toString());
                refundedCount++;
            }
        }
        return refundedCount;
    }

    // ─────────────────────────────────────────────────────────
    // SPENDING (ATOMIC)
    // ─────────────────────────────────────────────────────────

    public CouponRedemption redeemCoupon(String username, String couponId) {
        expireAndRefundOverdueCoupons();

        Coupon coupon = couponRepository.findById(couponId)
                .orElseThrow(() -> new IllegalArgumentException("Coupon not found"));
        if (!coupon.isActive()) {
            throw new IllegalStateException("This coupon is no longer available");
        }
        int cost = coupon.getCost();
        if (cost <= 0) {
            throw new IllegalStateException("Invalid coupon cost");
        }

        // Atomic balance check + debit — prevents double-spending
        Query debitQuery = Query.query(
                Criteria.where("username").is(username)
                        .and("greenPoints").gte(cost));
        Update debitUpdate = new Update().inc("greenPoints", -cost);
        AppUser debited = mongoTemplate.findAndModify(
                debitQuery, debitUpdate, FindAndModifyOptions.options().returnNew(true), AppUser.class);
        if (debited == null) {
            throw new IllegalStateException("Insufficient Green Points balance");
        }

        LocalDateTime now = LocalDateTime.now();
        CouponRedemption redemption = new CouponRedemption();
        redemption.setUsername(username);
        redemption.setCouponId(coupon.getId());
        redemption.setCouponName(coupon.getName());
        redemption.setCost(cost);
        redemption.setCode(generateUniqueCode());
        redemption.setStatus("ACTIVE");
        redemption.setCreatedAt(now);
        redemption.setExpiresAt(now.plusHours(COUPON_TTL_HOURS));
        CouponRedemption saved = redemptionRepository.save(redemption);

        PointLedger ledger = new PointLedger();
        ledger.setUsername(username);
        ledger.setDelta(-cost);
        ledger.setBalanceAfter(debited.getGreenPoints());
        ledger.setReason(REASON_REDEEM);
        ledger.setDescription("Redeemed coupon: " + coupon.getName() + " (" + saved.getCode() + ")");
        ledger.setReferenceId(saved.getId());
        ledger.setAwardDate(LocalDate.now().toString());
        ledger.setYearMonth(YearMonth.now().toString());
        ledger.setCreatedAt(now);
        ledgerRepository.save(ledger);

        return saved;
    }

    /**
     * Atomically marks a one-time coupon code as USED (CANTEEN role only).
     */
    public CouponRedemption consumeCode(String rawCode, String canteenUsername) {
        expireAndRefundOverdueCoupons();

        String code = rawCode != null ? rawCode.trim().toUpperCase() : "";
        if (code.isEmpty()) {
            throw new IllegalArgumentException("Coupon code is required");
        }

        LocalDateTime now = LocalDateTime.now();
        Query q = Query.query(
                Criteria.where("code").is(code)
                        .and("status").is("ACTIVE")
                        .and("expiresAt").gt(now));
        Update u = new Update()
                .set("status", "USED")
                .set("usedAt", now)
                .set("usedBy", canteenUsername);

        CouponRedemption used = mongoTemplate.findAndModify(
                q, u, FindAndModifyOptions.options().returnNew(true), CouponRedemption.class);
        if (used != null) {
            return used;
        }

        CouponRedemption existing = redemptionRepository.findByCode(code);
        if (existing == null) {
            throw new IllegalArgumentException("Invalid coupon code");
        }
        if ("USED".equals(existing.getStatus())) {
            throw new IllegalStateException("This code has already been used");
        }
        throw new IllegalStateException("This code has expired and points were refunded");
    }

    private String generateUniqueCode() {
        for (int attempt = 0; attempt < 10; attempt++) {
            StringBuilder sb = new StringBuilder("ECO-");
            for (int i = 0; i < 8; i++) {
                sb.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
            }
            String candidate = sb.toString();
            if (redemptionRepository.findByCode(candidate) == null) {
                return candidate;
            }
        }
        throw new IllegalStateException("Could not generate unique coupon code");
    }

    // ─────────────────────────────────────────────────────────
    // QUERIES, BADGES & LEADERBOARD
    // ─────────────────────────────────────────────────────────

    public Map<String, Object> getUserRewardsSummary(String username) {
        expireAndRefundOverdueCoupons();

        AppUser user = userRepository.findByUsername(username);
        int balance = user != null ? user.getGreenPoints() : 0;
        List<PointLedger> history = ledgerRepository.findByUsernameOrderByCreatedAtDesc(username);
        List<CouponRedemption> redemptions = redemptionRepository.findByUsernameOrderByCreatedAtDesc(username);
        List<Coupon> coupons = couponRepository.findByActiveTrueOrderByCostAsc();

        long verifiedCount = history.stream()
                .filter(h -> EARN_REASONS.contains(h.getReason()))
                .count();
        int totalEarned = history.stream()
                .filter(h -> h.getDelta() > 0 && !REASON_REFUND.equals(h.getReason()))
                .mapToInt(PointLedger::getDelta)
                .sum();
        int totalReversed = history.stream()
                .filter(h -> REASON_REVERSAL.equals(h.getReason()))
                .mapToInt(PointLedger::getDelta)
                .sum();
        int netEarned = Math.max(0, totalEarned + totalReversed);

        List<Map<String, Object>> badges = computeBadges(verifiedCount, netEarned);
        long awardedToday = ledgerRepository.countByUsernameAndAwardDateAndReasonIn(
                username, LocalDate.now().toString(), EARN_REASONS);

        Map<String, Object> summary = new HashMap<>();
        summary.put("balance", balance);
        summary.put("awardedToday", awardedToday);
        summary.put("dailyCap", MAX_REWARDED_REPORTS_PER_DAY);
        summary.put("verifiedReports", verifiedCount);
        summary.put("netEarned", netEarned);
        summary.put("badges", badges);
        summary.put("coupons", coupons);
        summary.put("redemptions", redemptions);
        summary.put("history", history);
        summary.put("leaderboard", getMonthlyLeaderboardByDepartment());
        return summary;
    }

    private List<Map<String, Object>> computeBadges(long verifiedReports, int netEarned) {
        List<Map<String, Object>> badges = new ArrayList<>();
        badges.add(Map.of("id", "first_cleanup", "name", "First Cleanup", "rule", "1 verified report", "earned", verifiedReports >= 1));
        badges.add(Map.of("id", "scout", "name", "Ward Scout", "rule", "3 verified reports", "earned", verifiedReports >= 3));
        badges.add(Map.of("id", "champion", "name", "Civic Champion", "rule", "10 verified reports", "earned", verifiedReports >= 10));
        badges.add(Map.of("id", "green_hero", "name", "Green Hero", "rule", "100+ points earned", "earned", netEarned >= 100));
        return badges;
    }

    /**
     * Monthly leaderboard grouped by department. Exposes displayName only (no usernames/emails).
     */
    public Map<String, Object> getMonthlyLeaderboardByDepartment() {
        String ym = YearMonth.now().toString();
        List<PointLedger> entries = ledgerRepository.findByYearMonth(ym);

        Map<String, Integer> pointsByUser = new HashMap<>();
        for (PointLedger e : entries) {
            if (EARN_REASONS.contains(e.getReason()) || REASON_REVERSAL.equals(e.getReason())) {
                pointsByUser.merge(e.getUsername(), e.getDelta(), Integer::sum);
            }
        }

        Map<String, List<Map<String, Object>>> byDept = new HashMap<>();
        Map<String, Integer> deptTotals = new HashMap<>();

        for (Map.Entry<String, Integer> entry : pointsByUser.entrySet()) {
            int pts = entry.getValue();
            if (pts <= 0) continue;
            AppUser u = userRepository.findByUsername(entry.getKey());
            if (u == null) continue;

            String dept = (u.getDepartment() != null && !u.getDepartment().isBlank())
                    ? u.getDepartment() : "General";
            String displayName = (u.getDisplayName() != null && !u.getDisplayName().isBlank())
                    ? u.getDisplayName() : u.getUsername();

            byDept.computeIfAbsent(dept, k -> new ArrayList<>())
                    .add(Map.of("displayName", displayName, "points", pts));
            deptTotals.merge(dept, pts, Integer::sum);
        }

        List<Map<String, Object>> departments = new ArrayList<>();
        for (Map.Entry<String, List<Map<String, Object>>> d : byDept.entrySet()) {
            d.getValue().sort(Comparator.comparingInt(m -> -((Integer) m.get("points"))));
            departments.add(Map.of(
                    "department", d.getKey(),
                    "totalPoints", deptTotals.getOrDefault(d.getKey(), 0),
                    "leaders", d.getValue()
            ));
        }
        departments.sort(Comparator.comparingInt(m -> -((Integer) m.get("totalPoints"))));

        return Map.of("yearMonth", ym, "departments", departments);
    }

    // ─────────────────────────────────────────────────────────
    // ADMIN COUPON MANAGEMENT
    // ─────────────────────────────────────────────────────────

    public List<Coupon> getAllCoupons() {
        return couponRepository.findAllByOrderByCostAsc();
    }

    public Coupon saveCoupon(Coupon coupon) {
        if (coupon.getName() == null || coupon.getName().isBlank()) {
            throw new IllegalArgumentException("Coupon name is required");
        }
        if (coupon.getCost() <= 0) {
            throw new IllegalArgumentException("Coupon cost must be positive");
        }
        return couponRepository.save(coupon);
    }

    public Coupon updateCoupon(String id, Map<String, Object> body) {
        Coupon coupon = couponRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Coupon not found"));
        if (body.get("name") != null) coupon.setName(body.get("name").toString().trim());
        if (body.get("description") != null) coupon.setDescription(body.get("description").toString().trim());
        if (body.get("cost") instanceof Number n) coupon.setCost(n.intValue());
        else if (body.get("cost") != null) coupon.setCost(Integer.parseInt(body.get("cost").toString()));
        if (body.get("active") instanceof Boolean b) coupon.setActive(b);
        return couponRepository.save(coupon);
    }
}
