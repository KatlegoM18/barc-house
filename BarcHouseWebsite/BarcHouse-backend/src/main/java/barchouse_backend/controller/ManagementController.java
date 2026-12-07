package barchouse_backend.controller;

import barchouse_backend.entity.Application;
import barchouse_backend.entity.ApplicationStatus;
import barchouse_backend.entity.MaintenanceRequest;
import barchouse_backend.entity.RequestStatus;
import barchouse_backend.entity.Resident;

import barchouse_backend.service.ApplicationService;
import barchouse_backend.service.MaintenanceRequestService;
import barchouse_backend.service.PasswordService;
import barchouse_backend.service.ResidentService;

import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/management")
public class ManagementController {

    private final MaintenanceRequestService maintenanceRequestService;

    private final ResidentService residentService;

    private final ApplicationService applicationService;

    private final PasswordService passwordService;


    // ==========================================
    // CONSTRUCTOR
    // ==========================================

    public ManagementController(
            MaintenanceRequestService maintenanceRequestService,
            ResidentService residentService,
            ApplicationService applicationService,
            PasswordService passwordService) {

        this.maintenanceRequestService =
                maintenanceRequestService;

        this.residentService =
                residentService;

        this.applicationService =
                applicationService;

        this.passwordService =
                passwordService;
    }


    // ==========================================
    // MAINTENANCE REQUESTS
    // ==========================================

    @GetMapping("/maintenance")
    public ResponseEntity<List<MaintenanceRequest>>
            getAllMaintenanceRequests() {

        return ResponseEntity.ok(
                maintenanceRequestService
                        .getAllRequests());
    }


    // ==========================================
    // APPROVE MAINTENANCE REQUEST
    // ==========================================

    @PutMapping("/maintenance/{id}/approve")
    public ResponseEntity<MaintenanceRequest>
            approveRequest(
                    @PathVariable Long id) {

        return ResponseEntity.ok(
                maintenanceRequestService
                        .updateStatus(
                                id,
                                RequestStatus.APPROVED));
    }


    // ==========================================
    // REJECT MAINTENANCE REQUEST
    // ==========================================

    @PutMapping("/maintenance/{id}/reject")
    public ResponseEntity<MaintenanceRequest>
            rejectRequest(
                    @PathVariable Long id,
                    @RequestParam String reason) {

        return ResponseEntity.ok(
                maintenanceRequestService
                        .rejectRequest(
                                id,
                                reason));
    }


    // ==========================================
    // MARK MAINTENANCE AS FIXED
    // ==========================================

    @PutMapping("/maintenance/{id}/fixed")
    public ResponseEntity<MaintenanceRequest>
            markAsFixed(
                    @PathVariable Long id) {

        return ResponseEntity.ok(
                maintenanceRequestService
                        .updateStatus(
                                id,
                                RequestStatus.FIXED));
    }


    // ==========================================
    // MAINTENANCE STATISTICS
    // ==========================================

    @GetMapping("/stats")
    public ResponseEntity<Map<String, Long>>
            getStats() {

        Map<String, Long> stats =
                new HashMap<>();

        stats.put(
                "total",
                maintenanceRequestService
                        .getTotalRequests());

        stats.put(
                "submitted",
                maintenanceRequestService
                        .getSubmittedRequests());

        stats.put(
                "approved",
                maintenanceRequestService
                        .getApprovedRequests());

        stats.put(
                "rejected",
                maintenanceRequestService
                        .getRejectedRequests());

        stats.put(
                "fixed",
                maintenanceRequestService
                        .getFixedRequests());

        return ResponseEntity.ok(stats);
    }


    // ==========================================
    // GET ALL RESIDENTS
    // ==========================================

    @GetMapping("/residents")
    public ResponseEntity<List<Resident>>
            getAllResidents() {

        return ResponseEntity.ok(
                residentService
                        .getAllResidents());
    }


    // ==========================================
    // GET RESIDENT BY ID
    // ==========================================

