package barchouse_backend.service;

import barchouse_backend.entity.MaintenanceRequest;
import barchouse_backend.entity.Resident;
import barchouse_backend.entity.RequestStatus;
import barchouse_backend.repository.MaintenanceRequestRepository;
import barchouse_backend.repository.ResidentRepository;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

@Service
public class MaintenanceRequestService {

    // Longest description a resident can send
    public static final int MAX_DESCRIPTION = 1000;

    private final MaintenanceRequestRepository maintenanceRequestRepository;
    private final ResidentRepository residentRepository;
    private final DocumentService documentService;

    public MaintenanceRequestService(
            MaintenanceRequestRepository maintenanceRequestRepository,
            ResidentRepository residentRepository,
            DocumentService documentService) {

        this.maintenanceRequestRepository = maintenanceRequestRepository;
        this.residentRepository = residentRepository;
        this.documentService = documentService;
    }


    // ==========================================
    // SUBMIT MAINTENANCE REQUEST
    // ==========================================

    public MaintenanceRequest submitRequest(
            String username,
            String description) {

        return submitRequest(username, description, null);
    }

    // With an optional photo of the problem
    public MaintenanceRequest submitRequest(
            String username,
            String description,
            MultipartFile photo) {

        Resident resident =
                residentRepository.findByUsername(username)
                        .orElseThrow(() ->
                                new RuntimeException(
                                        "Resident not found"));

        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("Please describe the problem.");
        }

        if (description.length() > MAX_DESCRIPTION) {
            throw new IllegalArgumentException(
                    "Please keep the description under " + MAX_DESCRIPTION + " characters.");
        }

        MaintenanceRequest request =
                new MaintenanceRequest(
                        resident,
                        description.trim());

        if (photo != null && !photo.isEmpty()) {
            DocumentService.StoredPhoto stored = documentService.storePhoto(photo);
            request.setPhotoStoredName(stored.storedName());
            request.setPhotoContentType(stored.contentType());
        }

        return maintenanceRequestRepository.save(request);
    }


    // ==========================================
    // PHOTO
    // Only the resident who sent it, or management.
    // ==========================================

    public MaintenanceRequest findPhotoRequest(Long requestId, String username, boolean management) {

        MaintenanceRequest request =
                maintenanceRequestRepository.findById(requestId).orElse(null);

        if (request == null || request.getPhotoStoredName() == null) {
            return null;
        }

        boolean owner = request.getResident() != null
                && username.equals(request.getResident().getUsername());

        return management || owner ? request : null;
    }

    public Path photoFile(MaintenanceRequest request) {
        return documentService.storedFile(request.getPhotoStoredName());
    }


    // ==========================================
    // GET ALL REQUESTS
    // NEWEST FIRST
    // ==========================================

    public List<MaintenanceRequest> getAllRequests() {

        return maintenanceRequestRepository
                .findAll()
                .stream()
                .sorted(
                        Comparator.comparing(
                                MaintenanceRequest::getSubmittedAt,
                                Comparator.nullsLast(
                                        Comparator.reverseOrder()
                                )
                        )
                )
                .toList();
    }


    // ==========================================
    // GET MY REQUESTS
    // NEWEST FIRST
    // ==========================================

    public List<MaintenanceRequest> getMyRequests(
            String username) {

        Resident resident =
                residentRepository.findByUsername(username)
                        .orElseThrow(() ->
                                new RuntimeException(
                                        "Resident not found"));

        return maintenanceRequestRepository
                .findByResident(resident)
                .stream()
                .sorted(
                        Comparator.comparing(
                                MaintenanceRequest::getSubmittedAt,
                                Comparator.nullsLast(
                                        Comparator.reverseOrder()
                                )
                        )
                )
                .toList();
    }


    // ==========================================
    // UPDATE REQUEST STATUS
    // ==========================================

    public MaintenanceRequest updateStatus(
            Long requestId,
            RequestStatus status) {

        MaintenanceRequest request =
                maintenanceRequestRepository
                        .findById(requestId)
                        .orElseThrow(() ->
                                new RuntimeException(
                                        "Maintenance request not found"));

        request.setStatus(status);

        if (status == RequestStatus.FIXED) {

            request.setFixedAt(
                    LocalDateTime.now()
            );
        }

        return maintenanceRequestRepository.save(
                request
        );
    }


    // ==========================================
    // REJECT REQUEST
    // ==========================================

    public MaintenanceRequest rejectRequest(
            Long requestId,
            String reason) {

        MaintenanceRequest request =
                maintenanceRequestRepository
                        .findById(requestId)
                        .orElseThrow(() ->
                                new RuntimeException(
                                        "Maintenance request not found"));

        request.setStatus(
                RequestStatus.REJECTED
        );

        request.setRejectionReason(
                reason
        );

        return maintenanceRequestRepository.save(
                request
        );
    }


    // ==========================================
    // DELETE REQUEST
    // ==========================================
    //
    // A resident should only be allowed to delete
    // their own request while it is still SUBMITTED.
    //

    public void deleteRequest(
            Long requestId,
            String username) {

        MaintenanceRequest request =
                maintenanceRequestRepository
                        .findById(requestId)
                        .orElseThrow(() ->
                                new RuntimeException(
                                        "Maintenance request not found"));

        Resident resident =
                residentRepository.findByUsername(username)
                        .orElseThrow(() ->
                                new RuntimeException(
                                        "Resident not found"));


        // Make sure this request belongs
        // to the logged-in resident.

        if (
                request.getResident() == null ||
                !request.getResident()
                        .getId()
                        .equals(resident.getId())
        ) {

            throw new RuntimeException(
                    "You are not allowed to delete this request"
            );
        }


        // Only SUBMITTED requests can be deleted.

        if (
                request.getStatus()
                        != RequestStatus.SUBMITTED
        ) {

            throw new RuntimeException(
                    "Only submitted requests can be deleted"
            );
        }


        maintenanceRequestRepository.delete(
                request
        );

        documentService.deleteStoredFile(
                request.getPhotoStoredName()
        );
    }


    // ==========================================
    // STATISTICS
    // ==========================================

    public long getTotalRequests() {

        return maintenanceRequestRepository.count();
    }


    public long getSubmittedRequests() {

        return maintenanceRequestRepository
                .findAll()
                .stream()
                .filter(
                        request ->
                                request.getStatus()
                                        == RequestStatus.SUBMITTED
                )
                .count();
    }


    public long getApprovedRequests() {

        return maintenanceRequestRepository
                .findAll()
                .stream()
                .filter(
                        request ->
                                request.getStatus()
                                        == RequestStatus.APPROVED
                )
                .count();
    }


    public long getRejectedRequests() {

        return maintenanceRequestRepository
                .findAll()
                .stream()
                .filter(
                        request ->
                                request.getStatus()
                                        == RequestStatus.REJECTED
                )
                .count();
    }


    public long getFixedRequests() {

        return maintenanceRequestRepository
                .findAll()
                .stream()
                .filter(
                        request ->
                                request.getStatus()
                                        == RequestStatus.FIXED
                )
                .count();
    }

}