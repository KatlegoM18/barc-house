package barchouse_backend.security;

import barchouse_backend.entity.Applicant;
import barchouse_backend.entity.ManagementUser;
import barchouse_backend.repository.ApplicantRepository;
import barchouse_backend.entity.Resident;
import barchouse_backend.repository.ManagementUserRepository;
import barchouse_backend.repository.ResidentRepository;
import barchouse_backend.service.LoginAttemptService;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class CustomUserDetailsService implements UserDetailsService {

    private final ManagementUserRepository managementUserRepository;
    private final ResidentRepository residentRepository;

    private final ApplicantRepository applicantRepository;

    public CustomUserDetailsService(
            ManagementUserRepository managementUserRepository,
            ResidentRepository residentRepository,
            ApplicantRepository applicantRepository) {

        this.managementUserRepository = managementUserRepository;
        this.residentRepository = residentRepository;
        this.applicantRepository = applicantRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String username)
            throws UsernameNotFoundException {

        // ==========================================
        // CHECK MANAGEMENT USER
        // ==========================================

        ManagementUser managementUser =
                managementUserRepository
                        .findByUsername(username)
                        .orElse(null);

        if (managementUser != null) {

            return User.builder()
                    .username(
                            managementUser.getUsername())
                    .password(
                            managementUser.getPassword())
                    .roles("MANAGEMENT")
                    // Locked after too many wrong passwords
                    // (checked before the password is)
                    .accountLocked(
                            LoginAttemptService.isLocked(
                                    managementUser.getLockedUntil()))
                    .build();
        }


        // ==========================================
        // CHECK PROSPECTIVE APPLICANT
        // Can sign in once they've chosen a password,
        // until they become a resident.
        // ==========================================

        Applicant applicant =
                applicantRepository
                        .findByUsername(username)
                        .orElse(null);

        if (applicant != null) {

            // No password chosen yet: same "wrong username or password"
            if (!applicant.isPasswordSet()) {
                throw new UsernameNotFoundException("No password set: " + username);
            }

            return User.builder()
                    .username(applicant.getUsername())
                    .password(applicant.getPassword())
                    .roles("APPLICANT")
                    // Closed once they've become a resident
                    .disabled(!applicant.canSignIn())
                    .accountLocked(
                            LoginAttemptService.isLocked(
                                    applicant.getLockedUntil()))
                    .build();
        }


        // ==========================================
        // CHECK RESIDENT
        // ==========================================

        Resident resident =
                residentRepository
                        .findByUsername(username)
                        .orElseThrow(() ->
                                new UsernameNotFoundException(
                                        "User not found: "
                                                + username));


        // ==========================================
        // RESIDENT ACCOUNT STATUS
        // ==========================================

        return User.builder()
                .username(
                        resident.getUsername())
                .password(
                        resident.getPassword())
                .roles("RESIDENT")
                .disabled(
                        !resident.isActive())
                // Locked after too many wrong passwords
                // (checked before the password is)
                .accountLocked(
                        LoginAttemptService.isLocked(
                                resident.getLockedUntil()))
                .build();
    }
}