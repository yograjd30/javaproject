package com.waste.wastemanagement.service;

import com.waste.wastemanagement.dto.ComplaintDTO;
import com.waste.wastemanagement.model.Complaint;
import com.waste.wastemanagement.repository.ComplaintRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ComplaintServiceTest {
    private static final double LAT = 12.9756, LNG = 77.6066;
    private static final String PHOTO = "data:image/png;base64,dGVzdA==";
    private static final List<String> OPEN = List.of("NEW", "ASSIGNED");
    private ComplaintRepository repository;
    private RewardsService rewards;
    private ComplaintService service;

    @BeforeEach
    void setUp() {
        repository = mock(ComplaintRepository.class);
        rewards = mock(RewardsService.class);
        service = new ComplaintService(repository, rewards);
    }

    private Complaint existing() {
        Complaint c = new Complaint();
        c.setId("task");
        c.setUserName("alice");
        c.setReporters(List.of("alice"));
        c.setWasteType("PLASTIC");
        c.setLatitude(LAT);
        c.setLongitude(LNG);
        c.setStatus("ASSIGNED");
        c.setAssignedWorker("worker1");
        return c;
    }

    private ComplaintDTO report(double lat) {
        ComplaintDTO dto = new ComplaintDTO();
        dto.setUserName("spoofed");
        dto.setLatitude(lat);
        dto.setLongitude(LNG);
        dto.setWasteType("plastic");
        return dto;
    }

    @Test
    void mergesNearbyReportsWithoutCountingSameReporterTwice() {
        Complaint existing = existing();
        when(repository.findByStatusInAndWasteType(OPEN, "PLASTIC")).thenReturn(List.of(existing));
        when(repository.save(any(Complaint.class))).thenAnswer(call -> call.getArgument(0));
        assertTrue(service.submitOrMergeComplaint(report(LAT + 0.0001), "bob").merged());
        var repeat = service.submitOrMergeComplaint(report(LAT + 0.0001), "bob");
        assertEquals(2, repeat.complaint().getReportCount());
        assertEquals("HIGH", repeat.complaint().getPriority());
        assertEquals(List.of("alice", "bob"), repeat.complaint().getReporters());
    }

    @Test
    void doesNotMergeDistantReportOrTrustSpoofedIdentity() {
        when(repository.findByStatusInAndWasteType(OPEN, "PLASTIC")).thenReturn(List.of(existing()));
        when(repository.save(any(Complaint.class))).thenAnswer(call -> call.getArgument(0));
        var result = service.submitOrMergeComplaint(report(LAT + 0.002), "bob");
        assertFalse(result.merged());
        assertEquals("bob", result.complaint().getUserName());
        assertEquals(List.of("bob"), result.complaint().getReporters());
    }

    @Test
    void rejectsNonFiniteOrOutOfRangeReportCoordinates() {
        for (double coordinate : new double[] {Double.NaN, Double.POSITIVE_INFINITY, 91}) {
            assertThrows(IllegalArgumentException.class, () ->
                    service.submitOrMergeComplaint(report(coordinate), "alice"));
        }
        verifyNoInteractions(repository);
    }

    @Test
    void onlyAssignedWorkerCanCompleteAndGpsMustBeValidAndNear() {
        Complaint task = existing();
        when(repository.findById("task")).thenReturn(Optional.of(task));
        assertThrows(SecurityException.class, () ->
                service.markCleanedWithVerification("task", PHOTO, LAT, LNG, "worker2"));
        assertThrows(IllegalArgumentException.class, () ->
                service.markCleanedWithVerification("task", PHOTO, Double.NaN, LNG, "worker1"));
        assertThrows(IllegalStateException.class, () ->
                service.markCleanedWithVerification("task", PHOTO, LAT + 0.002, LNG, "worker1"));
        assertThrows(IllegalArgumentException.class, () ->
                service.markCleanedWithVerification("task", "", LAT, LNG, "worker1"));
        task.setLatitude(null);
        assertThrows(IllegalArgumentException.class, () ->
                service.markCleanedWithVerification("task", PHOTO, LAT, LNG, "worker1"));
        verify(repository, never()).save(any());
        verifyNoInteractions(rewards);
    }

    @Test
    void assignedWorkerNearTaskCanCompleteOnlyOnce() {
        Complaint task = existing();
        when(repository.findById("task")).thenReturn(Optional.of(task));
        when(repository.save(any(Complaint.class))).thenAnswer(call -> call.getArgument(0));
        var result = service.markCleanedWithVerification("task", PHOTO, LAT + 0.0001, LNG, "worker1");
        assertEquals("CLEANED", result.getStatus());
        assertTrue(result.isPhotoVerified());
        assertTrue(result.getVerifiedDistanceMeters() < 100);
        assertThrows(IllegalStateException.class, () ->
                service.markCleanedWithVerification("task", PHOTO, LAT, LNG, "worker1"));
        verify(rewards, times(1)).awardForVerifiedComplaint(task);
    }
}
