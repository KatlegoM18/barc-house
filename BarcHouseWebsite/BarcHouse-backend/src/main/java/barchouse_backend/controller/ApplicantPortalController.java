package barchouse_backend.controller;

import barchouse_backend.entity.Applicant;
import barchouse_backend.entity.ApplicantStage;
import barchouse_backend.entity.ChecklistItem;
import barchouse_backend.entity.Document;
import barchouse_backend.entity.DocumentAudience;
import barchouse_backend.entity.DocumentReview;
import barchouse_backend.service.ApplicantService;
import barchouse_backend.service.DocumentService;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;
import java.util.Optional;

/**
 * The prospective applicant's side: choosing a password from the
 * approval email, the document checklist, and uploads.
 */
@Controller
public class ApplicantPortalController {

    private final ApplicantService applicantService;

    private final DocumentService documentService;

    public ApplicantPortalController(
            ApplicantService applicantService,
            DocumentService documentService) {

        this.applicantService = applicantService;
        this.documentService = documentService;
    }


    // ==========================================
    // CHOOSE PASSWORD (link from the approval email)
    // ==========================================

    @GetMapping("/applicant/setup")
    public String setupPage(@RequestParam(required = false) String code, Model model) {

        Optional<Applicant> applicant = applicantService.findBySetupToken(code);

        model.addAttribute("valid", applicant.isPresent());
        model.addAttribute("code", applicant.isPresent() ? code : "");
        model.addAttribute("username", applicant.map(Applicant::getUsername).orElse(""));
        model.addAttribute("firstName", applicant
                .map(a -> a.getName() == null ? "" : a.getName().trim().split("\\s+")[0])
                .orElse(""));

        return "applicant-setup";
    }

    @PostMapping("/api/auth/applicant-setup")
    @ResponseBody
    public ResponseEntity<Map<String, String>> completeSetup(@RequestBody Map<String, String> body) {

        String username = applicantService.completeSetup(body.get("code"), body.get("password"));

        return ResponseEntity.ok(Map.of(
                "message", "Password saved. You can sign in now.",
                "username", username));
    }


    // ==========================================
    // CREATE RESIDENT PROFILE: FILL IN THE FORM
    // For an applicant with final approval who is signed in.
    // ==========================================

    @GetMapping("/api/auth/applicant-prefill")
    @ResponseBody
    public Map<String, Object> prefill(Authentication authentication) {

        if (authentication == null || authentication.getAuthorities().stream()
                .noneMatch(a -> a.getAuthority().equals("ROLE_APPLICANT"))) {
            return Map.of();
        }

        Applicant applicant = applicantService.getByUsername(authentication.getName());

        if (applicant.getStage() != ApplicantStage.FINAL_APPROVED) {
            return Map.of();
        }

        return Map.of(
                "name", applicant.getName(),
                "email", applicant.getEmail(),
                "house", applicant.getHouse(),
                "roomNumber", applicant.getRoomNumber());
    }


    // ==========================================
    // MY CHECKLIST
    // ==========================================

    @GetMapping("/api/applicant/me")
    @ResponseBody
    public Map<String, Object> me(Authentication authentication) {
        return applicantService.fullView(current(authentication));
    }


    // Switch the "only if you pay rent yourself" bank statements on or off
    @PutMapping("/api/applicant/checklist/{item}/not-needed")
    @ResponseBody
    public Map<String, Object> notNeeded(
            @PathVariable ChecklistItem item,
            @RequestParam boolean value,
            Authentication authentication) {

        Applicant applicant = current(authentication);
        applicantService.setNotNeeded(applicant, item, value, false);
        return applicantService.fullView(applicant);
    }


    // ==========================================
    // UPLOAD A DOCUMENT
    // ==========================================

    @PostMapping("/api/applicant/documents")
    @ResponseBody
    public Map<String, Object> upload(
            @RequestParam("file") MultipartFile file,
            @RequestParam ChecklistItem item,
            @RequestParam(required = false) Long replyToId,
            Authentication authentication) {

        Applicant applicant = current(authentication);

        Document document = documentService.storeFile(file, false, applicant.getUsername());
        document.setAudience(DocumentAudience.PERSON);
        document.setApplicant(applicant);
        document.setItem(item);

        // A signed copy of one of Barc House's forms
        if (replyToId != null) {
            Document form = documentService.get(replyToId);
            if (form.isFromBarcHouse() && documentService.canView(authentication, form)) {
                document.setReplyTo(form);
            }
        }

        documentService.save(document);

        return applicantService.fullView(applicant);
    }


    // Take back an upload Donna hasn't accepted yet
    @DeleteMapping("/api/applicant/documents/{id}")
    @ResponseBody
    public Map<String, Object> deleteUpload(@PathVariable Long id, Authentication authentication) {

        Applicant applicant = current(authentication);
        Document document = documentService.get(id);

        if (document.isFromBarcHouse()
                || document.getApplicant() == null
                || !document.getApplicant().getId().equals(applicant.getId())
                || document.getReview() == DocumentReview.ACCEPTED) {
            throw new IllegalArgumentException("This document can't be removed.");
        }

        documentService.delete(document);

        return applicantService.fullView(applicant);
    }


    private Applicant current(Authentication authentication) {
        return applicantService.getByUsername(authentication.getName());
    }
}
