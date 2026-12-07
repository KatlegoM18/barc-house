package barchouse_backend;

import barchouse_backend.service.CaptchaService;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.when;

import barchouse_backend.entity.Application;
import barchouse_backend.repository.ApplicationRepository;
import barchouse_backend.service.EmailNotificationService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * New applications email Donna. The real mail sender is swapped for a
 * stand-in that records what would be sent, so no email leaves.
 * Uses its own throwaway database (barchouse_test).
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:mysql://localhost:3306/barchouse_test?createDatabaseIfNotExist=true",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        // Spam limits are tested in SpamProtectionTest
        "barchouse.limits.applications-per-hour=1000",
        "barchouse.limits.registrations-per-hour=1000",
        "barchouse.limits.reset-requests-per-hour=1000",
        "spring.mail.username=alerts@example.com",
        "spring.mail.password=test-app-password",
        "barchouse.notify-email=donna@barchouse.co.za"
})
@AutoConfigureMockMvc
class EmailAlertTest {

    // Stand-in for Cloudflare: every "I'm human" check passes here
    @MockitoBean
    private CaptchaService captchaService;

    @Autowired private MockMvc mockMvc;
    @Autowired private ApplicationRepository applicationRepository;

    @MockitoBean private JavaMailSender mailSender;


    @BeforeEach
    void setUp() {

        when(captchaService.verify(nullable(String.class), nullable(String.class)))
                .thenReturn(true);

        applicationRepository.deleteAll();
        reset(mailSender);
    }


    @Test
    void newApplicationEmailsDonna() throws Exception {

        submit("{\"name\":\"Naledi Mokoena\",\"phone\":\"082 000 0000\","
                + "\"email\":\"naledi@example.com\",\"occupation\":\"Student at CPUT\","
                + "\"residence\":\"Irene\",\"room\":\"Irene Room 14 - R4 900 per month\","
                + "\"message\":\"Hoping to move in January.\"}");

        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, timeout(5000)).send(sent.capture());

        SimpleMailMessage email = sent.getValue();

        assertThat(email.getTo()).containsExactly("donna@barchouse.co.za");
        assertThat(email.getFrom()).isEqualTo("alerts@example.com");
        assertThat(email.getReplyTo()).isEqualTo("naledi@example.com");
        assertThat(email.getSubject())
                .isEqualTo("New Barc House application: Naledi Mokoena (Irene Room 14 - R4 900 per month)");
        assertThat(email.getText())
                .contains("Phone:       082 000 0000")
                .contains("Occupation:  Student at CPUT")
                .contains("Hoping to move in January.");

        System.out.println("\n----- EMAIL DONNA WOULD GET -----\nSubject: " + email.getSubject()
                + "\nReply-To: " + email.getReplyTo() + "\n\n" + email.getText() + "---------------------------------\n");
    }


    @Test
    void namesCannotAddExtraEmailHeaders() throws Exception {

        submit("{\"name\":\"Evil\\r\\nBcc: everyone@example.com\",\"email\":\"not-an-email\"}");

        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, timeout(5000)).send(sent.capture());

        assertThat(sent.getValue().getSubject()).doesNotContain("\r").doesNotContain("\n");
        assertThat(sent.getValue().getBcc()).isNull();
        // An invalid applicant email isn't used as Reply-To
        assertThat(sent.getValue().getReplyTo()).isNull();
    }


    @Test
    void aFailedEmailNeverLosesTheApplication() throws Exception {

        doThrow(new MailSendException("Gmail is down")).when(mailSender).send(any(SimpleMailMessage.class));

        submit("{\"name\":\"Still Saved\"}");

        verify(mailSender, timeout(5000)).send(any(SimpleMailMessage.class));
        assertThat(applicationRepository.findAll())
                .extracting(Application::getName)
                .containsExactly("Still Saved");
    }


    @Test
    void nothingIsSentWhenGmailIsNotSetUp() {

        JavaMailSender standIn = mock(JavaMailSender.class);

        EmailNotificationService notConfigured =
                new EmailNotificationService(standIn, "", "", "donna@barchouse.co.za");

        Application application = new Application();
        application.setName("Someone");

        notConfigured.sendNewApplicationAlert(application);

        assertThat(notConfigured.isConfigured()).isFalse();
        verify(standIn, after(300).never()).send(any(SimpleMailMessage.class));
    }


    private void submit(String json) throws Exception {

        mockMvc.perform(post("/api/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dateOfBirth\":\"2004-05-01\"," + json.substring(1)))
                .andExpect(status().isOk());
    }
}
