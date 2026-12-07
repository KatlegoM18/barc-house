package barchouse_backend;

import barchouse_backend.entity.Resident;
import barchouse_backend.repository.MaintenanceRequestRepository;
import barchouse_backend.repository.ResidentRepository;
import barchouse_backend.service.CaptchaService;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * CSRF protection: requests that change something must carry the
 * security code from the XSRF-TOKEN cookie, like the portal pages do.
 * This MockMvc adds no code by itself (unlike the other tests), so it
 * behaves like another website trying its luck.
 *
 * Uses the throwaway barchouse_test database.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:mysql://localhost:3306/barchouse_test?createDatabaseIfNotExist=true",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "barchouse.limits.applications-per-hour=1000",
        "barchouse.limits.enquiries-per-hour=1000"
})
class CsrfTest {

    private static final String RESIDENT = "IRENE-(05)";
    private static final String PASSWORD = "Resident123";

    @MockitoBean private CaptchaService captchaService;

    @Autowired private WebApplicationContext context;
    @Autowired private ResidentRepository residentRepository;
    @Autowired private MaintenanceRequestRepository maintenanceRequestRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private MockMvc mockMvc;


    @BeforeEach
    void setUp() {

        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();

        when(captchaService.verify(nullable(String.class), nullable(String.class))).thenReturn(true);

        maintenanceRequestRepository.deleteAll();
        residentRepository.deleteAll();

        Resident resident = new Resident("Csrf Resident", "csrf@example.com", "05", "IRENE",
                RESIDENT, passwordEncoder.encode(PASSWORD));
        resident.setActive(true);
        residentRepository.save(resident);
    }


    @Test
    void signInFormNeedsTheHiddenCode() throws Exception {

        // The page gets the code: a cookie for scripts, a hidden field for the form
        MvcResult page = mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(cookie().exists("XSRF-TOKEN"))
                .andExpect(content().string(containsString("name=\"_csrf\"")))
                .andExpect(content().string(containsString("/js/csrf.js")))
                .andReturn();

        Cookie tokenCookie = page.getResponse().getCookie("XSRF-TOKEN");
        String hiddenField = find(page.getResponse().getContentAsString(), "name=\"_csrf\" value=\"([^\"]+)\"");

        // Without the code: refused, even with the right password
        mockMvc.perform(post("/login").param("username", RESIDENT).param("password", PASSWORD))
                .andExpect(status().isForbidden());

        // With the form's hidden field and the cookie: signed in
        mockMvc.perform(post("/login")
                        .cookie(tokenCookie)
                        .param("username", RESIDENT)
                        .param("password", PASSWORD)
                        .param("_csrf", hiddenField))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"));
    }


    @Test
    void scriptsMustSendTheCookieCode() throws Exception {

        // Sign in properly (the way the form does)
        MvcResult page = mockMvc.perform(get("/login")).andReturn();
        Cookie loginCookie = page.getResponse().getCookie("XSRF-TOKEN");

        MvcResult signedIn = mockMvc.perform(post("/login")
                        .cookie(loginCookie)
                        .param("username", RESIDENT)
                        .param("password", PASSWORD)
                        .param("_csrf", find(page.getResponse().getContentAsString(),
                                "name=\"_csrf\" value=\"([^\"]+)\"")))
                .andReturn();

        MockHttpSession session = (MockHttpSession) signedIn.getRequest().getSession();

        // A fresh code for the signed-in pages
        Cookie token = mockMvc.perform(get("/").session(session))
                .andExpect(status().isOk())
                .andReturn().getResponse().getCookie("XSRF-TOKEN");

        assertThat(token).isNotNull();

        String json = "{\"description\":\"The window won't close\"}";

        // Another website: signed-in browser, but no code -> refused
        mockMvc.perform(post("/api/maintenance").session(session)
                        .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isForbidden());

        // A made-up code -> refused
        mockMvc.perform(post("/api/maintenance").session(session).cookie(token)
                        .header("X-XSRF-TOKEN", "made-up")
                        .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isForbidden());

        assertThat(maintenanceRequestRepository.count()).isZero();

        // The portal page (js/csrf.js sends the cookie's code) -> works
        mockMvc.perform(post("/api/maintenance").session(session).cookie(token)
                        .header("X-XSRF-TOKEN", token.getValue())
                        .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isOk());

        assertThat(maintenanceRequestRepository.count()).isEqualTo(1);

        // Reading needs no code
        mockMvc.perform(get("/api/maintenance/my").session(session))
                .andExpect(status().isOk());

        // Signing out needs it too, so another site can't sign you out
        mockMvc.perform(post("/logout").session(session))
                .andExpect(status().isForbidden());
    }


    @Test
    void publicWebsiteFormsStillWork() throws Exception {

        // Sent from the website (another address), which can't read the cookie
        mockMvc.perform(post("/api/applications")
                        .header("Origin", "http://127.0.0.1:5500")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Website Visitor\",\"dateOfBirth\":\"2004-05-01\",\"email\":\"v@example.com\",\"captchaToken\":\"ok\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/enquiries")
                        .header("Origin", "http://127.0.0.1:5500")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Website Visitor\",\"email\":\"v@example.com\","
                                + "\"message\":\"Any rooms?\",\"captchaToken\":\"ok\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(options("/api/enquiries")
                        .header("Origin", "http://127.0.0.1:5500")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isOk());
    }


    private static String find(String text, String regex) {
        Matcher matcher = Pattern.compile(regex).matcher(text);
        assertThat(matcher.find()).as("found " + regex).isTrue();
        return matcher.group(1);
    }
}