    @GetMapping("/residents/{id}")
    public ResponseEntity<Resident>
            getResidentById(
                    @PathVariable Long id) {

        return ResponseEntity.ok(
                residentService
                        .getResidentById(id));
    }


    // ==========================================
    // ADD RESIDENT
    // ==========================================

    @PostMapping("/residents")
    public ResponseEntity<?>
            addResident(
                    @RequestBody Resident resident) {

        try {

            return ResponseEntity.ok(
                    residentService
                            .addResident(resident));

        } catch (RuntimeException e) {

            // e.g. password too short, username taken
            return ResponseEntity
                    .badRequest()
                    .body(Map.of("message", e.getMessage()));
        }
    }


    // ==========================================
    // UPDATE RESIDENT
    // ==========================================

    @PutMapping("/residents/{id}")
    public ResponseEntity<?>
            updateResident(
                    @PathVariable Long id,
                    @RequestBody Resident resident) {

        try {

            return ResponseEntity.ok(
                    residentService
                            .updateResident(
                                    id,
                                    resident));

        } catch (IllegalArgumentException e) {

            // e.g. name too long, email not valid
            return ResponseEntity
                    .badRequest()
                    .body(Map.of("message", e.getMessage()));
        }
    }


    // ==========================================
    // DELETE RESIDENT
    // ==========================================

    @Transactional
    @DeleteMapping("/residents/{id}")
    public ResponseEntity<Void>
            deleteResident(
                    @PathVariable Long id) {

        residentService
                .deleteResident(id);

        return ResponseEntity
                .noContent()
                .build();
    }


    // ==========================================
    // DEACTIVATE RESIDENT
    // ==========================================

    @PutMapping("/residents/{id}/deactivate")
    public ResponseEntity<Resident>
            deactivateResident(
                    @PathVariable Long id) {

        return ResponseEntity.ok(
                residentService
                        .deactivateResident(id)
        );
    }


    // ==========================================
    // ACTIVATE RESIDENT
    // ==========================================

    @PutMapping("/residents/{id}/activate")
    public ResponseEntity<Resident>
            activateResident(
                    @PathVariable Long id) {

        return ResponseEntity.ok(
                residentService
                        .activateResident(id)
        );
    }


    // ==========================================
    // RESET RESIDENT PASSWORD
    // ==========================================

    // Returns a one-time temporary password for management
    // to pass on. The resident must change it at next sign-in.
    @PutMapping("/residents/{id}/reset-password")
    public ResponseEntity<Map<String, String>>
            resetResidentPassword(
                    @PathVariable Long id) {

        return ResponseEntity.ok(
                Map.of(
                        "temporaryPassword",
                        passwordService
                                .resetResidentPassword(id)
                )
        );
    }


    // ==========================================
    // APPLICATIONS
    // ==========================================

    @GetMapping("/applications")
    public ResponseEntity<List<Application>>
            getAllApplications() {

        return ResponseEntity.ok(
                applicationService
                        .getAllApplications()
        );
    }


    // ==========================================
    // GET APPLICATION BY ID
    // ==========================================

    @GetMapping("/applications/{id}")
    public ResponseEntity<Application>
            getApplicationById(
                    @PathVariable Long id) {

        return ResponseEntity.ok(
                applicationService
                        .getApplicationById(id)
        );
    }


    // ==========================================
    // UPDATE APPLICATION STATUS
    // ==========================================

    @PutMapping("/applications/{id}/status")
    public ResponseEntity<Application>
            updateApplicationStatus(
                    @PathVariable Long id,
                    @RequestParam ApplicationStatus status) {

        return ResponseEntity.ok(
                applicationService
                        .updateStatus(
                                id,
                                status
                        )
        );
    }


    // ==========================================
    // DELETE APPLICATION
    // ==========================================

    @DeleteMapping("/applications/{id}")
    public ResponseEntity<Void>
            deleteApplication(
                    @PathVariable Long id) {

        applicationService
                .deleteApplication(id);

        return ResponseEntity
                .noContent()
                .build();
    }

}