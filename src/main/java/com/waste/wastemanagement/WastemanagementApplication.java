package com.waste.wastemanagement;

import com.waste.wastemanagement.model.AppUser;
import com.waste.wastemanagement.model.BinReading;
import com.waste.wastemanagement.model.Complaint;
import com.waste.wastemanagement.model.Coupon;
import com.waste.wastemanagement.model.PointLedger;
import com.waste.wastemanagement.model.WorkerLocation;
import com.waste.wastemanagement.repository.BinReadingRepository;
import com.waste.wastemanagement.repository.ComplaintRepository;
import com.waste.wastemanagement.repository.CouponRepository;
import com.waste.wastemanagement.repository.PointLedgerRepository;
import com.waste.wastemanagement.repository.UserRepository;
import com.waste.wastemanagement.repository.WorkerLocationRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

@SpringBootApplication
public class WastemanagementApplication {

    public static void main(String[] args) {
        SpringApplication.run(WastemanagementApplication.class, args);
    }

    // Add demo users and synthetic presentation data when collections are empty
    @Bean
    @ConditionalOnProperty(name = "app.demo.seed.enabled", havingValue = "true")
    CommandLineRunner initUsers(UserRepository userRepository,
                                ComplaintRepository complaintRepository,
                                WorkerLocationRepository workerLocationRepository,
                                CouponRepository couponRepository,
                                PointLedgerRepository pointLedgerRepository,
                                BinReadingRepository binReadingRepository,
                                PasswordEncoder encoder) {
        return args -> {
            seedUser(userRepository, encoder, "admin", "admin123", "ADMIN", "Operations Lead", "Administration", 0);
            seedUser(userRepository, encoder, "worker1", "worker123", "WORKER", "Arjun Crew 1", "Sanitation", 0);
            seedUser(userRepository, encoder, "worker2", "worker123", "WORKER", "Kiran Crew 2", "Sanitation", 0);
            seedUser(userRepository, encoder, "worker3", "worker123", "WORKER", "Ravi Crew 3", "Sanitation", 0);
            seedUser(userRepository, encoder, "canteen1", "canteen123", "CANTEEN", "Main Canteen Counter", "Canteen", 0);
            seedUser(userRepository, encoder, "user1", "user123", "USER", "Yograj D", "CSE (Cyber Security)", 70);
            seedUser(userRepository, encoder, "priya.sharma", "user123", "USER", "Priya Sharma", "CSE (Cyber Security)", 43);
            seedUser(userRepository, encoder, "rahul.verma", "user123", "USER", "Rahul Verma", "ECE", 30);

            if (couponRepository.count() == 0) {
                couponRepository.saveAll(List.of(
                        new Coupon(null, "Canteen Tea", "One hot cup of masala chai or filter coffee at the campus canteen", 30, true),
                        new Coupon(null, "Cold Coffee", "Chilled campus cold coffee voucher", 45, true),
                        new Coupon(null, "Campus Snack", "Samosa, puff, or veg sandwich combo", 60, true)
                ));
            }

            if (pointLedgerRepository.count() == 0) {
                String today = LocalDate.now().toString();
                String ym = YearMonth.now().toString();
                LocalDateTime now = LocalDateTime.now();
                pointLedgerRepository.saveAll(List.of(
                        new PointLedger(null, "user1", 10, 70, "REPORT_VERIFIED_PRIMARY", "Verified cleanup report (PLASTIC)", "seed-1", today, ym, now.minusDays(1)),
                        new PointLedger(null, "user1", 60, 60, "REPORT_VERIFIED_PRIMARY", "Verified cleanup history (6 reports)", "seed-2", today, ym, now.minusDays(3)),
                        new PointLedger(null, "priya.sharma", 40, 40, "REPORT_VERIFIED_PRIMARY", "Verified cleanup history (4 reports)", "seed-3", today, ym, now.minusDays(2)),
                        new PointLedger(null, "priya.sharma", 3, 43, "REPORT_VERIFIED_MERGED", "Verified merged duplicate report", "seed-4", today, ym, now.minusDays(1)),
                        new PointLedger(null, "rahul.verma", 30, 30, "REPORT_VERIFIED_PRIMARY", "Verified cleanup history (3 reports)", "seed-5", today, ym, now.minusDays(2))
                ));
            }

            if (complaintRepository.count() == 0) {
                complaintRepository.saveAll(List.of(
                        new Complaint(null, "priya.sharma", "MG Road Metro Gate 2 (GPS: 12.9756, 77.6066)",
                                "Smart bin #104 at 98% capacity — organic & plastic overflow near pedestrian crossing",
                                "NEW", null, "ORGANIC", 12.9756, 77.6066, List.of("priya.sharma"), "NORMAL", false, null, null, null, null, null, false, null),
                        new Complaint(null, "rahul.verma", "Indiranagar 100ft Rd (GPS: 12.9784, 77.6408)",
                                "Illegal construction debris & mixed waste dumped beside transformer",
                                "NEW", null, "CONSTRUCTION", 12.9784, 77.6408, List.of("rahul.verma"), "NORMAL", false, null, null, null, null, null, false, null),
                        new Complaint(null, "user1", "Koramangala 4th Block (GPS: 12.9352, 77.6245)",
                                "E-waste & broken streetlamp batteries left outside community park",
                                "NEW", null, "E_WASTE", 12.9352, 77.6245, List.of("user1"), "NORMAL", false, null, null, null, null, null, false, null),
                        new Complaint(null, "priya.sharma", "Jayanagar 4th Block Complex (GPS: 12.9250, 77.5938)",
                                "Overflowing dry-waste container emitting foul odor near market entrance",
                                "NEW", null, "PLASTIC", 12.9250, 77.5938, List.of("priya.sharma"), "NORMAL", false, null, null, null, null, null, false, null),
                        new Complaint(null, "rahul.verma", "HSR Layout Sector 2 (GPS: 12.9121, 77.6446)",
                                "Blocked stormwater drain due to accumulated single-use plastic bags",
                                "ASSIGNED", "worker1", "PLASTIC", 12.9121, 77.6446, List.of("rahul.verma", "user1"), "HIGH", false, null, null, null, null, null, false, null),
                        new Complaint(null, "user1", "Whitefield ITPL Main Rd (GPS: 12.9850, 77.7366)",
                                "Commercial food-waste bin sensor offline and overflowing behind tech park",
                                "ASSIGNED", "worker2", "ORGANIC", 12.9850, 77.7366, List.of("user1"), "NORMAL", false, null, null, null, null, null, false, null),
                        new Complaint(null, "priya.sharma", "Malleshwaram 8th Cross (GPS: 13.0031, 77.5643)",
                                "Fallen tree branches mixed with household garbage blocking footpath",
                                "ASSIGNED", "worker3", "MIXED", 13.0031, 77.5643, List.of("priya.sharma"), "NORMAL", false, null, null, null, null, null, false, null),
                        new Complaint(null, "user1", "Cubbon Park North Gate (GPS: 12.9791, 77.5913)",
                                "Recyclable PET bottle bin full after weekend marathon event",
                                "CLEANED", "worker1", "PLASTIC", 12.9791, 77.5913, List.of("user1"), "NORMAL", true, null, null, 24.5, "PENDING", null, true, null),
                        new Complaint(null, "rahul.verma", "BTM Layout 2nd Stage (GPS: 12.9166, 77.6101)",
                                "Medical & bio-hazard packaging improperly discarded near clinic",
                                "CLEANED", "worker2", "MEDICAL", 12.9166, 77.6101, List.of("rahul.verma"), "NORMAL", true, null, null, 18.0, "CONFIRMED", null, true, null),
                        new Complaint(null, "priya.sharma", "Hebbal Flyover Service Rd (GPS: 13.0358, 77.5970)",
                                "Roadside litter pile cleared and sanitized by rapid-response crew",
                                "CLEANED", "worker3", "MIXED", 13.0358, 77.5970, List.of("priya.sharma"), "NORMAL", true, null, null, 31.2, "CONFIRMED", null, true, null)
                ));
            }

            if (workerLocationRepository.count() == 0) {
                LocalDateTime now = LocalDateTime.now();
                workerLocationRepository.saveAll(List.of(
                        // worker1 route (Koramangala -> HSR Layout)
                        new WorkerLocation(null, "worker1", 12.9352, 77.6245, now.minusMinutes(14)),
                        new WorkerLocation(null, "worker1", 12.9310, 77.6290, now.minusMinutes(12)),
                        new WorkerLocation(null, "worker1", 12.9265, 77.6335, now.minusMinutes(10)),
                        new WorkerLocation(null, "worker1", 12.9218, 77.6380, now.minusMinutes(8)),
                        new WorkerLocation(null, "worker1", 12.9170, 77.6415, now.minusMinutes(5)),
                        new WorkerLocation(null, "worker1", 12.9121, 77.6446, now.minusMinutes(1)),

                        // worker2 route (Indiranagar -> Whitefield)
                        new WorkerLocation(null, "worker2", 12.9784, 77.6408, now.minusMinutes(15)),
                        new WorkerLocation(null, "worker2", 12.9802, 77.6650, now.minusMinutes(11)),
                        new WorkerLocation(null, "worker2", 12.9825, 77.6920, now.minusMinutes(7)),
                        new WorkerLocation(null, "worker2", 12.9840, 77.7150, now.minusMinutes(4)),
                        new WorkerLocation(null, "worker2", 12.9850, 77.7366, now.minusMinutes(1)),

                        // worker3 route (Hebbal -> Malleshwaram)
                        new WorkerLocation(null, "worker3", 13.0358, 77.5970, now.minusMinutes(12)),
                        new WorkerLocation(null, "worker3", 13.0250, 77.5860, now.minusMinutes(9)),
                        new WorkerLocation(null, "worker3", 13.0140, 77.5750, now.minusMinutes(5)),
                        new WorkerLocation(null, "worker3", 13.0031, 77.5643, now.minusMinutes(1))
                ));
            }

            if (binReadingRepository.count() == 0) {
                LocalDateTime now = LocalDateTime.now();
                binReadingRepository.saveAll(List.of(
                        // BIN-101: rising rapidly -> full in ~1.2 hours (flagged)
                        new BinReading(null, "BIN-101", "MG Road Metro Gate 2", "ORGANIC", 12.9756, 77.6066, 0, now.minusHours(8), true, true),
                        new BinReading(null, "BIN-101", "MG Road Metro Gate 2", "ORGANIC", 12.9756, 77.6066, 44, now.minusHours(4), false, true),
                        new BinReading(null, "BIN-101", "MG Road Metro Gate 2", "ORGANIC", 12.9756, 77.6066, 88, now, false, true),

                        // BIN-102: rising steadily -> full in ~3.3 hours (flagged)
                        new BinReading(null, "BIN-102", "Koramangala 4th Block", "PLASTIC", 12.9352, 77.6245, 0, now.minusHours(10), true, true),
                        new BinReading(null, "BIN-102", "Koramangala 4th Block", "PLASTIC", 12.9352, 77.6245, 38, now.minusHours(5), false, true),
                        new BinReading(null, "BIN-102", "Koramangala 4th Block", "PLASTIC", 12.9352, 77.6245, 75, now, false, true),

                        // BIN-103: moderate -> full in ~10 hours
                        new BinReading(null, "BIN-103", "Indiranagar 100ft Rd", "MIXED", 12.9784, 77.6408, 0, now.minusHours(12), true, true),
                        new BinReading(null, "BIN-103", "Indiranagar 100ft Rd", "MIXED", 12.9784, 77.6408, 28, now.minusHours(6), false, true),
                        new BinReading(null, "BIN-103", "Indiranagar 100ft Rd", "MIXED", 12.9784, 77.6408, 55, now, false, true),

                        // BIN-104: rising quickly -> full in ~2 hours (flagged)
                        new BinReading(null, "BIN-104", "HSR Layout Sector 2", "PLASTIC", 12.9121, 77.6446, 0, now.minusHours(9), true, true),
                        new BinReading(null, "BIN-104", "HSR Layout Sector 2", "PLASTIC", 12.9121, 77.6446, 41, now.minusHours(4), false, true),
                        new BinReading(null, "BIN-104", "HSR Layout Sector 2", "PLASTIC", 12.9121, 77.6446, 82, now, false, true),

                        // BIN-105: slow fill -> full in ~20 hours
                        new BinReading(null, "BIN-105", "Cubbon Park North Gate", "ORGANIC", 12.9791, 77.5913, 0, now.minusHours(10), true, true),
                        new BinReading(null, "BIN-105", "Cubbon Park North Gate", "ORGANIC", 12.9791, 77.5913, 33, now, false, true),

                        // BIN-106: only 1 reading since emptying -> "not enough data"
                        new BinReading(null, "BIN-106", "Malleshwaram 8th Cross", "E_WASTE", 13.0031, 77.5643, 0, now.minusHours(2), true, true)
                ));
            }
        };
    }

    private void seedUser(UserRepository repo, PasswordEncoder encoder,
                          String username, String rawPassword, String role,
                          String displayName, String department, int greenPoints) {
        AppUser existing = repo.findByUsername(username);
        if (existing == null) {
            repo.save(new AppUser(null, username, encoder.encode(rawPassword), role, displayName, department, greenPoints));
        } else if (existing.getDisplayName() == null || existing.getDepartment() == null) {
            if (existing.getDisplayName() == null) existing.setDisplayName(displayName);
            if (existing.getDepartment() == null) existing.setDepartment(department);
            repo.save(existing);
        }
    }
}
