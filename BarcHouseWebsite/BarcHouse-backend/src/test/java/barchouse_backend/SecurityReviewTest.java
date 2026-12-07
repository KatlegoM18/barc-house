package barchouse_backend;

import barchouse_backend.entity.ManagementUser;
import barchouse_backend.entity.Resident;
import barchouse_backend.repository.ManagementUserRepository;
import barchouse_backend.repository.ResidentRepository;
import barchouse_backend.service.CaptchaService;
import barchouse_backend.service.PasswordService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The remaining items from the 20 October security review: length limits,
 * sign-up not revealing which rooms are taken, the browser safety headers,
 * and the emergency reset for a forgotten management password.
 *
 * Uses the throwaway barchouse_test database.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:mysql://localhost:3306/barchouse_test?createDatabaseIfNotExist=true",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "barchouse.limits.registrations-per-hour=1000"
})
@AutoConfigureMockMvc
class SecurityReviewTest {

    @MockitoBean private CaptchaService captchaService;

    @Autowired private MockMvc mockMvc;
    @Autowired private ResidentRepository residentRepository;
    @Autowired private ManagementUserRepository managementUserRepository;
    @Autowired private PasswordService passwordService;
    @Autowired private PasswordEncoder passwordEncoder;

    private Long residentId;


    @BeforeEach
    void setUp() {

        when(captchaService.verify(nullable(String.class), nullable(String.class))).thenReturn(true);

        residentRepository.deleteAll();
        managementUserRepository.deleteAll();

        Resident resident = new Resident("Thandi Nkosi", "thandi@example.com", "03", "IRENE",
                "IRENE-(03)", passwordEncoder.encode("Resident123"));
        resident.setActive(true);
        residentId = residentRepository.save(resident).getId();

        managementUserRepository.save(new ManagementUser("Donna", "donna@example.com",
                "DONNA", passwordEncoder.encode("OldManager123")));
    }


    @Test
    void lengthLimits() throws Exception {

        // Sign-up
        register("{\"name\":\"" + "A".repeat(101) + "\",\"email\":\"a@example.com\",\"house\":\"Karoo\","
                + "\"roomNumber\":\"5\",\"password\":\"Welcome123\",\"captchaToken\":\"ok\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("name is too long")));

        register("{\"name\":\"Sipho\",\"email\":\"not-an-email\",\"house\":\"Karoo\","
                + "\"roomNumber\":\"5\",\"password\":\"Welcome123\",\"captchaToken\":\"ok\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Please check the email address."));

        register("{\"name\":\"Sipho\",\"email\":\"s@example.com\",\"house\":\"Karoo\","
                + "\"roomNumber\":\"5\",\"password\":\"" + "p".repeat(65) + "\",\"captchaToken\":\"ok\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Your password can be at most 64 characters."));

        // Management: add and edit a resident
        mockMvc.perform(post("/api/management/residents").with(user("manager").roles("MANAGEMENT"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"X\",\"email\":\"" + "e".repeat(250) + "@example.com\",\"house\":\"IRENE\","
                                + "\"roomNumber\":\"07\",\"username\":\"IRENE-(07)\",\"password\":\"Welcome123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Please check the email address."));

        mockMvc.perform(put("/api/management/residents/" + residentId).with(user("manager").roles("MANAGEMENT"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + "N".repeat(150) + "\",\"email\":\"thandi@example.com\","
                                + "\"house\":\"IRENE\",\"roomNumber\":\"03\"}"))
                .andExpect(status().isBadRequest());

        assertThat(residentRepository.findById(residentId).orElseThrow().getName()).isEqualTo("Thandi Nkosi");

        // A normal edit still works
        mockMvc.perform(put("/api/management/residents/" + residentId).with(user("manager").roles("MANAGEMENT"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Thandi M. Nkosi\",\"email\":\"thandi@example.com\","
                                + "\"house\":\"IRENE\",\"roomNumber\":\"03\"}"))
                .andExpect(status().isOk());
    }


    @Test
    void signUpDoesNotSayWhichRoomsAreTaken() throws Exception {

        register("{\"name\":\"Someone\",\"email\":\"someone@example.com\",\"house\":\"Irene\","
                + "\"roomNumber\":\"3\",\"password\":\"Welcome123\",\"captchaToken\":\"ok\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", not(containsString("room"))))
                .andExpect(jsonPath("$.message", containsString("couldn't create a profile")));
    }


    @Test
    void browserSafetyHeaders() throws Exception {

        mockMvc.perform(get("/login"))
                .andExpect(header().string("Content-Security-Policy", containsString("default-src 'self'")))
                .andExpect(header().string("Content-Security-Policy", containsString("frame-ancestors 'none'")))
                .andExpect(header().string("Content-Security-Policy", containsString("https://challenges.cloudflare.com")))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }


    @Test
    void emergencyManagementReset() throws Exception {

        String temporary = passwordService.resetManagementPassword("DONNA");

        // The old password stops working
        mockMvc.perform(formLogin("/login").user("DONNA").password("OldManager123"))
                .andExpect(redirectedUrl("/login?error"));

        // The temporary one works, but only to choose a new password
        MvcResult result = mockMvc.perform(formLogin("/login").user("DONNA").password(temporary))
                .andExpect(authenticated())
                .andReturn();

        MockHttpSession session = (MockHttpSession) result.getRequest().getSession();

        mockMvc.perform(get("/").session(session))
                .andExpect(redirectedUrl("/change-password"));

        mockMvc.perform(get("/api/management/residents").session(session))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/account/change-password").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + temporary + "\",\"newPassword\":\"BrandNew456\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/management/residents").session(session))
                .andExpect(status().isOk());

        assertThat(managementUserRepository.findByUsername("DONNA").orElseThrow().isMustChangePassword()).isFalse();
    }


    private org.springframework.test.web.servlet.ResultActions register(String json) throws Exception {
        return mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }
}
