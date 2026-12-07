package barchouse_backend.service;

import barchouse_backend.entity.Applicant;
import barchouse_backend.entity.ChecklistItem;
import barchouse_backend.entity.Document;
import barchouse_backend.entity.DocumentAudience;
import barchouse_backend.entity.DocumentReview;
import barchouse_backend.entity.Resident;
import barchouse_backend.repository.DocumentRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Stores and hands out uploaded documents (ID copies, bank statements,
 * signed forms, leases).
 *
 * Files are saved under a random name in the documents folder
 * (barchouse.documents.dir), outside the website's public folders, so
 * the only way to get one is through a download link that checks who is
 * signed in. Only PDFs and photos are accepted from applicants and
 * residents; Barc House may also upload Word documents.
 */
@Service
public class DocumentService {

    private static final Logger log = LoggerFactory.getLogger(DocumentService.class);

    public static final long MAX_FILE_BYTES = 10L * 1024 * 1024;

    private static final Map<String, String> TENANT_TYPES = Map.of(
            "pdf", "application/pdf",
            "jpg", "image/jpeg",
            "jpeg", "image/jpeg",
            "png", "image/png");

    private static final Map<String, String> BARC_HOUSE_TYPES = Map.of(
            "pdf", "application/pdf",
            "jpg", "image/jpeg",
            "jpeg", "image/jpeg",
            "png", "image/png",
            "doc", "application/msword",
            "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document");

    private static final Map<String, String> PHOTO_TYPES = Map.of(
            "jpg", "image/jpeg",
            "jpeg", "image/jpeg",
            "png", "image/png",
            "webp", "image/webp");

    private final DocumentRepository documentRepository;

    private final Path folder;


    public DocumentService(
            DocumentRepository documentRepository,
            @Value("${barchouse.documents.dir}") String folder) throws IOException {

        this.documentRepository = documentRepository;
        this.folder = Path.of(folder).toAbsolutePath().normalize();

        Files.createDirectories(this.folder);
    }


    // ==========================================
    // SAVE AN UPLOAD
    // ==========================================

    // Checks and saves the file, and fills in the file details on the
    // document. The caller sets who it belongs to and saves the record.
    public Document storeFile(MultipartFile file, boolean fromBarcHouse, String uploadedBy) {

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Please choose a file to upload.");
        }

        if (file.getSize() > MAX_FILE_BYTES) {
            throw new IllegalArgumentException("That file is too big. The limit is 10 MB.");
        }

        String fileName = cleanFileName(file.getOriginalFilename());
        String extension = extensionOf(fileName);

        Map<String, String> allowed = fromBarcHouse ? BARC_HOUSE_TYPES : TENANT_TYPES;
        String contentType = allowed.get(extension);

        if (contentType == null || !looksLike(file, extension)) {
            throw new IllegalArgumentException(fromBarcHouse
                    ? "Please upload a PDF, Word document or photo (JPG or PNG)."
                    : "Please upload a PDF or a photo (JPG or PNG).");
        }

        String storedName = UUID.randomUUID() + "." + extension;

        try (InputStream in = file.getInputStream()) {
            Files.copy(in, pathOf(storedName), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            log.error("Could not save upload {}: {}", fileName, e.getMessage());
            throw new IllegalStateException("The file could not be saved. Please try again.");
        }

        Document document = new Document();
        document.setFromBarcHouse(fromBarcHouse);
        document.setFileName(fileName);
        document.setStoredName(storedName);
        document.setContentType(contentType);
        document.setSizeBytes(file.getSize());
        document.setUploadedAt(LocalDateTime.now());
        document.setUploadedBy(uploadedBy);

        // Uploads from applicants and residents wait for Donna's check
        if (!fromBarcHouse) {
            document.setReview(DocumentReview.WAITING);
        }

        return document;
    }


    // ==========================================
    // MAINTENANCE PHOTOS
    // Stored in the same private folder; photos only.
    // ==========================================

    public record StoredPhoto(String storedName, String contentType) {
    }

