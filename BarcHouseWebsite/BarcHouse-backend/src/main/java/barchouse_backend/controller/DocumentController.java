package barchouse_backend.controller;

import barchouse_backend.entity.Document;
import barchouse_backend.entity.DocumentAudience;
import barchouse_backend.entity.DocumentReview;
import barchouse_backend.entity.Resident;
import barchouse_backend.repository.ResidentRepository;
import barchouse_backend.service.DocumentService;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Downloads (for everyone signed in, checked per document) and the
 * resident's Documents section.
 */
@RestController
public class DocumentController {

    private final DocumentService documentService;

    private final ResidentRepository residentRepository;

    public DocumentController(
            DocumentService documentService,
            ResidentRepository residentRepository) {

        this.documentService = documentService;
        this.residentRepository = residentRepository;
    }


    // ==========================================
    // DOWNLOAD
    // Only the owner, management, or everyone it was
    // shared with. Anyone else gets "not found".
    // ==========================================

    @GetMapping("/api/documents/{id}/download")
    public ResponseEntity<Resource> download(
            @PathVariable Long id,
            @RequestParam(defaultValue = "false") boolean view,
            Authentication authentication) {

        Document document;

        try {
            document = documentService.get(id);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }

        if (!documentService.canView(authentication, document)
                || !Files.exists(documentService.fileOf(document))) {
            return ResponseEntity.notFound().build();
        }

        // PDFs and photos can open in the browser; Word files always download
        boolean inline = view && !document.getContentType().contains("word");

        ContentDisposition disposition = (inline
                ? ContentDisposition.inline()
                : ContentDisposition.attachment())
                .filename(document.getFileName(), StandardCharsets.UTF_8)
                .build();

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(document.getContentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .body(new FileSystemResource(documentService.fileOf(document)));
    }


    // ==========================================
    // RESIDENT: MY DOCUMENTS
    // ==========================================

    @GetMapping("/api/resident/documents")
    public Map<String, Object> residentDocuments(Authentication authentication) {

        Resident resident = currentResident(authentication);

        List<Document> mine = documentService.forResident(resident.getId());

        List<Document> fromBarcHouse = new ArrayList<>(mine.stream()
                .filter(Document::isFromBarcHouse).toList());
        fromBarcHouse.addAll(documentService.shared(DocumentAudience.ALL_RESIDENTS));

        List<Map<String, Object>> forms = new ArrayList<>();

        for (Document form : fromBarcHouse) {

            Map<String, Object> view = documentService.view(form);

            // Their signed copies of this form
            view.put("signedCopies", mine.stream()
                    .filter(d -> !d.isFromBarcHouse()
                            && d.getReplyTo() != null
                            && d.getReplyTo().getId().equals(form.getId()))
                    .map(documentService::view)
                    .toList());

            forms.add(view);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("fromBarcHouse", forms);
        result.put("uploads", mine.stream()
                .filter(d -> !d.isFromBarcHouse())
                .map(documentService::view)
                .toList());
        return result;
    }


    @PostMapping("/api/resident/documents")
    public Map<String, Object> residentUpload(
            @RequestParam("file") MultipartFile file,
            @RequestParam(required = false) String title,
            @RequestParam(required = false) Long replyToId,
            Authentication authentication) {

        Resident resident = currentResident(authentication);

        Document form = null;

        if (replyToId != null) {
            form = documentService.get(replyToId);
            if (!form.isFromBarcHouse() || !documentService.canView(authentication, form)) {
                throw new IllegalArgumentException("Document not found.");
            }
        } else if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("Please say what the document is.");
        }

        Document document = documentService.storeFile(file, false, resident.getUsername());
        document.setAudience(DocumentAudience.PERSON);
        document.setResident(resident);

        if (form != null) {
            document.setReplyTo(form);
            document.setItem(form.getItem());
            document.setTitle("Signed: " + documentService.view(form).get("title"));
        } else {
            document.setTitle(title.trim().length() > 120 ? title.trim().substring(0, 120) : title.trim());
        }

        documentService.save(document);

        return residentDocuments(authentication);
    }


    @DeleteMapping("/api/resident/documents/{id}")
    public Map<String, Object> residentDelete(@PathVariable Long id, Authentication authentication) {

        Resident resident = currentResident(authentication);
        Document document = documentService.get(id);

        if (document.isFromBarcHouse()
                || document.getResident() == null
                || !document.getResident().getId().equals(resident.getId())
                || document.getReview() == DocumentReview.ACCEPTED) {
            throw new IllegalArgumentException("This document can't be removed.");
        }

        documentService.delete(document);

        return residentDocuments(authentication);
    }


    private Resident currentResident(Authentication authentication) {
        return residentRepository.findByUsername(authentication.getName())
                .orElseThrow(() -> new IllegalArgumentException("Resident not found."));
    }
}
