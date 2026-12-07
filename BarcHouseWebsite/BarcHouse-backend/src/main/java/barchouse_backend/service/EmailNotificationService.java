package barchouse_backend.service;

import barchouse_backend.entity.Applicant;
import barchouse_backend.entity.Application;
import barchouse_backend.entity.Enquiry;

import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.format.DateTimeFormatter;

/**
 * Emails Donna when a new accommodation application comes in, and emails
 * applicants when they are approved and when they get final approval.
 *
 * Runs in the background (@Async), so a slow or failed email never
 * delays or breaks the applicant's submission. Mailbox settings come from
 * the MAIL_USERNAME / MAIL_PASSWORD environment variables; without them
 * the email is skipped and a warning is logged.
 */
@Service
public class EmailNotificationService {

    private static final Logger log =
            LoggerFactory.getLogger(EmailNotificationService.class);

    private static final DateTimeFormatter WHEN =
            DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm");

    private static final DateTimeFormatter BORN =
            DateTimeFormatter.ofPattern("d MMMM yyyy");

    private final JavaMailSender mailSender;

    private final String fromAddress;

    private final String password;

    private final String notifyAddress;


    public EmailNotificationService(
            JavaMailSender mailSender,
            @Value("${spring.mail.username:}") String fromAddress,
            @Value("${spring.mail.password:}") String password,
            @Value("${barchouse.notify-email}") String notifyAddress) {

        this.mailSender = mailSender;
        this.fromAddress = fromAddress;
        this.password = password;
        this.notifyAddress = notifyAddress;
    }


    // ==========================================
    // IS EMAIL SET UP?
    // ==========================================

    public boolean isConfigured() {
        return !fromAddress.isBlank() && !password.isBlank();
    }


    // ==========================================
    // NEW APPLICATION
    // ==========================================

    @Async
    public void sendNewApplicationAlert(Application application) {

        if (!isConfigured()) {
            log.warn("New application email not sent: set MAIL_USERNAME and "
                    + "MAIL_PASSWORD to turn on email alerts.");
            return;
        }

        try {

            SimpleMailMessage email = new SimpleMailMessage();

            email.setFrom(fromAddress);
            email.setTo(notifyAddress);
            email.setSubject(buildSubject(application));
            email.setText(buildBody(application));

            // Lets Donna answer the applicant with a plain "Reply"
            String applicantEmail = validEmailOrNull(application.getEmail());
            if (applicantEmail != null) {
                email.setReplyTo(applicantEmail);
            }

            mailSender.send(email);

            log.info("New application email sent to {} (application {}).",
                    notifyAddress, application.getId());

        } catch (Exception e) {

            // The application is already saved; only the alert failed.
            log.error("New application email failed (application {}): {}",
                    application.getId(), e.getMessage());
        }
    }


    // ==========================================
    // NEW ENQUIRY (Irene / Karoo page form)
    // ==========================================

    @Async
    public void sendNewEnquiryAlert(Enquiry enquiry) {

        if (!isConfigured()) {
            log.warn("New enquiry email not sent: set MAIL_USERNAME and "
                    + "MAIL_PASSWORD to turn on email alerts.");
            return;
        }

        try {

            SimpleMailMessage email = new SimpleMailMessage();

            email.setFrom(fromAddress);
            email.setTo(notifyAddress);
            email.setSubject("New Barc House enquiry: "
                    + oneLine(orDefault(enquiry.getName(), "Someone"))
                    + (enquiry.getResidence() == null ? "" : " (" + enquiry.getResidence() + ")"));
            email.setText(buildEnquiryBody(enquiry));

            // Lets Donna answer with a plain "Reply"
            String enquirerEmail = validEmailOrNull(enquiry.getEmail());
            if (enquirerEmail != null) {
                email.setReplyTo(enquirerEmail);
            }

            mailSender.send(email);

            log.info("New enquiry email sent to {} (enquiry {}).", notifyAddress, enquiry.getId());

        } catch (Exception e) {

            // The enquiry is already saved; only the alert failed.
            log.error("New enquiry email failed (enquiry {}): {}", enquiry.getId(), e.getMessage());
        }
    }


    String buildEnquiryBody(Enquiry enquiry) {

        return "A new enquiry has come in from the "
                + orDefault(enquiry.getResidence(), "website") + " page.\n\n"
                + "Name:         " + orDefault(enquiry.getName(), "Not provided") + "\n"
                + "Email:        " + orDefault(enquiry.getEmail(), "Not provided") + "\n"
                + "Phone:        " + orDefault(enquiry.getPhone(), "Not provided") + "\n"
                + "Institution:  " + orDefault(enquiry.getInstitution(), "Not provided") + "\n"
                + "Sent:         " + (enquiry.getSubmittedAt() == null
                        ? "Just now" : enquiry.getSubmittedAt().format(WHEN)) + "\n\n"
                + "Message:\n"
                + orDefault(enquiry.getMessage(), "No message.") + "\n\n"
                + "Reply to this email to answer them directly.\n"
                + "To mark it as answered, open Enquiries on the Barc House "
                + "management dashboard.\n";
    }


    // ==========================================
    // APPROVED: TO THE APPLICANT
    // Donna's message (she can edit it before sending), then the
    // username and the link to choose a password.
    // ==========================================

    @Async
    public void sendApplicantApproval(
            Applicant applicant,
            String message,
            String setupLink,
            String loginUrl) {

        sendToApplicant(
                applicant,
                "Your Barc House application has been approved",
                "Hi " + firstName(applicant.getName()) + ",\n\n"
                        + message.trim() + "\n\n"
                        + "YOUR APPLICANT PORTAL\n"
                        + "Username:  " + applicant.getUsername() + "\n\n"
                        + "Choose your password here (the link works once, for "
                        + ApplicantService.SETUP_LINK_DAYS + " days):\n"
                        + setupLink + "\n\n"
                        + "After that, sign in at " + loginUrl + " under "
                        + "\"Prospective applicants\" to see the documents we need.\n\n"
                        + "Kind regards,\n"
                        + "Donna\n"
                        + "Barc House Student Accommodation\n");
    }


