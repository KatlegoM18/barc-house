package barchouse_backend;

import barchouse_backend.service.CaptchaService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.when;

import barchouse_backend.entity.ManagementUser;
import barchouse_backend.entity.Resident;
import barchouse_backend.repository.ManagementUserRepository;
import barchouse_backend.repository.ResidentRepository;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Runs the whole "Forgot password" flow through the real security setup:
 * request a reset, management resets it, the resident signs in with the
 * temporary password, is held on /change-password, and chooses a new one.
 *
 * Uses its own throwaway database (barchouse_test), never the real one.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:mysql://localhost:3306/barchouse_test?createDatabaseIfNotExist=true",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        // Spam limits are tested in SpamProtectionTest
        "barchouse.limits.applications-per-hour=1000",
        "barchouse.limits.registrations-per-hour=1000",
        "barchouse.limits.reset-requests-per-hour=1000"
})
@AutoConfigureMockMvc
class PasswordResetFlowTest {

    // Stand-in for Cloudflare: every "I'm human" check passes here
    @MockitoBean
    private CaptchaService captchaService;

    private static final String MANAGER = "TEST-MANAGER";
    private static final String MANAGER_PASSWORD = "ManagerPass123";
    private static final String RESIDENT = "TEST-(01)";
    private static final String OLD_PASSWORD = "OldPass123";
    private static final String NEW_PASSWORD = "BrandNew456";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ResidentRepository residentRepository;

    @Autowired
    private ManagementUserRepository managementUserRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private Long residentId;


    @BeforeEach
    void setUp() {

        when(captchaService.verify(nullable(String.class), nullable(String.class)))
                .thenReturn(true);


        residentRepository.deleteAll();
        managementUserRepository.deleteAll();

        managementUserRepository.save(new ManagementUser(
                "Test Manager", "manager@example.com",
                MANAGER, passwordEncoder.encode(MANAGER_PASSWORD)));

        Resident resident = new Resident(
                "Test Resident", "resident@example.com",
                "01", "TEST", RESIDENT, passwordEncoder.encode(OLD_PASSWORD));
        resident.setActive(true);

        residentId = residentRepository.save(resident).getId();
    }


