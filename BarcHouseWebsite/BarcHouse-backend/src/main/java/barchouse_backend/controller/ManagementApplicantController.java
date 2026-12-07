package barchouse_backend.controller;

import barchouse_backend.entity.Applicant;
import barchouse_backend.entity.ChecklistItem;
import barchouse_backend.entity.Document;
import barchouse_backend.entity.DocumentAudience;
import barchouse_backend.entity.DocumentReview;
import barchouse_backend.entity.Resident;
import barchouse_backend.repository.ResidentRepository;
import barchouse_backend.service.ApplicantService;
import barchouse_backend.service.DocumentService;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Management's side of the applicant procedure and of documents:
 * approving with the approval email, following each applicant's
 * checklist, final approval, sending forms and checking uploads.
 */
@RestController
@RequestMapping("/api/management")
public class ManagementApplicantController {

    private final ApplicantService applicantService;

    private final DocumentService documentService;

    private final ResidentRepository residentRepository;

    public ManagementApplicantController(
            ApplicantService applicantService,
            DocumentService documentService,
            ResidentRepository residentRepository) {

        this.applicantService = applicantService;
        this.documentService = documentService;
        this.residentRepository = residentRepository;
    }


    // ==========================================
    // APPROVE AN APPLICATION (with the approval email)
    // ==========================================

    public record ApproveRequest(String house, String roomNumber, String message, Boolean sendEmail) {
    }

    @GetMapping("/applications/{id}/approval-draft")
    public Map<String, Object> approvalDraft(@PathVariable Long id) {
        return applicantService.approvalDraft(id);
    }

    @PostMapping("/applications/{id}/approve")
    public Map<String, Object> approve(@PathVariable Long id, @RequestBody ApproveRequest request) {

        return applicantService.approve(
                id,
                request.house(),
                request.roomNumber(),
                request.message(),
                Boolean.TRUE.equals(request.sendEmail()));
    }


    // ==========================================
    // THE CHECKLIST ITEMS (for the upload drop-downs)
    // ==========================================

    @GetMapping("/checklist-items")
    public List<Map<String, Object>> checklistItems() {

        return java.util.Arrays.stream(ChecklistItem.values())
                .map(item -> Map.<String, Object>of(
                        "item", item.name(),
                        "label", item.getLabel(),
                        "hasForm", item.isHasForm()))
                .toList();
    }


    // ==========================================
    // APPLICANTS
    // ==========================================

    @GetMapping("/applicants")
    public List<Map<String, Object>> applicants() {
        return applicantService.listAll();
    }

    @GetMapping("/applicants/{id}")
    public Map<String, Object> applicant(@PathVariable Long id) {
        return applicantService.fullView(applicantService.get(id));
    }

    @PostMapping("/applicants/{id}/setup-link")
    public Map<String, Object> setupLink(@PathVariable Long id, @RequestBody Map<String, Boolean> body) {
        return applicantService.resendSetupLink(id, Boolean.TRUE.equals(body.get("sendEmail")));
    }

    @PutMapping("/applicants/{id}/items/{item}/not-needed")
    public Map<String, Object> notNeeded(
            @PathVariable Long id,
            @PathVariable ChecklistItem item,
            @RequestParam boolean value) {

        Applicant applicant = applicantService.get(id);
        applicantService.setNotNeeded(applicant, item, value, true);
        return applicantService.fullView(applicant);
    }

    @PostMapping("/applicants/{id}/final-approval")
    public Map<String, Object> finalApproval(@PathVariable Long id, @RequestBody Map<String, Boolean> body) {
        return applicantService.finalApprove(id, Boolean.TRUE.equals(body.get("sendEmail")));
    }

    @PostMapping("/applicants/{id}/undo-final-approval")
    public Map<String, Object> undoFinalApproval(@PathVariable Long id) {
        return applicantService.undoFinalApproval(id);
    }

    @DeleteMapping("/applicants/{id}")
    public ResponseEntity<Void> deleteApplicant(@PathVariable Long id) {
        applicantService.delete(id);
        return ResponseEntity.noContent().build();
    }


    // ==========================================
    // SEND A DOCUMENT (form to sign, lease, house rules)
    // To one applicant or resident, or to all of them.
    // ==========================================

    @PostMapping("/documents")
    public Map<String, Object> upload(
            @RequestParam("file") MultipartFile file,
            @RequestParam DocumentAudience audience,
            @RequestParam(required = false) Long applicantId,
            @RequestParam(required = false) Long residentId,
            @RequestParam(required = false) ChecklistItem item,
            @RequestParam(required = false) String title,
            @RequestParam(defaultValue = "false") boolean signatureRequired,
            Authentication authentication) {

        Applicant applicant = applicantId == null ? null : applicantService.get(applicantId);

        Resident resident = residentId == null ? null : residentRepository.findById(residentId)
                .orElseThrow(() -> new IllegalArgumentException("Resident not found."));

        if (audience == DocumentAudience.PERSON && applicant == null && resident == null) {
            throw new IllegalArgumentException("Please choose who this document is for.");
        }

        if (item == null && (title == null || title.isBlank())) {
            throw new IllegalArgumentException("Please give the document a name.");
        }

        Document document = documentService.storeFile(file, true, authentication.getName());
        document.setAudience(audience);
        document.setItem(item);
        document.setTitle(title == null || title.isBlank() ? null
                : title.trim().length() > 120 ? title.trim().substring(0, 120) : title.trim());

        // Checklist forms always come back signed
        document.setSignatureRequired(signatureRequired || item != null);

        if (audience == DocumentAudience.PERSON) {

            document.setApplicant(applicant);

            // An applicant who has moved in: it goes on their resident account too
            if (resident == null && applicant != null && applicant.getResidentId() != null) {
                resident = residentRepository.findById(applicant.getResidentId()).orElse(null);
            }

            document.setResident(resident);
        }

        return documentService.viewWithOwner(documentService.save(document));
    }


    // Forms shared with every applicant / every resident
    @GetMapping("/documents/shared")
    public Map<String, Object> shared() {

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("applicants", documentService.shared(DocumentAudience.ALL_APPLICANTS)
                .stream().map(documentService::view).toList());
        result.put("residents", documentService.shared(DocumentAudience.ALL_RESIDENTS)
                .stream().map(documentService::view).toList());
        return result;
    }


    // Uploads still waiting for Donna's check (the "new" tag)
    @GetMapping("/documents/waiting")
    public List<Map<String, Object>> waiting() {
        return documentService.waitingForReview().stream()
                .map(documentService::viewWithOwner).toList();
    }


    @GetMapping("/residents/{id}/documents")
    public List<Map<String, Object>> residentDocuments(@PathVariable Long id) {
        return documentService.forResident(id).stream()
                .map(documentService::view).toList();
    }


    // ==========================================
    // CHECK AN UPLOAD
    // ==========================================

    public record ReviewRequest(DocumentReview review, String note) {
    }

    @PutMapping("/documents/{id}/review")
    public Map<String, Object> review(@PathVariable Long id, @RequestBody ReviewRequest request) {

        if (request.review() == null || request.review() == DocumentReview.WAITING) {
            throw new IllegalArgumentException("Choose accept or send back.");
        }

        return documentService.viewWithOwner(
                documentService.review(id, request.review(), request.note()));
    }


    @DeleteMapping("/documents/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        documentService.delete(documentService.get(id));
        return ResponseEntity.noContent().build();
    }
}
