package barchouse_backend.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.persistence.*;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.Set;

/**
 * A prospective resident whose application Donna has approved. They sign
 * in to the applicant portal (username like IRENE-(01)-(THANDI)) to upload
 * the checklist documents. After final approval they create a resident
 * profile, and their documents move across to it.
 */
@Entity
@Table(name = "applicants")
public class Applicant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // The website application this came from (kept as a plain id, so
    // deleting the application never breaks the applicant)
    private Long applicationId;

    private String name;

    private String email;

    private String phone;

    private String house;

    private String roomNumber;

    @Column(unique = true)
    private String username;

    // Empty until they choose one with the setup link
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String password;

    @Enumerated(EnumType.STRING)
    private ApplicantStage stage = ApplicantStage.DOCUMENTS;


    // ==========================================
    // SETUP LINK (choose your password)
    // Only a hash of the link's code is stored.
    // ==========================================

    @JsonIgnore
    private String setupTokenHash;

    private LocalDateTime setupTokenExpiresAt;


    // ==========================================
    // CHECKLIST ITEMS NOT NEEDED FOR THIS PERSON
    // ==========================================

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "applicant_items_not_needed",
            joinColumns = @JoinColumn(name = "applicant_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "item")
    private Set<ChecklistItem> itemsNotNeeded = EnumSet.noneOf(ChecklistItem.class);


    // ==========================================
    // DATES
    // ==========================================

    private LocalDateTime approvedAt;

    private LocalDateTime finalApprovedAt;

    private LocalDateTime resetRequestedAt;

    // Resident profile created from this applicant
    private Long residentId;


    // ==========================================
    // SIGN-IN LIMIT
    // ==========================================

    private Integer failedLoginAttempts = 0;

    private LocalDateTime lockedUntil;


    public Applicant() {
    }


    // ==========================================
    // CAN THEY SIGN IN?
    // ==========================================

    public boolean canSignIn() {
        return password != null && stage != ApplicantStage.MOVED_IN;
    }

    public boolean isPasswordSet() {
        return password != null;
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

    public Long getApplicationId() {
        return applicationId;
    }

    public void setApplicationId(Long applicationId) {
        this.applicationId = applicationId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getHouse() {
        return house;
    }

    public void setHouse(String house) {
        this.house = house;
    }

    public String getRoomNumber() {
        return roomNumber;
    }

    public void setRoomNumber(String roomNumber) {
        this.roomNumber = roomNumber;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public ApplicantStage getStage() {
        return stage;
    }

    public void setStage(ApplicantStage stage) {
        this.stage = stage;
    }

    public String getSetupTokenHash() {
        return setupTokenHash;
    }

    public void setSetupTokenHash(String setupTokenHash) {
        this.setupTokenHash = setupTokenHash;
    }

    public LocalDateTime getSetupTokenExpiresAt() {
        return setupTokenExpiresAt;
    }

    public void setSetupTokenExpiresAt(LocalDateTime setupTokenExpiresAt) {
        this.setupTokenExpiresAt = setupTokenExpiresAt;
    }

    public Set<ChecklistItem> getItemsNotNeeded() {
        return itemsNotNeeded;
    }

    public void setItemsNotNeeded(Set<ChecklistItem> itemsNotNeeded) {
        this.itemsNotNeeded = itemsNotNeeded;
    }

    public LocalDateTime getApprovedAt() {
        return approvedAt;
    }

    public void setApprovedAt(LocalDateTime approvedAt) {
        this.approvedAt = approvedAt;
    }

    public LocalDateTime getFinalApprovedAt() {
        return finalApprovedAt;
    }

    public void setFinalApprovedAt(LocalDateTime finalApprovedAt) {
        this.finalApprovedAt = finalApprovedAt;
    }

    public LocalDateTime getResetRequestedAt() {
        return resetRequestedAt;
    }

    public void setResetRequestedAt(LocalDateTime resetRequestedAt) {
        this.resetRequestedAt = resetRequestedAt;
    }

    public Long getResidentId() {
        return residentId;
    }

    public void setResidentId(Long residentId) {
        this.residentId = residentId;
    }

    public int getFailedLoginAttempts() {
        return failedLoginAttempts == null ? 0 : failedLoginAttempts;
    }

    public void setFailedLoginAttempts(Integer failedLoginAttempts) {
        this.failedLoginAttempts = failedLoginAttempts;
    }

    public LocalDateTime getLockedUntil() {
        return lockedUntil;
    }

    public void setLockedUntil(LocalDateTime lockedUntil) {
        this.lockedUntil = lockedUntil;
    }
}