    @Test
    void forgotPasswordResetAndForcedChange() throws Exception {

        // ---- Public pages load without signing in
        mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("/forgot-password")));

        mockMvc.perform(get("/forgot-password"))
                .andExpect(status().isOk());


        // ---- Resident asks for a reset (lower-case username still matches)
        String reply = "If that username exists";

        mockMvc.perform(post("/api/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"test-(01)\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.startsWith(reply)));

        assertThat(residentRepository.findById(residentId).orElseThrow()
                .getResetRequestedAt()).isNotNull();

        // Unknown usernames get the exact same reply
        mockMvc.perform(post("/api/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"NOBODY-(99)\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.startsWith(reply)));


        // ---- A resident can't reset passwords
        MockHttpSession residentOldSession = signIn(RESIDENT, OLD_PASSWORD);

        mockMvc.perform(put("/api/management/residents/" + residentId + "/reset-password")
                        .session(residentOldSession))
                .andExpect(status().isForbidden());


        // ---- Management sees the request, and passwords aren't sent out
        MockHttpSession managerSession = signIn(MANAGER, MANAGER_PASSWORD);

        mockMvc.perform(get("/api/management/residents").session(managerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].resetRequestedAt").isNotEmpty())
                .andExpect(jsonPath("$[0].password").doesNotExist());


        // ---- Management resets the password
        MvcResult resetResult = mockMvc.perform(
                        put("/api/management/residents/" + residentId + "/reset-password")
                                .session(managerSession))
                .andExpect(status().isOk())
                .andReturn();

        String temporaryPassword = JsonPath.read(
                resetResult.getResponse().getContentAsString(), "$.temporaryPassword");

        assertThat(temporaryPassword).hasSize(10);

        Resident afterReset = residentRepository.findById(residentId).orElseThrow();
        assertThat(afterReset.isMustChangePassword()).isTrue();
        assertThat(afterReset.getResetRequestedAt()).isNull();


        // ---- The old password no longer works
        mockMvc.perform(formLogin("/login").user(RESIDENT).password(OLD_PASSWORD))
                .andExpect(unauthenticated());


        // ---- Signing in with the temporary password keeps them on /change-password
        MockHttpSession tempSession = signIn(RESIDENT, temporaryPassword);

        mockMvc.perform(get("/").session(tempSession))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/change-password"));

        mockMvc.perform(get("/maintenance").session(tempSession))
                .andExpect(redirectedUrl("/change-password"));

        mockMvc.perform(get("/api/resident/me").session(tempSession))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/change-password").session(tempSession))
                .andExpect(status().isOk())
                .andExpect(view().name("change-password"));

        mockMvc.perform(get("/api/account/status").session(tempSession))
                .andExpect(jsonPath("$.mustChangePassword").value(true));


        // ---- Wrong temporary password, too-short and unchanged passwords are refused
        changePassword(tempSession, "wrong-password", NEW_PASSWORD)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Your current password is incorrect."));

        changePassword(tempSession, temporaryPassword, "short")
                .andExpect(status().isBadRequest());

        changePassword(tempSession, temporaryPassword, temporaryPassword)
                .andExpect(status().isBadRequest());


        // ---- Choosing a new password unlocks the portal
        changePassword(tempSession, temporaryPassword, NEW_PASSWORD)
                .andExpect(status().isOk());

        assertThat(residentRepository.findById(residentId).orElseThrow()
                .isMustChangePassword()).isFalse();

        mockMvc.perform(get("/").session(tempSession))
                .andExpect(status().isOk())
                .andExpect(view().name("resident"));

        mockMvc.perform(get("/api/resident/me").session(tempSession))
                .andExpect(status().isOk());


        // ---- New password works, temporary one doesn't
        mockMvc.perform(formLogin("/login").user(RESIDENT).password(NEW_PASSWORD))
                .andExpect(authenticated());

        mockMvc.perform(formLogin("/login").user(RESIDENT).password(temporaryPassword))
                .andExpect(unauthenticated());
    }


    @Test
    void managementCanChangeTheirOwnPassword() throws Exception {

        MockHttpSession managerSession = signIn(MANAGER, MANAGER_PASSWORD);

        changePassword(managerSession, MANAGER_PASSWORD, NEW_PASSWORD)
                .andExpect(status().isOk());

        mockMvc.perform(formLogin("/login").user(MANAGER).password(NEW_PASSWORD))
                .andExpect(authenticated());
    }


    @Test
    void newProfilesArePendingUntilApproved() throws Exception {

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"New Resident\",\"email\":\"new@example.com\","
                                + "\"house\":\"Karoo\",\"roomNumber\":\"7\",\"password\":\"Welcome123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("KAROO-(07)"));

        Resident registered = residentRepository.findByUsername("KAROO-(07)").orElseThrow();
        assertThat(registered.isPending()).isTrue();
        assertThat(registered.isActive()).isFalse();

        // Can't sign in before approval
        mockMvc.perform(formLogin("/login").user("KAROO-(07)").password("Welcome123"))
                .andExpect(unauthenticated());

        // Management approves
        MockHttpSession managerSession = signIn(MANAGER, MANAGER_PASSWORD);

        mockMvc.perform(put("/api/management/residents/" + registered.getId() + "/activate")
                        .session(managerSession))
                .andExpect(status().isOk());

        Resident approved = residentRepository.findById(registered.getId()).orElseThrow();
        assertThat(approved.isPending()).isFalse();
        assertThat(approved.isActive()).isTrue();

        mockMvc.perform(formLogin("/login").user("KAROO-(07)").password("Welcome123"))
                .andExpect(authenticated());
    }


    // ==========================================
    // HELPERS
    // ==========================================

    private MockHttpSession signIn(String username, String password) throws Exception {

        MvcResult result = mockMvc.perform(
                        formLogin("/login").user(username).password(password))
                .andExpect(authenticated())
                .andReturn();

        return (MockHttpSession) result.getRequest().getSession(false);
    }


    private org.springframework.test.web.servlet.ResultActions changePassword(
            MockHttpSession session, String current, String next) throws Exception {

        return mockMvc.perform(post("/api/account/change-password")
                .session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"" + current
                        + "\",\"newPassword\":\"" + next + "\"}"));
    }
}
