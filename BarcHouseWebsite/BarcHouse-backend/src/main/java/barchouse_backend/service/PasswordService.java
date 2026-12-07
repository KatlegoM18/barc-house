package barchouse_backend.service;

import barchouse_backend.entity.Applicant;
import barchouse_backend.entity.ManagementUser;
import barchouse_backend.repository.ApplicantRepository;
import barchouse_backend.entity.Resident;
import barchouse_backend.repository.ManagementUserRepository;
import barchouse_backend.repository.ResidentRepository;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.LocalDateTime;

@Service
public class PasswordService {

    // Letters and digits that are hard to mix up when read aloud
    // or typed from a WhatsApp message (no 0/O, 1/l/I).
    private static final String TEMP_PASSWORD_CHARACTERS =
            "ABCDEFGHJKMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789";

    private static final int TEMP_PASSWORD_LENGTH = 10;

    public static final int MIN_PASSWORD_LENGTH = 8;

    // The password scrambling (BCrypt) only uses the first 72 bytes,
    // and very long passwords are a way to overload the server
    public static final int MAX_PASSWORD_LENGTH = 64;

    // Same rule everywhere a password is chosen
    public static void checkPasswordLength(String password) {

        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalArgumentException(
                    "Your password must be at least " + MIN_PASSWORD_LENGTH + " characters.");
        }

        if (password.length() > MAX_PASSWORD_LENGTH) {
            throw new IllegalArgumentException(
                    "Your password can be at most " + MAX_PASSWORD_LENGTH + " characters.");
        }
    }

    private final SecureRandom random = new SecureRandom();

    private final ResidentRepository residentRepository;

    private final ManagementUserRepository managementUserRepository;

    private final ApplicantRepository applicantRepository;

    private final PasswordEncoder passwordEncoder;


    // ==========================================
    // CONSTRUCTOR
    // ==========================================

    public PasswordService(
            ResidentRepository residentRepository,
            ManagementUserRepository managementUserRepository,
            ApplicantRepository applicantRepository,
            PasswordEncoder passwordEncoder) {

        this.residentRepository = residentRepository;
        this.managementUserRepository = managementUserRepository;
        this.applicantRepository = applicantRepository;
        this.passwordEncoder = passwordEncoder;
    }


    // ==========================================
    // FORGOT PASSWORD (RESIDENT, NOT SIGNED IN)
    // ==========================================

    // Flags the account so management sees the request on the
    // dashboard. Does nothing for unknown usernames, and the caller
    // always shows the same reply, so usernames can't be checked.
    public void requestReset(String username) {

        if (username == null || username.isBlank()) {
            return;
        }

        residentRepository
                .findByUsername(username.trim().toUpperCase())
                .ifPresent(resident -> {

                    if (resident.getResetRequestedAt() == null) {
                        resident.setResetRequestedAt(LocalDateTime.now());
                        residentRepository.save(resident);
                    }
                });

        // Applicants get a new setup link from management instead
        applicantRepository
                .findByUsername(username.trim().toUpperCase())
                .ifPresent(applicant -> {

                    if (applicant.getResetRequestedAt() == null) {
                        applicant.setResetRequestedAt(LocalDateTime.now());
                        applicantRepository.save(applicant);
                    }
                });
    }


    // ==========================================
    // RESET PASSWORD (MANAGEMENT)
    // ==========================================

    // Gives the resident a one-time temporary password and returns
    // it so management can pass it on. The resident must choose a
    // new password at their next sign-in.
    public String resetResidentPassword(Long residentId) {

        Resident resident =
                residentRepository
                        .findById(residentId)
                        .orElseThrow(() ->
                                new RuntimeException("Resident not found"));

        String temporaryPassword = generateTemporaryPassword();

        resident.setPassword(passwordEncoder.encode(temporaryPassword));
        resident.setMustChangePassword(true);
        resident.setResetRequestedAt(null);

        // A reset also lifts any lock from too many wrong passwords
        resident.setFailedLoginAttempts(0);
        resident.setLockedUntil(null);

        residentRepository.save(resident);

        return temporaryPassword;
    }


    // ==========================================
    // CHANGE PASSWORD (SIGNED-IN USER)
    // ==========================================

    // Works for residents and management. Throws with a message
    // the page can show if anything is wrong.
    public void changePassword(
            String username,
            String currentPassword,
            String newPassword) {

        checkPasswordLength(newPassword);

        if (currentPassword == null || currentPassword.isEmpty()) {
            throw new IllegalArgumentException(
                    "Please enter your current password.");
        }

        if (newPassword.equals(currentPassword)) {
            throw new IllegalArgumentException(
                    "Your new password must be different from your current one.");
        }


        // Management account

        ManagementUser managementUser =
                managementUserRepository
                        .findByUsername(username)
                        .orElse(null);

        if (managementUser != null) {

            checkCurrentPassword(currentPassword, managementUser.getPassword());

            managementUser.setPassword(passwordEncoder.encode(newPassword));
            managementUser.setMustChangePassword(false);
            managementUserRepository.save(managementUser);
            return;
        }


        // Prospective applicant account

        Applicant applicant =
                applicantRepository
                        .findByUsername(username)
                        .orElse(null);

        if (applicant != null) {

            checkCurrentPassword(currentPassword, applicant.getPassword());

            applicant.setPassword(passwordEncoder.encode(newPassword));
            applicantRepository.save(applicant);
            return;
        }


        // Resident account

        Resident resident =
                residentRepository
                        .findByUsername(username)
                        .orElseThrow(() ->
                                new IllegalArgumentException("Account not found."));

        checkCurrentPassword(currentPassword, resident.getPassword());

        resident.setPassword(passwordEncoder.encode(newPassword));
        resident.setMustChangePassword(false);
        residentRepository.save(resident);
    }


    // ==========================================
    // MUST THIS USER CHANGE THEIR PASSWORD?
    // ==========================================

    public boolean mustChangePassword(String username) {

        return residentRepository
                .findByUsername(username)
                .map(Resident::isMustChangePassword)
                .orElseGet(() -> managementUserRepository
                        .findByUsername(username)
                        .map(ManagementUser::isMustChangePassword)
                        .orElse(false));
    }


    // ==========================================
    // EMERGENCY RESET (MANAGEMENT)
    // Run on the server (see ManagementPasswordReset) when a
    // management password is forgotten. Returns a temporary
    // password; they choose a new one when they sign in.
    // ==========================================

    public String resetManagementPassword(String username) {

        ManagementUser manager =
                managementUserRepository
                        .findByUsername(username)
                        .orElseThrow(() ->
                                new IllegalArgumentException(
                                        "No management account called " + username));

        String temporaryPassword = generateTemporaryPassword();

        manager.setPassword(passwordEncoder.encode(temporaryPassword));
        manager.setMustChangePassword(true);
        manager.setFailedLoginAttempts(0);
        manager.setLockedUntil(null);

        managementUserRepository.save(manager);

        return temporaryPassword;
    }


    // ==========================================
    // HELPERS
    // ==========================================

    private void checkCurrentPassword(String given, String storedHash) {

        if (!passwordEncoder.matches(given, storedHash)) {
            throw new IllegalArgumentException(
                    "Your current password is incorrect.");
        }
    }


    private String generateTemporaryPassword() {

        StringBuilder password = new StringBuilder(TEMP_PASSWORD_LENGTH);

        for (int i = 0; i < TEMP_PASSWORD_LENGTH; i++) {
            password.append(
                    TEMP_PASSWORD_CHARACTERS.charAt(
                            random.nextInt(TEMP_PASSWORD_CHARACTERS.length())));
        }

        return password.toString();
    }
}
