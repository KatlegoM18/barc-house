package barchouse_backend;

import barchouse_backend.service.CaptchaService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.when;

import barchouse_backend.entity.Application;
import barchouse_backend.entity.ManagementUser;
import barchouse_backend.entity.Resident;
import barchouse_backend.repository.ApplicationRepository;
import barchouse_backend.repository.ManagementUserRepository;
import barchouse_backend.repository.ResidentRepository;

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

import java.time.LocalDateTime;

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

/**
 * Regression tests for the security fixes:
 *  1. the public application form can't overwrite existing applications
 *  2. 5 wrong passwords lock an account for 15 minutes
 *  3. passwords must be at least 8 characters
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
class SecurityFixesTest {

    // Stand-in for Cloudflare: every "I'm human" check passes here
    @MockitoBean
    private CaptchaService captchaService;

    private static final String MANAGER = "FIX-MANAGER";
    private static final String MANAGER_PASSWORD = "ManagerPass123";
    private static final String RESIDENT = "FIX-(01)";
    private static final String RESIDENT_PASSWORD = "ResidentPass123";

    @Autowired private MockMvc mockMvc;
    @Autowired private ResidentRepository residentRepository;
    @Autowired private ManagementUserRepository managementUserRepository;
    @Autowired private ApplicationRepository applicationRepository;
    @Autowired private PasswordEncoder passwordEncoder;


    @BeforeEach
    void setUp() {

        when(captchaService.verify(nullable(String.class), nullable(String.class)))
                .thenReturn(true);


        applicationRepository.deleteAll();
        residentRepository.deleteAll();
        managementUserRepository.deleteAll();

        managementUserRepository.save(new ManagementUser(
                "Manager", "m@example.com", MANAGER, passwordEncoder.encode(MANAGER_PASSWORD)));

        Resident resident = new Resident("Resident", "r@example.com", "01", "FIX",
                RESIDENT, passwordEncoder.encode(RESIDENT_PASSWORD));
        resident.setActive(true);
        residentRepository.save(resident);
    }


    // ==========================================
    // 1. APPLICATION OVERWRITE
    // ==========================================

    @Test
    void publicApplicationFormCannotOverwriteAnExistingApplication() throws Exception {

        Application real = new Application();
        real.setName("Real Applicant");
        real.setEmail("real@example.com");
        Long realId = applicationRepository.save(real).getId();

        mockMvc.perform(post("/api/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":" + realId + ",\"name\":\"OVERWRITTEN\",\"dateOfBirth\":\"2004-05-01\",\"status\":\"APPROVED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NEW"));

        assertThat(applicationRepository.findById(realId).orElseThrow().getName())
                .isEqualTo("Real Applicant");

        assertThat(applicationRepository.count()).isEqualTo(2);
    }


    // ==========================================
    // 2. SIGN-IN LIMIT
    // ==========================================

    @Test
    void fiveWrongPasswordsLockTheAccount() throws Exception {

        for (int i = 1; i <= 4; i++) {
            mockMvc.perform(formLogin("/login").user(RESIDENT).password("wrong" + i))
                    .andExpect(unauthenticated())
                    .andExpect(redirectedUrl("/login?error"));
        }

        // 5th wrong password locks it
        mockMvc.perform(formLogin("/login").user(RESIDENT).password("wrong5"))
                .andExpect(unauthenticated())
                .andExpect(redirectedUrl("/login?locked"));

        Resident locked = residentRepository.findByUsername(RESIDENT).orElseThrow();
        assertThat(locked.getLockedUntil())
                .isAfter(LocalDateTime.now().plusMinutes(14))
                .isBefore(LocalDateTime.now().plusMinutes(16));

        // While locked, even the right password is refused
        mockMvc.perform(formLogin("/login").user(RESIDENT).password(RESIDENT_PASSWORD))
                .andExpect(unauthenticated())
                .andExpect(redirectedUrl("/login?locked"));

        // The login page explains it
        mockMvc.perform(get("/login").param("locked", ""))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Too many attempts")));

        // After the 15 minutes pass, the right password works again
        locked.setLockedUntil(LocalDateTime.now().minusSeconds(1));
        residentRepository.save(locked);

        mockMvc.perform(formLogin("/login").user(RESIDENT).password(RESIDENT_PASSWORD))
                .andExpect(authenticated());

        Resident after = residentRepository.findByUsername(RESIDENT).orElseThrow();
        assertThat(after.getFailedLoginAttempts()).isZero();
    }


    @Test
    void aSuccessfulSignInResetsTheCount() throws Exception {

        for (int i = 0; i < 4; i++) {
            mockMvc.perform(formLogin("/login").user(RESIDENT).password("wrong" + i));
        }

        mockMvc.perform(formLogin("/login").user(RESIDENT).password(RESIDENT_PASSWORD))
                .andExpect(authenticated());

        // 4 more wrong ones don't lock it, because the count started again
        for (int i = 0; i < 4; i++) {
            mockMvc.perform(formLogin("/login").user(RESIDENT).password("again" + i))
                    .andExpect(redirectedUrl("/login?error"));
        }

        assertThat(residentRepository.findByUsername(RESIDENT).orElseThrow().getLockedUntil()).isNull();
    }


    @Test
    void managementAccountsAreLockedToo() throws Exception {

        for (int i = 0; i < 5; i++) {
            mockMvc.perform(formLogin("/login").user(MANAGER).password("wrong" + i));
        }

        mockMvc.perform(formLogin("/login").user(MANAGER).password(MANAGER_PASSWORD))
                .andExpect(unauthenticated())
                .andExpect(redirectedUrl("/login?locked"));
    }


    @Test
    void managementResetUnlocksALockedResident() throws Exception {

        for (int i = 0; i < 5; i++) {
            mockMvc.perform(formLogin("/login").user(RESIDENT).password("wrong" + i));
        }

        MockHttpSession manager = signIn(MANAGER, MANAGER_PASSWORD);
        Long id = residentRepository.findByUsername(RESIDENT).orElseThrow().getId();

        // The dashboard can see the lock
        mockMvc.perform(get("/api/management/residents").session(manager))
                .andExpect(jsonPath("$[0].lockedUntil").isNotEmpty());

        MvcResult reset = mockMvc.perform(put("/api/management/residents/" + id + "/reset-password")
                        .session(manager))
                .andExpect(status().isOk())
                .andReturn();

        String temporary = com.jayway.jsonpath.JsonPath.read(
                reset.getResponse().getContentAsString(), "$.temporaryPassword");

        mockMvc.perform(formLogin("/login").user(RESIDENT).password(temporary))
                .andExpect(authenticated());
    }


    @Test
    void unknownUsernamesGetTheNormalErrorAndLockNothing() throws Exception {

        for (int i = 0; i < 6; i++) {
            mockMvc.perform(formLogin("/login").user("NOBODY-(99)").password("x" + i))
                    .andExpect(redirectedUrl("/login?error"));
        }
    }


    // ==========================================
    // 3. MINIMUM PASSWORD LENGTH
    // ==========================================

    @Test
    void signUpRejectsShortPasswords() throws Exception {

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"N\",\"email\":\"n@example.com\",\"house\":\"Karoo\","
                                + "\"roomNumber\":\"9\",\"password\":\"short7!\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Your password must be at least 8 characters."));

        assertThat(residentRepository.findByUsername("KAROO-(09)")).isEmpty();

        // 8 characters is fine
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"N\",\"email\":\"n@example.com\",\"house\":\"Karoo\","
                                + "\"roomNumber\":\"9\",\"password\":\"eight888\"}"))
                .andExpect(status().isOk());
    }


    @Test
    void managementAddResidentRejectsShortPasswords() throws Exception {

        MockHttpSession manager = signIn(MANAGER, MANAGER_PASSWORD);

        mockMvc.perform(post("/api/management/residents").session(manager)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"A\",\"email\":\"a@example.com\",\"house\":\"IRENE\","
                                + "\"roomNumber\":\"05\",\"username\":\"IRENE-(05)\",\"password\":\"abc\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Your password must be at least 8 characters."));

        assertThat(residentRepository.findByUsername("IRENE-(05)")).isEmpty();
    }


    // ==========================================
    // HELPERS
    // ==========================================

    private MockHttpSession signIn(String username, String password) throws Exception {

        MvcResult result = mockMvc.perform(formLogin("/login").user(username).password(password))
                .andExpect(authenticated())
                .andReturn();

        return (MockHttpSession) result.getRequest().getSession(false);
    }
}
