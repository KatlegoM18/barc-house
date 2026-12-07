package barchouse_backend.entity;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "residents")
public class Resident {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;

    private String email;

    private String roomNumber;

    private String house;

    private String username;

    // Accepted when management adds a resident,
    // but never sent back out in API responses.
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String password;

    // ==========================================
    // ACCOUNT STATUS
    // ==========================================

    // Active residents are allowed to log in.
    private boolean active = true;

    // New self-registered residents wait
    // for management approval.
    private boolean pending = false;


    // ==========================================
    // PASSWORD RESET
    // ==========================================

    // Set when management issues a temporary password.
    // The resident must choose a new one at next sign-in.
    // (Boolean so existing rows without a value read as false.)
    private Boolean mustChangePassword = false;

    // Set when the resident uses "Forgot password?" on the
    // login page; cleared once management resets the password.
    private LocalDateTime resetRequestedAt;


    // ==========================================
    // SIGN-IN LIMIT
    // ==========================================

    // Wrong passwords in a row. After 5, the account is
    // locked until lockedUntil (15 minutes).
    private Integer failedLoginAttempts = 0;

    private LocalDateTime lockedUntil;


    // ==========================================
    // CONSTRUCTORS
    // ==========================================

    public Resident() {
    }


    public Resident(
            String name,
            String email,
            String roomNumber,
            String house,
            String username,
            String password) {

        this.name = name;

        this.email = email;

        this.roomNumber = roomNumber;

        this.house = house;

        this.username = username;

        this.password = password;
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


    public String getRoomNumber() {
        return roomNumber;
    }


    public void setRoomNumber(String roomNumber) {
        this.roomNumber = roomNumber;
    }


    public String getHouse() {
        return house;
    }


    public void setHouse(String house) {
        this.house = house;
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


    // ==========================================
    // ACTIVE STATUS
    // ==========================================

    public boolean isActive() {
        return active;
    }


    public void setActive(boolean active) {
        this.active = active;
    }


    // ==========================================
    // PENDING STATUS
    // ==========================================

    public boolean isPending() {
        return pending;
    }


    public void setPending(boolean pending) {
        this.pending = pending;
    }


    // ==========================================
    // PASSWORD RESET
    // ==========================================

    public boolean isMustChangePassword() {
        return Boolean.TRUE.equals(mustChangePassword);
    }


    public void setMustChangePassword(boolean mustChangePassword) {
        this.mustChangePassword = mustChangePassword;
    }


    public LocalDateTime getResetRequestedAt() {
        return resetRequestedAt;
    }


    public void setResetRequestedAt(LocalDateTime resetRequestedAt) {
        this.resetRequestedAt = resetRequestedAt;
    }


    // ==========================================
    // SIGN-IN LIMIT
    // ==========================================

    public int getFailedLoginAttempts() {
        return failedLoginAttempts == null ? 0 : failedLoginAttempts;
    }


    public void setFailedLoginAttempts(int failedLoginAttempts) {
        this.failedLoginAttempts = failedLoginAttempts;
    }


    public LocalDateTime getLockedUntil() {
        return lockedUntil;
    }


    public void setLockedUntil(LocalDateTime lockedUntil) {
        this.lockedUntil = lockedUntil;
    }

}