package com.waste.wastemanagement;

import com.waste.wastemanagement.model.AppUser;
import com.waste.wastemanagement.model.Complaint;
import com.waste.wastemanagement.model.WorkerLocation;
import com.waste.wastemanagement.repository.ComplaintRepository;
import com.waste.wastemanagement.repository.UserRepository;
import com.waste.wastemanagement.repository.WorkerLocationRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.List;

@SpringBootApplication
public class WastemanagementApplication {

    public static void main(String[] args) {
        SpringApplication.run(WastemanagementApplication.class, args);
    }

    // Add demo users and synthetic presentation data when collections are empty
    @Bean
    CommandLineRunner initUsers(UserRepository userRepository,
                                ComplaintRepository complaintRepository,
                                WorkerLocationRepository workerLocationRepository,
                                PasswordEncoder encoder) {
        return args -> {
            if (userRepository.findByUsername("admin") == null) {
                userRepository.save(new AppUser(null, "admin", encoder.encode("admin123"), "ADMIN"));
            }
            if (userRepository.findByUsername("worker1") == null) {
                userRepository.save(new AppUser(null, "worker1", encoder.encode("worker123"), "WORKER"));
            }
            if (userRepository.findByUsername("worker2") == null) {
                userRepository.save(new AppUser(null, "worker2", encoder.encode("worker123"), "WORKER"));
            }
            if (userRepository.findByUsername("worker3") == null) {
                userRepository.save(new AppUser(null, "worker3", encoder.encode("worker123"), "WORKER"));
            }
            if (userRepository.findByUsername("user1") == null) {
                userRepository.save(new AppUser(null, "user1", encoder.encode("user123"), "USER"));
            }
            if (userRepository.findByUsername("priya.sharma") == null) {
                userRepository.save(new AppUser(null, "priya.sharma", encoder.encode("user123"), "USER"));
            }
            if (userRepository.findByUsername("rahul.verma") == null) {
                userRepository.save(new AppUser(null, "rahul.verma", encoder.encode("user123"), "USER"));
            }

            if (complaintRepository.count() == 0) {
                complaintRepository.saveAll(List.of(
                        new Complaint(null, "priya.sharma", "MG Road Metro Gate 2 (GPS: 12.9756, 77.6066)",
                                "Smart bin #104 at 98% capacity — organic & plastic overflow near pedestrian crossing", "NEW", null),
                        new Complaint(null, "rahul.verma", "Indiranagar 100ft Rd (GPS: 12.9784, 77.6408)",
                                "Illegal construction debris & mixed waste dumped beside transformer", "NEW", null),
                        new Complaint(null, "user1", "Koramangala 4th Block (GPS: 12.9352, 77.6245)",
                                "E-waste & broken streetlamp batteries left outside community park", "NEW", null),
                        new Complaint(null, "priya.sharma", "Jayanagar 4th Block Complex (GPS: 12.9250, 77.5938)",
                                "Overflowing dry-waste container emitting foul odor near market entrance", "NEW", null),
                        new Complaint(null, "rahul.verma", "HSR Layout Sector 2 (GPS: 12.9121, 77.6446)",
                                "Blocked stormwater drain due to accumulated single-use plastic bags", "ASSIGNED", "worker1"),
                        new Complaint(null, "user1", "Whitefield ITPL Main Rd (GPS: 12.9850, 77.7366)",
                                "Commercial food-waste bin sensor offline and overflowing behind tech park", "ASSIGNED", "worker2"),
                        new Complaint(null, "priya.sharma", "Malleshwaram 8th Cross (GPS: 13.0031, 77.5643)",
                                "Fallen tree branches mixed with household garbage blocking footpath", "ASSIGNED", "worker3"),
                        new Complaint(null, "user1", "Cubbon Park North Gate (GPS: 12.9791, 77.5913)",
                                "Recyclable PET bottle bin full after weekend marathon event", "CLEANED", "worker1"),
                        new Complaint(null, "rahul.verma", "BTM Layout 2nd Stage (GPS: 12.9166, 77.6101)",
                                "Medical & bio-hazard packaging improperly discarded near clinic", "CLEANED", "worker2"),
                        new Complaint(null, "priya.sharma", "Hebbal Flyover Service Rd (GPS: 13.0358, 77.5970)",
                                "Roadside litter pile cleared and sanitized by rapid-response crew", "CLEANED", "worker3")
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
        };
    }
}