    public StoredPhoto storePhoto(MultipartFile file) {

        if (file.getSize() > MAX_FILE_BYTES) {
            throw new IllegalArgumentException("That photo is too big. The limit is 10 MB.");
        }

        String extension = extensionOf(cleanFileName(file.getOriginalFilename()));
        String contentType = PHOTO_TYPES.get(extension);

        if (contentType == null || !looksLike(file, extension)) {
            throw new IllegalArgumentException("Please add a photo (JPG, PNG or WebP).");
        }

        String storedName = UUID.randomUUID() + "." + extension;

        try (InputStream in = file.getInputStream()) {
            Files.copy(in, pathOf(storedName), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            log.error("Could not save maintenance photo: {}", e.getMessage());
            throw new IllegalStateException("The photo could not be saved. Please try again.");
        }

        return new StoredPhoto(storedName, contentType);
    }

    public Path storedFile(String storedName) {
        return pathOf(storedName);
    }

    public void deleteStoredFile(String storedName) {

        if (storedName == null) return;

        try {
            Files.deleteIfExists(pathOf(storedName));
        } catch (IOException e) {
            log.warn("Could not delete file {}: {}", storedName, e.getMessage());
        }
    }


    public Document save(Document document) {
        return documentRepository.save(document);
    }


    // ==========================================
    // FIND
    // ==========================================

    public Document get(Long id) {
        return documentRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Document not found."));
    }

    public List<Document> forApplicant(Long applicantId) {
        return documentRepository.findByApplicantIdOrderByUploadedAtDesc(applicantId);
    }

    public List<Document> forResident(Long residentId) {
        return documentRepository.findByResidentIdOrderByUploadedAtDesc(residentId);
    }

    public List<Document> shared(DocumentAudience audience) {
        return documentRepository.findByAudienceOrderByUploadedAtDesc(audience);
    }

    public List<Document> waitingForReview() {
        return documentRepository
                .findByFromBarcHouseFalseAndReviewOrderByUploadedAtDesc(DocumentReview.WAITING);
    }

    public List<Document> signedCopiesOf(Long formId) {
        return documentRepository.findByReplyToId(formId);
    }


    // ==========================================
    // WHO MAY DOWNLOAD IT?
    // ==========================================

    public boolean canView(Authentication user, Document document) {

        if (user == null) return false;

        String me = user.getName();

        if (hasRole(user, "ROLE_MANAGEMENT")) return true;

        if (hasRole(user, "ROLE_APPLICANT")) {
            return document.getAudience() == DocumentAudience.ALL_APPLICANTS
                    || (document.getApplicant() != null
                        && me.equals(document.getApplicant().getUsername()));
        }

        if (hasRole(user, "ROLE_RESIDENT")) {
            return document.getAudience() == DocumentAudience.ALL_RESIDENTS
                    || (document.getResident() != null
                        && me.equals(document.getResident().getUsername()));
        }

        return false;
    }

    public Path fileOf(Document document) {
        return pathOf(document.getStoredName());
    }


    // ==========================================
    // MANAGEMENT'S CHECK
    // ==========================================

    public Document review(Long id, DocumentReview review, String note) {

        Document document = get(id);

        if (document.isFromBarcHouse()) {
            throw new IllegalArgumentException("Only uploaded documents can be checked.");
        }

        if (review == DocumentReview.REJECTED && (note == null || note.isBlank())) {
            throw new IllegalArgumentException(
                    "Please add a short note saying what needs to change.");
        }

        document.setReview(review);
        document.setReviewNote(review == DocumentReview.REJECTED ? trimTo(note, 500) : null);
        document.setReviewedAt(LocalDateTime.now());

        return documentRepository.save(document);
    }


    // ==========================================
    // DELETE
    // ==========================================

    @Transactional
    public void delete(Document document) {

        // Signed copies stay, but no longer point at the deleted form
        for (Document copy : documentRepository.findByReplyToId(document.getId())) {
            copy.setReplyTo(null);
            documentRepository.save(copy);
        }

        documentRepository.delete(document);

        try {
            Files.deleteIfExists(fileOf(document));
        } catch (IOException e) {
            log.warn("Could not delete file {}: {}", document.getStoredName(), e.getMessage());
        }
    }

    @Transactional
    public void deleteAllForResident(Long residentId) {
        forResident(residentId).forEach(this::delete);
    }


    // ==========================================
    // CHECKLIST (APPLICANTS)
    // ==========================================

    // Each checklist item with its status, the forms to download and
    // what has been uploaded. Used by the applicant page and by
    // management's view of an applicant.
    public Map<String, Object> checklist(Applicant applicant) {

        List<Document> mine = forApplicant(applicant.getId());
        List<Document> sharedForms = shared(DocumentAudience.ALL_APPLICANTS);

        List<Map<String, Object>> items = new ArrayList<>();
        int done = 0;
        int waiting = 0;

        for (ChecklistItem item : ChecklistItem.values()) {

            List<Document> uploads = mine.stream()
                    .filter(d -> !d.isFromBarcHouse() && d.getItem() == item)
                    .toList();

            List<Document> forms = new ArrayList<>(mine.stream()
                    .filter(d -> d.isFromBarcHouse() && d.getItem() == item)
                    .toList());

            // A personal copy (e.g. their own lease) comes first
            sharedForms.stream().filter(d -> d.getItem() == item).forEach(forms::add);

            String status = statusOf(item, uploads, applicant);

            if (status.equals("DONE") || status.equals("NOT_NEEDED")) done++;
            if (status.equals("WAITING")) waiting++;

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("item", item.name());
            row.put("label", item.getLabel());
            row.put("help", item.getHelp());
            row.put("hasForm", item.isHasForm());
            row.put("optional", item.isOptional());
            row.put("status", status);
            row.put("forms", forms.stream().map(this::view).toList());
            row.put("uploads", uploads.stream().map(this::view).toList());
            items.add(row);
        }

        // Anything else Barc House shared that isn't a checklist item
        List<Map<String, Object>> other = new ArrayList<>();
        mine.stream().filter(d -> d.isFromBarcHouse() && d.getItem() == null)
                .map(this::view).forEach(other::add);
        sharedForms.stream().filter(d -> d.getItem() == null)
                .map(this::view).forEach(other::add);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("items", items);
        result.put("otherDocuments", other);
        result.put("done", done);
        result.put("waiting", waiting);
        result.put("total", ChecklistItem.values().length);
        result.put("complete", done == ChecklistItem.values().length);
        return result;
    }

    private static String statusOf(ChecklistItem item, List<Document> uploads, Applicant applicant) {

        if (applicant.getItemsNotNeeded().contains(item)) return "NOT_NEEDED";

        if (uploads.stream().anyMatch(d -> d.getReview() == DocumentReview.ACCEPTED)) return "DONE";

        if (uploads.isEmpty()) return "TO_DO";

        // Newest upload decides: waiting for Donna, or sent back
        return uploads.get(0).getReview() == DocumentReview.REJECTED ? "REDO" : "WAITING";
    }


    // ==========================================
    // WHAT THE PAGES SEE
    // ==========================================

    public Map<String, Object> view(Document d) {

        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", d.getId());
        view.put("title", d.getTitle() != null ? d.getTitle()
                : d.getItem() != null ? d.getItem().getLabel() : d.getFileName());
        view.put("fileName", d.getFileName());
        view.put("item", d.getItem() == null ? null : d.getItem().name());
        view.put("itemLabel", d.getItem() == null ? null : d.getItem().getLabel());
        view.put("fromBarcHouse", d.isFromBarcHouse());
        view.put("audience", d.getAudience().name());
        view.put("signatureRequired", d.isSignatureRequired());
        view.put("replyToId", d.getReplyTo() == null ? null : d.getReplyTo().getId());
        view.put("sizeBytes", d.getSizeBytes());
        view.put("uploadedAt", d.getUploadedAt());
        view.put("review", d.getReview() == null ? null : d.getReview().name());
        view.put("reviewNote", d.getReviewNote());
        view.put("downloadUrl", "/api/documents/" + d.getId() + "/download");
        return view;
    }

    // Management's list also says whose it is
    public Map<String, Object> viewWithOwner(Document d) {

        Map<String, Object> view = view(d);
        Resident resident = d.getResident();
        Applicant applicant = d.getApplicant();

        if (resident != null) {
            view.put("ownerType", "RESIDENT");
            view.put("ownerId", resident.getId());
            view.put("ownerName", resident.getName());
        } else if (applicant != null) {
            view.put("ownerType", "APPLICANT");
            view.put("ownerId", applicant.getId());
            view.put("ownerName", applicant.getName());
        }

        return view;
    }


    // ==========================================
    // HELPERS
    // ==========================================

    private Path pathOf(String storedName) {

        Path path = folder.resolve(storedName).normalize();

        // Stored names are our own random ones; this is a safety net
        if (!path.getParent().equals(folder)) {
            throw new IllegalArgumentException("Invalid file.");
        }

        return path;
    }

    private static boolean hasRole(Authentication user, String role) {
        return user.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals(role));
    }

