package barchouse_backend.service;

import barchouse_backend.entity.Application;
import barchouse_backend.entity.ApplicationStatus;
import barchouse_backend.repository.ApplicationRepository;

import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class ApplicationService {

    private final ApplicationRepository applicationRepository;

    private final EmailNotificationService emailNotificationService;


    // ==========================================
    // CONSTRUCTOR
    // ==========================================

    public ApplicationService(
            ApplicationRepository applicationRepository,
            EmailNotificationService emailNotificationService) {

        this.applicationRepository =
                applicationRepository;

        this.emailNotificationService =
                emailNotificationService;
    }


    // ==========================================
    // SUBMIT APPLICATION
    // ==========================================

    public Application submitApplication(
            Application application) {

        // This comes from the public website. Ignore any id the
        // visitor sends, so it always creates a new application
        // and can never overwrite an existing one.

        application.setId(null);

        application.setStatus(
                ApplicationStatus.NEW
        );

        application.setSubmittedAt(
                LocalDateTime.now()
        );

        Application saved =
                applicationRepository.save(
                        application
                );


        // Email Donna in the background. If it fails,
        // the application is still saved.

        emailNotificationService
                .sendNewApplicationAlert(saved);

        return saved;
    }


    // ==========================================
    // GET ALL APPLICATIONS
    // ==========================================

    public List<Application> getAllApplications() {

        return applicationRepository
                .findAllByOrderBySubmittedAtDesc();
    }


    // ==========================================
    // GET APPLICATION BY ID
    // ==========================================

    public Application getApplicationById(
            Long id) {

        return applicationRepository
                .findById(id)
                .orElseThrow(() ->
                        new RuntimeException(
                                "Application not found"
                        )
                );
    }


    // ==========================================
    // UPDATE APPLICATION STATUS
    // ==========================================

    public Application updateStatus(
            Long id,
            ApplicationStatus status) {

        Application application =
                getApplicationById(id);

        application.setStatus(status);

        return applicationRepository.save(
                application
        );
    }


    // ==========================================
    // DELETE APPLICATION
    // ==========================================

    public void deleteApplication(
            Long id) {

        Application application =
                getApplicationById(id);

        applicationRepository.delete(
                application
        );
    }

}