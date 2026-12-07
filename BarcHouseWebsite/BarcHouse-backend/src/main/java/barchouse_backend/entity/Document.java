package barchouse_backend.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * One uploaded file. Either Barc House sent it (a form to sign, a lease,
 * house rules) or an applicant/resident uploaded it (an ID copy, a signed
 * form, bank statements).
 *
 * The file itself is stored on disk under a random name (storedName) in
 * the documents folder, never in the public website folders, and is only
 * handed out by DocumentService after checking who is asking.
 */
@Entity
@Table(name = "documents")
public class Document {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;


    // ==========================================
    // WHO IT BELONGS TO
    // ==========================================

    @Enumerated(EnumType.STRING)
    private DocumentAudience audience = DocumentAudience.PERSON;

    // Set for personal documents. When an applicant becomes a resident,
    // the resident is added and the documents follow them.
    @ManyToOne
    @JoinColumn(name = "applicant_id")
    private Applicant applicant;

    @ManyToOne
    @JoinColumn(name = "resident_id")
    private Resident resident;

    // true: Barc House sent it; false: the applicant/resident uploaded it
    private boolean fromBarcHouse;


    // ==========================================
    // WHAT IT IS
    // ==========================================

    @Enumerated(EnumType.STRING)
    private ChecklistItem item;

    private String title;

    // Barc House needs it signed and uploaded back
    private boolean signatureRequired;

    // A signed copy points back to the form it answers
    @ManyToOne
    @JoinColumn(name = "reply_to_id")
    private Document replyTo;


    // ==========================================
    // THE FILE
    // ==========================================

    private String fileName;

    private String storedName;

    private String contentType;

    private long sizeBytes;

    private LocalDateTime uploadedAt;

    private String uploadedBy;


    // ==========================================
    // MANAGEMENT'S CHECK (uploads only)
    // ==========================================

    @Enumerated(EnumType.STRING)
    private DocumentReview review;

    @Column(length = 500)
    private String reviewNote;

    private LocalDateTime reviewedAt;


    public Document() {
    }


    // ==========================================
    // GETTERS AND SETTERS
    // ==========================================

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public DocumentAudience getAudience() {
        return audience;
    }

    public void setAudience(DocumentAudience audience) {
        this.audience = audience;
    }

    public Applicant getApplicant() {
        return applicant;
    }

    public void setApplicant(Applicant applicant) {
        this.applicant = applicant;
    }

    public Resident getResident() {
        return resident;
    }

    public void setResident(Resident resident) {
        this.resident = resident;
    }

    public boolean isFromBarcHouse() {
        return fromBarcHouse;
    }

    public void setFromBarcHouse(boolean fromBarcHouse) {
        this.fromBarcHouse = fromBarcHouse;
    }

    public ChecklistItem getItem() {
        return item;
    }

    public void setItem(ChecklistItem item) {
        this.item = item;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public boolean isSignatureRequired() {
        return signatureRequired;
    }

    public void setSignatureRequired(boolean signatureRequired) {
        this.signatureRequired = signatureRequired;
    }

    public Document getReplyTo() {
        return replyTo;
    }

    public void setReplyTo(Document replyTo) {
        this.replyTo = replyTo;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public String getStoredName() {
        return storedName;
    }

    public void setStoredName(String storedName) {
        this.storedName = storedName;
    }

    public String getContentType() {
        return contentType;
    }

    public void setContentType(String contentType) {
        this.contentType = contentType;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public void setSizeBytes(long sizeBytes) {
        this.sizeBytes = sizeBytes;
    }

    public LocalDateTime getUploadedAt() {
        return uploadedAt;
    }

    public void setUploadedAt(LocalDateTime uploadedAt) {
        this.uploadedAt = uploadedAt;
    }

    public String getUploadedBy() {
        return uploadedBy;
    }

    public void setUploadedBy(String uploadedBy) {
        this.uploadedBy = uploadedBy;
    }

    public DocumentReview getReview() {
        return review;
    }

    public void setReview(DocumentReview review) {
        this.review = review;
    }

    public String getReviewNote() {
        return reviewNote;
    }

    public void setReviewNote(String reviewNote) {
        this.reviewNote = reviewNote;
    }

    public LocalDateTime getReviewedAt() {
        return reviewedAt;
    }

    public void setReviewedAt(LocalDateTime reviewedAt) {
        this.reviewedAt = reviewedAt;
    }
}