    // The editable part of the approval email, as first shown to Donna
    public String defaultApprovalMessage(String house, String roomNumber) {

        return "Good news: your application for Barc House " + titleCase(house)
                + ", room " + roomNumber + ", has been approved.\n\n"
                + "The next step is to upload your documents (ID copies, bank "
                + "statements and the signed forms). Your applicant portal has "
                + "the full checklist, and the forms you need to sign are there "
                + "to download.\n\n"
                + "Good to know: the deposit is 1½ × the monthly rent, there is a "
                + "once-off admin fee of R650, and rent is paid upfront for the "
                + "next month. Barc House is not NSFAS accredited.\n\n"
                + "Any questions? Reply to this email or call Donna on 083 443 2592.";
    }


    // ==========================================
    // FINAL APPROVAL: TO THE APPLICANT
    // ==========================================

    @Async
    public void sendFinalApproval(Applicant applicant, String loginUrl) {

        sendToApplicant(
                applicant,
                "Final approval: create your Barc House resident profile",
                "Hi " + firstName(applicant.getName()) + ",\n\n"
                        + "Thank you for sending all your documents. You have "
                        + "final approval for Barc House " + titleCase(applicant.getHouse())
                        + ", room " + applicant.getRoomNumber() + ".\n\n"
                        + "The last step is to create your resident profile:\n"
                        + "1. Sign in to your applicant portal at " + loginUrl + "\n"
                        + "2. Click \"Create resident profile\". Your details are "
                        + "filled in for you; just choose your resident password.\n\n"
                        + "Your documents move across to your resident account, and "
                        + "Donna will switch it on.\n\n"
                        + "Kind regards,\n"
                        + "Donna\n"
                        + "Barc House Student Accommodation\n");
    }


    private void sendToApplicant(Applicant applicant, String subject, String body) {

        String to = validEmailOrNull(applicant.getEmail());

        if (!isConfigured() || to == null) {
            log.warn("Email to applicant {} not sent: {}", applicant.getId(),
                    to == null ? "no valid email address"
                            : "set MAIL_USERNAME and MAIL_PASSWORD to turn on emails");
            return;
        }

        try {

            SimpleMailMessage email = new SimpleMailMessage();

            email.setFrom(fromAddress);
            email.setTo(to);
            email.setSubject(subject);
            email.setText(body);

            // Their reply goes to Donna, not the sending account
            String donna = validEmailOrNull(notifyAddress);
            if (donna != null) {
                email.setReplyTo(donna);
            }

            mailSender.send(email);

            log.info("Email \"{}\" sent to applicant {}.", subject, applicant.getId());

        } catch (Exception e) {

            log.error("Email to applicant {} failed: {}", applicant.getId(), e.getMessage());
        }
    }


    // ==========================================
    // MESSAGE CONTENT
    // ==========================================

    String buildSubject(Application application) {

        String residence = orEmpty(application.getResidence());
        String room = orEmpty(application.getRoom());

        // Room names from the website already start with the
        // residence ("Irene Room 14 - ..."), so don't repeat it
        String where = (!residence.isEmpty() && room.startsWith(residence)
                ? room
                : (residence + " " + room)).trim();

        return "New Barc House application: "
                + oneLine(orDefault(application.getName(), "Unknown applicant"))
                + (where.isEmpty() ? "" : " (" + oneLine(where) + ")");
    }


    String buildBody(Application application) {

        return "A new accommodation application has come in.\n\n"
                + "Name:        " + orDefault(application.getName(), "Not provided") + "\n"
                + "Born:        " + (application.getDateOfBirth() == null ? "Not provided"
                        : application.getDateOfBirth().format(BORN) + " (age " + application.getAge() + ")") + "\n"
                + "Phone:       " + orDefault(application.getPhone(), "Not provided") + "\n"
                + "Email:       " + orDefault(application.getEmail(), "Not provided") + "\n"
                + "Occupation:  " + orDefault(application.getOccupation(), "Not provided") + "\n"
                + "Residence:   " + orDefault(application.getResidence(), "Not provided") + "\n"
                + "Room:        " + orDefault(application.getRoom(), "Not provided") + "\n"
                + "Submitted:   " + (application.getSubmittedAt() == null
                        ? "Just now" : application.getSubmittedAt().format(WHEN)) + "\n\n"
                + "Message:\n"
                + orDefault(application.getMessage(), "No message provided.") + "\n\n"
                + "Reply to this email to answer the applicant directly.\n"
                + "To mark it as contacted, open Accommodation Applications "
                + "on the Barc House management dashboard.\n";
    }


    // ==========================================
    // HELPERS
    // ==========================================

    // Subjects must be a single line
    private static String oneLine(String value) {
        String flat = value.replaceAll("[\\r\\n\\t]+", " ").trim();
        return flat.length() > 80 ? flat.substring(0, 80) + "…" : flat;
    }

    static String firstName(String name) {
        if (name == null || name.isBlank()) return "there";
        return oneLine(name).split(" ")[0];
    }

    private static String titleCase(String value) {
        if (value == null || value.isBlank()) return "";
        String lower = value.trim().toLowerCase();
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }

    private static String orEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String orDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private static String validEmailOrNull(String value) {

        if (value == null || value.isBlank()) return null;

        try {
            InternetAddress address = new InternetAddress(value.trim(), true);
            address.validate();
            return address.getAddress();
        } catch (AddressException e) {
            return null;
        }
    }
}