    // Checks the first bytes really match the file type, so a renamed
    // program or web page can't be uploaded as a "PDF".
    private static boolean looksLike(MultipartFile file, String extension) {

        byte[] head = new byte[12];
        int read;

        try (InputStream in = file.getInputStream()) {
            read = in.readNBytes(head, 0, head.length);
        } catch (IOException e) {
            return false;
        }

        if (read < 4) return false;

        return switch (extension) {
            case "pdf" -> head[0] == '%' && head[1] == 'P' && head[2] == 'D' && head[3] == 'F';
            case "jpg", "jpeg" -> (head[0] & 0xFF) == 0xFF && (head[1] & 0xFF) == 0xD8
                    && (head[2] & 0xFF) == 0xFF;
            case "png" -> (head[0] & 0xFF) == 0x89 && head[1] == 'P' && head[2] == 'N' && head[3] == 'G';
            case "webp" -> read >= 12 && head[0] == 'R' && head[1] == 'I' && head[2] == 'F' && head[3] == 'F'
                    && head[8] == 'W' && head[9] == 'E' && head[10] == 'B' && head[11] == 'P';
            case "docx" -> head[0] == 'P' && head[1] == 'K' && head[2] == 3 && head[3] == 4;
            case "doc" -> (head[0] & 0xFF) == 0xD0 && (head[1] & 0xFF) == 0xCF
                    && (head[2] & 0xFF) == 0x11 && (head[3] & 0xFF) == 0xE0;
            default -> false;
        };
    }

    // The name shown to people; never used as a path on disk
    static String cleanFileName(String original) {

        String name = original == null ? "" : original;
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        name = name.replaceAll("[\\p{Cntrl}\"<>|:*?]", "").trim();

        if (name.isEmpty()) name = "document";

        if (name.length() > 120) {
            String extension = extensionOf(name);
            name = name.substring(0, 110) + (extension.isEmpty() ? "" : "." + extension);
        }

        return name;
    }

    private static String extensionOf(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    static String trimTo(String value, int max) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.length() > max ? trimmed.substring(0, max) : trimmed;
    }
}
