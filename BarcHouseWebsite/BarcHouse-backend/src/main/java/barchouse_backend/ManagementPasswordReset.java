package barchouse_backend;

import barchouse_backend.service.PasswordService;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

/**
 * Emergency reset for a forgotten MANAGEMENT password (residents and
 * applicants are reset from the dashboard instead).
 *
 * Only someone with access to the server can run it:
 *
 *   ./reset-management-password.ps1 USERNAME
 *
 * which starts the backend with --reset-management-password=USERNAME
 * (and no website), prints a temporary password once, and stops.
 * At their next sign-in they must choose a new password.
 */
@Component
class ManagementPasswordReset implements ApplicationRunner {

    private final PasswordService passwordService;

    private final ApplicationContext context;

    ManagementPasswordReset(PasswordService passwordService, ApplicationContext context) {
        this.passwordService = passwordService;
        this.context = context;
    }

    @Override
    public void run(ApplicationArguments args) {

        if (!args.containsOption("reset-management-password")) {
            return;
        }

        String username = args.getOptionValues("reset-management-password").get(0).trim();
        int exitCode = 0;

        try {

            String temporaryPassword = passwordService.resetManagementPassword(username);

            System.out.println();
            System.out.println("==================================================");
            System.out.println(" Management password reset for " + username);
            System.out.println(" Temporary password:  " + temporaryPassword);
            System.out.println(" They'll choose a new password when they sign in.");
            System.out.println("==================================================");
            System.out.println();

        } catch (IllegalArgumentException e) {

            System.out.println();
            System.out.println("Reset failed: " + e.getMessage());
            System.out.println();
            exitCode = 1;
        }

        // A one-off job: stop once done
        int code = exitCode;
        System.exit(SpringApplication.exit(context, () -> code));
    }
}
