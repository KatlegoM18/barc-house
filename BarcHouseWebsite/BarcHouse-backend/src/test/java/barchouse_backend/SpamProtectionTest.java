package barchouse_backend;

import barchouse_backend.repository.ApplicationRepository;
import barchouse_backend.repository.ResidentRepository;
import barchouse_backend.service.CaptchaService;
import barchouse_backend.service.VisitorLimitService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Spam protection on the three public forms (application, create profile,
 * forgot password): "I'm human" check, honeypot and per-visitor limits.
 *
 * Cloudflare is replaced by a stand-in: the token "human" passes and
 * anything else fails. Uses the throwaway barchouse_test database.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:mysql://localhost:3306/barchouse_test?createDatabaseIfNotExist=true",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "barchouse.limits.applications-per-hour=3",
        "barchouse.limits.registrations-per-hour=5",
        "barchouse.limits.reset-requests-per-hour=5"
})
@AutoConfigureMockMvc
class SpamProtectionTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ApplicationRepository applicationRepository;
    @Autowired private ResidentRepository residentRepository;
    @Autowired private VisitorLimitService visitorLimitService;

    @MockitoBean private CaptchaService captchaService;


    @BeforeEach
    void setUp() {

        applicationRepository.deleteAll();
        residentRepository.deleteAll();
        visitorLimitService.clear();

        when(captchaService.verify(nullable(String.class), nullable(String.class))).thenReturn(false);
        when(captchaService.verify(eq("human"), nullable(String.class))).thenReturn(true);
    }


    // ==========================================
    // APPLICATION FORM
    // ==========================================

    @Test
    void applicationWithoutTheHumanCheckIsRefused() throws Exception {

        apply("10.0.0.1", "{\"name\":\"No Token\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Please complete the \"I'm human\" check and try again."));

        apply("10.0.0.1", "{\"name\":\"Bad Token\",\"captchaToken\":\"bot\"}")
                .andExpect(status().isBadRequest());

        assertThat(applicationRepository.count()).isZero();
    }


    @Test
    void applicationWithTheHumanCheckIsSaved() throws Exception {

        apply("10.0.0.1", "{\"name\":\"Real Person\",\"residence\":\"Irene\",\"captchaToken\":\"human\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Real Person"))
                .andExpect(jsonPath("$.status").value("NEW"));

        assertThat(applicationRepository.count()).isEqualTo(1);
    }


    @Test
    void sentApplicationShowsOnTheManagementDashboard() throws Exception {

        apply("10.0.0.1", "{\"name\":\"Portal Check\",\"phone\":\"0821234567\",\"email\":\"check@example.com\","
                + "\"residence\":\"Karoo\",\"room\":\"karoo-2\",\"captchaToken\":\"human\"}")
                .andExpect(status().isOk());

        // The list the management dashboard loads
        mockMvc.perform(get("/api/applications").with(user("manager").roles("MANAGEMENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Portal Check"))
                .andExpect(jsonPath("$[0].email").value("check@example.com"))
                .andExpect(jsonPath("$[0].residence").value("Karoo"))
                .andExpect(jsonPath("$[0].status").value("NEW"));

        // Residents and visitors can't see applications
        mockMvc.perform(get("/api/applications").with(user("KAROO-(01)").roles("RESIDENT")))
                .andExpect(status().isForbidden());
    }


    @Test
    void dateOfBirthIsSavedAndShownAsAnAge() throws Exception {

        String born = LocalDate.now().minusYears(35).minusDays(1).toString();

        // Any real date is accepted: age never decides the application
        apply("10.0.0.5", "{\"name\":\"Older Applicant\",\"dateOfBirth\":\"" + born + "\",\"captchaToken\":\"human\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NEW"));

        mockMvc.perform(get("/api/applications").with(user("manager").roles("MANAGEMENT")))
                .andExpect(jsonPath("$[0].dateOfBirth").value(born))
                .andExpect(jsonPath("$[0].age").value(35));

        // Missing, impossible or future dates are refused with a clear message
        for (String bad : new String[] {
                "{\"name\":\"No Date\",\"captchaToken\":\"human\",\"dateOfBirth\":\"\"}",
                "{\"name\":\"Typo\",\"captchaToken\":\"human\",\"dateOfBirth\":\"2004-13-45\"}",
                "{\"name\":\"Future\",\"captchaToken\":\"human\",\"dateOfBirth\":\"" + LocalDate.now().plusDays(1) + "\"}",
                "{\"name\":\"Too Old\",\"captchaToken\":\"human\",\"dateOfBirth\":\"1899-01-01\"}" }) {

            apply("10.0.0.6", bad)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Please check your date of birth."));
        }

        assertThat(applicationRepository.count()).isEqualTo(1);
    }


    @Test
    void honeypotLooksLikeSuccessButSavesNothing() throws Exception {

        apply("10.0.0.1", "{\"name\":\"Bot\",\"captchaToken\":\"human\",\"website\":\"http://spam.example\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Application received."));

        assertThat(applicationRepository.count()).isZero();

        // Cloudflare isn't even asked
        verify(captchaService, never()).verify(nullable(String.class), nullable(String.class));
    }


    @Test
    void threeApplicationsPerVisitorPerHour() throws Exception {

        for (int i = 1; i <= 3; i++) {
            apply("10.0.0.1", "{\"name\":\"Person " + i + "\",\"captchaToken\":\"human\"}")
                    .andExpect(status().isOk());
        }

        apply("10.0.0.1", "{\"name\":\"Fourth\",\"captchaToken\":\"human\"}")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("083 443 2592")));

        // A different visitor isn't affected
        apply("10.0.0.2", "{\"name\":\"Someone Else\",\"captchaToken\":\"human\"}")
                .andExpect(status().isOk());

        assertThat(applicationRepository.count()).isEqualTo(4);
    }


    @Test
    void failedHumanChecksDontUseUpTheLimit() throws Exception {

        for (int i = 0; i < 5; i++) {
            apply("10.0.0.1", "{\"name\":\"Typo " + i + "\",\"captchaToken\":\"oops\"}")
                    .andExpect(status().isBadRequest());
        }

        apply("10.0.0.1", "{\"name\":\"Finally\",\"captchaToken\":\"human\"}")
                .andExpect(status().isOk());
    }


    @Test
    void oversizedApplicationsGetAClearMessage() throws Exception {

        String longMessage = "x".repeat(2001);

        apply("10.0.0.1", "{\"name\":\"Long\",\"message\":\"" + longMessage + "\",\"captchaToken\":\"human\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Your message is too long (2,000 characters at most)."));

        assertThat(applicationRepository.count()).isZero();
    }


    // ==========================================
    // CREATE PROFILE
    // ==========================================

    @Test
    void signUpNeedsTheHumanCheck() throws Exception {

        register("10.0.0.1", 1, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Please complete the \"I'm human\" check and try again."));

        register("10.0.0.1", 1, "human")
                .andExpect(status().isOk());
    }


    @Test
    void signUpHoneypotAndLimit() throws Exception {

        mockMvc.perform(post("/api/auth/register")
                        .with(r -> { r.setRemoteAddr("10.0.0.1"); return r; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registration(20, "human") .replace("}", ",\"website\":\"x\"}")))
                .andExpect(status().isBadRequest());

        for (int room = 1; room <= 5; room++) {
            register("10.0.0.1", room, "human").andExpect(status().isOk());
        }

        register("10.0.0.1", 6, "human").andExpect(status().isTooManyRequests());

        assertThat(residentRepository.count()).isEqualTo(5);
    }


    @Test
    void signUpPageShowsTheHumanCheck() throws Exception {

        mockMvc.perform(get("/register"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("cf-turnstile")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("data-sitekey=\"")));
    }


    // ==========================================
    // FORGOT PASSWORD
    // ==========================================

    @Test
    void forgotPasswordNeedsTheHumanCheckAndIsLimited() throws Exception {

        forgot("10.0.0.1", null).andExpect(status().isBadRequest());

        for (int i = 0; i < 5; i++) {
            forgot("10.0.0.1", "human").andExpect(status().isOk());
        }

        forgot("10.0.0.1", "human").andExpect(status().isTooManyRequests());

        mockMvc.perform(get("/forgot-password"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("cf-turnstile")));
    }


    // ==========================================
    // HELPERS
    // ==========================================

    // The form always sends a date of birth; add one unless the test sets its own
    private static String withDateOfBirth(String json) {
        return json.contains("\"dateOfBirth\"") ? json : "{\"dateOfBirth\":\"2004-05-01\"," + json.substring(1);
    }

    private ResultActions apply(String visitor, String json) throws Exception {

        return mockMvc.perform(post("/api/applications")
                .with(r -> { r.setRemoteAddr(visitor); return r; })
                .contentType(MediaType.APPLICATION_JSON)
                .content(withDateOfBirth(json)));
    }


    private ResultActions register(String visitor, int room, String token) throws Exception {

        return mockMvc.perform(post("/api/auth/register")
                .with(r -> { r.setRemoteAddr(visitor); return r; })
                .contentType(MediaType.APPLICATION_JSON)
                .content(registration(room, token)));
    }


    private static String registration(int room, String token) {

        return "{\"name\":\"Resident " + room + "\",\"email\":\"r" + room + "@example.com\","
                + "\"house\":\"Karoo\",\"roomNumber\":\"" + room + "\",\"password\":\"Welcome123\""
                + (token == null ? "" : ",\"captchaToken\":\"" + token + "\"") + "}";
    }


    private ResultActions forgot(String visitor, String token) throws Exception {

        return mockMvc.perform(post("/api/auth/forgot-password")
                .with(r -> { r.setRemoteAddr(visitor); return r; })
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"KAROO-(01)\""
                        + (token == null ? "" : ",\"captchaToken\":\"" + token + "\"") + "}"));
    }
}
