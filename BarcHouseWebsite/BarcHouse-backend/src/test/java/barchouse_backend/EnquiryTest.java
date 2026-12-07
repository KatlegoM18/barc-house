package barchouse_backend;

import barchouse_backend.entity.Enquiry;
import barchouse_backend.repository.EnquiryRepository;
import barchouse_backend.service.CaptchaService;
import barchouse_backend.service.VisitorLimitService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The enquiry forms on the Irene and Karoo pages: saved for the
 * dashboard, Donna emailed, and the same spam protection as applications.
 *
 * Cloudflare and the mail server are replaced by stand-ins (nothing is
 * sent). Uses the throwaway barchouse_test database.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:mysql://localhost:3306/barchouse_test?createDatabaseIfNotExist=true",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "barchouse.limits.applications-per-hour=1000",
        "barchouse.limits.registrations-per-hour=1000",
        "barchouse.limits.reset-requests-per-hour=1000",
        "barchouse.limits.enquiries-per-hour=2",
        "spring.mail.username=alerts@example.com",
        "spring.mail.password=test-mail-password",
        "barchouse.notify-email=donna@barchouse.co.za"
})
@AutoConfigureMockMvc
class EnquiryTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private EnquiryRepository enquiryRepository;
    @Autowired private VisitorLimitService visitorLimitService;

    @MockitoBean private CaptchaService captchaService;
    @MockitoBean private JavaMailSender mailSender;


    @BeforeEach
    void setUp() {

        enquiryRepository.deleteAll();
        visitorLimitService.clear();
        reset(mailSender);

        when(captchaService.verify(nullable(String.class), nullable(String.class))).thenReturn(false);
        when(captchaService.verify(eq("human"), nullable(String.class))).thenReturn(true);
    }


    @Test
    void enquiryIsSavedAndDonnaIsEmailed() throws Exception {

        send("10.0.0.1", enquiry("Lerato Mokoena", "karoo", "human", ""))
                .andExpect(status().isOk());

        Enquiry saved = enquiryRepository.findAll().get(0);
        assertThat(saved.getName()).isEqualTo("Lerato Mokoena");
        assertThat(saved.getResidence()).isEqualTo("Karoo");
        assertThat(saved.getInstitution()).isEqualTo("CPUT");
        assertThat(saved.getSubmittedAt()).isNotNull();
        assertThat(saved.getAnsweredAt()).isNull();

        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, timeout(5000)).send(sent.capture());

        SimpleMailMessage email = sent.getValue();
        assertThat(email.getTo()).containsExactly("donna@barchouse.co.za");
        assertThat(email.getReplyTo()).isEqualTo("lerato@example.com");
        assertThat(email.getSubject()).isEqualTo("New Barc House enquiry: Lerato Mokoena (Karoo)");
        assertThat(email.getText()).contains("Karoo page", "CPUT", "Is a room still available?");
    }


    @Test
    void spamProtection() throws Exception {

        // No "I'm human" check: refused
        send("10.0.0.2", enquiry("Bot", "irene", "", ""))
                .andExpect(status().isBadRequest());

        // Honeypot filled in: looks fine to the bot, nothing saved or sent
        send("10.0.0.2", enquiry("Bot", "irene", "human", "http://spam.example"))
                .andExpect(status().isOk());

        assertThat(enquiryRepository.count()).isZero();
        verify(mailSender, after(500).never()).send(any(SimpleMailMessage.class));

        // Missing message, bad email, too long
        send("10.0.0.2", "{\"name\":\"A\",\"email\":\"a@example.com\",\"message\":\"\",\"captchaToken\":\"human\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Please fill in your name, email and message."));

        send("10.0.0.2", "{\"name\":\"A\",\"email\":\"not-an-email\",\"message\":\"Hi\",\"captchaToken\":\"human\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Please check your email address."));

        send("10.0.0.2", "{\"name\":\"A\",\"email\":\"a@example.com\",\"message\":\"" + "x".repeat(2001)
                        + "\",\"captchaToken\":\"human\"}")
                .andExpect(status().isBadRequest());

        // Limit: 2 an hour per visitor (set above), others unaffected
        send("10.0.0.3", enquiry("One", "irene", "human", "")).andExpect(status().isOk());
        send("10.0.0.3", enquiry("Two", "irene", "human", "")).andExpect(status().isOk());
        send("10.0.0.3", enquiry("Three", "irene", "human", "")).andExpect(status().isTooManyRequests());
        send("10.0.0.4", enquiry("Other", "irene", "human", "")).andExpect(status().isOk());

        // An unknown residence is left empty rather than saved as typed
        send("10.0.0.5", enquiry("Odd", "<script>", "human", "")).andExpect(status().isOk());
        assertThat(enquiryRepository.findAll()).filteredOn(e -> e.getName().equals("Odd"))
                .extracting(Enquiry::getResidence).containsOnlyNulls();
    }


    @Test
    void theWebsiteMaySendFromLiveServer() throws Exception {

        mockMvc.perform(options("/api/enquiries")
                        .header("Origin", "http://127.0.0.1:5500")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://127.0.0.1:5500"));
    }


    @Test
    void onlyManagementSeesAndManagesEnquiries() throws Exception {

        send("10.0.0.6", enquiry("Sipho", "irene", "human", "")).andExpect(status().isOk());
        Long id = enquiryRepository.findAll().get(0).getId();

        mockMvc.perform(get("/api/management/enquiries"))
                .andExpect(status().is3xxRedirection());

        mockMvc.perform(get("/api/management/enquiries").with(user("KAROO-(01)").roles("RESIDENT")))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/management/enquiries").with(user("manager").roles("MANAGEMENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Sipho"))
                .andExpect(jsonPath("$[0].residence").value("Irene"));

        mockMvc.perform(put("/api/management/enquiries/" + id + "/answered").param("value", "true")
                        .with(user("manager").roles("MANAGEMENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answeredAt").isNotEmpty());

        mockMvc.perform(delete("/api/management/enquiries/" + id).with(user("manager").roles("MANAGEMENT")))
                .andExpect(status().isNoContent());

        assertThat(enquiryRepository.count()).isZero();
    }


    // ==========================================
    // HELPERS
    // ==========================================

    private ResultActions send(String visitor, String json) throws Exception {

        return mockMvc.perform(post("/api/enquiries")
                .with(r -> { r.setRemoteAddr(visitor); return r; })
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private static String enquiry(String name, String residence, String token, String honeypot) {

        return "{\"name\":\"" + name + "\",\"email\":\"" + name.split(" ")[0].toLowerCase() + "@example.com\","
                + "\"phone\":\"082 123 4567\",\"institution\":\"CPUT\",\"residence\":\"" + residence + "\","
                + "\"message\":\"Is a room still available?\",\"captchaToken\":\"" + token + "\","
                + "\"website\":\"" + honeypot + "\"}";
    }
}
