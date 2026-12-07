package barchouse_backend.controller;

import barchouse_backend.entity.MaintenanceRequest;
import barchouse_backend.service.MaintenanceRequestService;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Files;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/maintenance")
public class MaintenanceRequestController {

    private final MaintenanceRequestService maintenanceRequestService;

    public MaintenanceRequestController(
            MaintenanceRequestService maintenanceRequestService) {

        this.maintenanceRequestService =
                maintenanceRequestService;
    }


    // ==========================================
    // SUBMIT MAINTENANCE REQUEST
    // ==========================================

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<MaintenanceRequest> submitRequest(
            @RequestBody Map<String, String> requestData,
            Authentication authentication) {

        String username =
                authentication.getName();

        String description =
                requestData.get("description");

        MaintenanceRequest request =
                maintenanceRequestService.submitRequest(
                        username,
                        description);

        return ResponseEntity.ok(request);
    }


    // ==========================================
    // SUBMIT WITH A PHOTO OF THE PROBLEM
    // ==========================================

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<MaintenanceRequest> submitRequestWithPhoto(
            @RequestParam String description,
            @RequestParam(required = false) MultipartFile photo,
            Authentication authentication) {

        return ResponseEntity.ok(
                maintenanceRequestService.submitRequest(
                        authentication.getName(),
                        description,
                        photo));
    }


    // ==========================================
    // SEE THE PHOTO
    // The resident who sent it, or management.
    // Anyone else gets "not found".
    // ==========================================

    @GetMapping("/{id}/photo")
    public ResponseEntity<Resource> photo(
            @PathVariable Long id,
            Authentication authentication) {

        boolean management = authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_MANAGEMENT"));

        MaintenanceRequest request =
                maintenanceRequestService.findPhotoRequest(
                        id, authentication.getName(), management);

        if (request == null || !Files.exists(maintenanceRequestService.photoFile(request))) {
            return ResponseEntity.notFound().build();
        }

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(request.getPhotoContentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline")
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "private, max-age=3600")
                .body(new FileSystemResource(maintenanceRequestService.photoFile(request)));
    }


    // ==========================================
    // GET MY MAINTENANCE REQUESTS
    // ==========================================

    @GetMapping("/my")
    public ResponseEntity<List<MaintenanceRequest>> getMyRequests(
            Authentication authentication) {

        String username =
                authentication.getName();

        return ResponseEntity.ok(
                maintenanceRequestService.getMyRequests(
                        username));
    }


    // ==========================================
    // DELETE MY REQUEST
    // ==========================================

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteRequest(
            @PathVariable Long id,
            Authentication authentication) {

        String username =
                authentication.getName();

        maintenanceRequestService.deleteRequest(
                id,
                username);

        return ResponseEntity.noContent().build();
    }

}