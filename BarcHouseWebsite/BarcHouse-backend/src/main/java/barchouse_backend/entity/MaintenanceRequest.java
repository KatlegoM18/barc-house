package barchouse_backend.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "maintenance_requests")
public class MaintenanceRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "resident_id", nullable = false)
    private Resident resident;

    private String description;

    private LocalDateTime submittedAt;

    @Enumerated(EnumType.STRING)
    private RequestStatus status;

    private String rejectionReason;

    private LocalDateTime fixedAt;

    // Optional photo of the problem. The file is stored privately
    // (see DocumentService) and only shown through getPhotoUrl().
    @JsonIgnore
    private String photoStoredName;

    @JsonIgnore
    private String photoContentType;

    public MaintenanceRequest() {
    }

    // Where the resident and management can see the photo
    @JsonProperty("photoUrl")
    public String getPhotoUrl() {
        return id != null && photoStoredName != null
                ? "/api/maintenance/" + id + "/photo"
                : null;
    }

    public String getPhotoStoredName() {
        return photoStoredName;
    }

    public void setPhotoStoredName(String photoStoredName) {
        this.photoStoredName = photoStoredName;
    }

    public String getPhotoContentType() {
        return photoContentType;
    }

    public void setPhotoContentType(String photoContentType) {
        this.photoContentType = photoContentType;
    }

    public MaintenanceRequest(Resident resident, String description) {
        this.resident = resident;
        this.description = description;
        this.submittedAt = LocalDateTime.now();
        this.status = RequestStatus.SUBMITTED;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Resident getResident() {
        return resident;
    }

    public void setResident(Resident resident) {
        this.resident = resident;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public LocalDateTime getSubmittedAt() {
        return submittedAt;
    }

    public void setSubmittedAt(LocalDateTime submittedAt) {
        this.submittedAt = submittedAt;
    }

    public RequestStatus getStatus() {
        return status;
    }

    public void setStatus(RequestStatus status) {
        this.status = status;
    }

    public String getRejectionReason() {
        return rejectionReason;
    }

    public void setRejectionReason(String rejectionReason) {
        this.rejectionReason = rejectionReason;
    }

    public LocalDateTime getFixedAt() {
        return fixedAt;
    }

    public void setFixedAt(LocalDateTime fixedAt) {
        this.fixedAt = fixedAt;
    }
}