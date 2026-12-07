package barchouse_backend.service;

import barchouse_backend.entity.Applicant;
import barchouse_backend.entity.ManagementUser;
import barchouse_backend.repository.ApplicantRepository;
import barchouse_backend.entity.Resident;
import barchouse_backend.repository.ManagementUserRepository;
import barchouse_backend.repository.ResidentRepository;

import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * Sign-in limit: after 5 wrong passwords in a row an account is
 * locked for 15 minutes. A successful sign-in, or a password reset
 * by management, clears the count. Uses a time limit rather than a
 * permanent lock, so nobody can lock a resident out for good.
 */
@Service
public class LoginAttemptService {

    public static final int MAX_FAILED_ATTEMPTS = 5;

    public static final int LOCK_MINUTES = 15;

    private final ResidentRepository residentRepository;

    private final ManagementUserRepository managementUserRepository;

    private final ApplicantRepository applicantRepository;


    public LoginAttemptService(
            ResidentRepository residentRepository,
            ManagementUserRepository managementUserRepository,
            ApplicantRepository applicantRepository) {

        this.residentRepository = residentRepository;
        this.managementUserRepository = managementUserRepository;
        this.applicantRepository = applicantRepository;
    }


    // ==========================================
    // IS THIS ACCOUNT LOCKED RIGHT NOW?
    // ==========================================

    public static boolean isLocked(LocalDateTime lockedUntil) {
        return lockedUntil != null && lockedUntil.isAfter(LocalDateTime.now());
    }


    // ==========================================
    // WRONG PASSWORD
    // ==========================================

    // Returns true if this attempt has just locked the account.
    // Unknown usernames are ignored (there's nothing to lock).
    public boolean recordFailure(String username) {

        if (username == null || username.isBlank()) {
            return false;
        }

        ManagementUser manager =
                managementUserRepository.findByUsername(username).orElse(null);

        if (manager != null) {

            if (isLocked(manager.getLockedUntil())) return true;

            int attempts = manager.getFailedLoginAttempts() + 1;
            boolean lockNow = attempts >= MAX_FAILED_ATTEMPTS;

            manager.setFailedLoginAttempts(lockNow ? 0 : attempts);
            manager.setLockedUntil(lockNow ? LocalDateTime.now().plusMinutes(LOCK_MINUTES) : null);
            managementUserRepository.save(manager);

            return lockNow;
        }

        Applicant applicant =
                applicantRepository.findByUsername(username).orElse(null);

        if (applicant != null) {

            if (isLocked(applicant.getLockedUntil())) return true;

            int attempts = applicant.getFailedLoginAttempts() + 1;
            boolean lockNow = attempts >= MAX_FAILED_ATTEMPTS;

            applicant.setFailedLoginAttempts(lockNow ? 0 : attempts);
            applicant.setLockedUntil(lockNow ? LocalDateTime.now().plusMinutes(LOCK_MINUTES) : null);
            applicantRepository.save(applicant);

            return lockNow;
        }

        Resident resident =
                residentRepository.findByUsername(username).orElse(null);

        if (resident != null) {

            if (isLocked(resident.getLockedUntil())) return true;

            int attempts = resident.getFailedLoginAttempts() + 1;
            boolean lockNow = attempts >= MAX_FAILED_ATTEMPTS;

            resident.setFailedLoginAttempts(lockNow ? 0 : attempts);
            resident.setLockedUntil(lockNow ? LocalDateTime.now().plusMinutes(LOCK_MINUTES) : null);
            residentRepository.save(resident);

            return lockNow;
        }

        return false;
    }


    // ==========================================
    // SUCCESSFUL SIGN-IN
    // ==========================================

    public void recordSuccess(String username) {

        managementUserRepository.findByUsername(username).ifPresent(manager -> {
            if (manager.getFailedLoginAttempts() != 0 || manager.getLockedUntil() != null) {
                manager.setFailedLoginAttempts(0);
                manager.setLockedUntil(null);
                managementUserRepository.save(manager);
            }
        });

        applicantRepository.findByUsername(username).ifPresent(applicant -> {
            if (applicant.getFailedLoginAttempts() != 0 || applicant.getLockedUntil() != null) {
                applicant.setFailedLoginAttempts(0);
                applicant.setLockedUntil(null);
                applicantRepository.save(applicant);
            }
        });

        residentRepository.findByUsername(username).ifPresent(resident -> {
            if (resident.getFailedLoginAttempts() != 0 || resident.getLockedUntil() != null) {
                resident.setFailedLoginAttempts(0);
                resident.setLockedUntil(null);
                residentRepository.save(resident);
            }
        });
    }
}
