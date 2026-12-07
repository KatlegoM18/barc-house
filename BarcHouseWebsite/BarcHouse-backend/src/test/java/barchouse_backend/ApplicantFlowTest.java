package barchouse_backend;

import barchouse_backend.entity.Applicant;
import barchouse_backend.entity.ApplicantStage;
import barchouse_backend.entity.Application;
import barchouse_backend.entity.ApplicationStatus;
import barchouse_backend.entity.ChecklistItem;
import barchouse_backend.entity.Document;
import barchouse_backend.entity.ManagementUser;
import barchouse_backend.entity.Resident;
import barchouse_backend.repository.ApplicantRepository;
import barchouse_backend.repository.ApplicationRepository;
import barchouse_backend.repository.DocumentRepository;
import barchouse_backend.repository.ManagementUserRepository;
import barchouse_backend.repository.ResidentRepository;
import barchouse_backend.service.CaptchaService;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * The prospective applicant procedure from start to finish, through the
 * real security setup: approval email, choosing a password, the document
 * checklist and uploads, who can download what, final approval, and
 * documents moving to the new resident account.
 *
 * Emails are caught by a stand-in mail sender (nothing is sent), uploads
 * go to a throwaway folder, and it uses the barchouse_test database.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:mysql://localhost:3306/barchouse_test?createDatabaseIfNotExist=true",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "barchouse.limits.applications-per-hour=1000",
        "barchouse.limits.registrations-per-hour=1000",
        "barchouse.limits.reset-requests-per-hour=1000",
        "spring.mail.username=alerts@example.com",
        "spring.mail.password=test-app-password",
        "barchouse.notify-email=donna@barchouse.co.za",
        "barchouse.portal-url=http://portal.test",
        "barchouse.documents.dir=target/test-documents"
})
@AutoConfigureMockMvc
class ApplicantFlowTest {

    private static final String MANAGER = "TEST-MANAGER";
    private static final String MANAGER_PASSWORD = "ManagerPass123";
    private static final String APPLICANT_PASSWORD = "Applicant123";

    private static final byte[] PDF = "%PDF-1.4\n%test\n".getBytes(StandardCharsets.US_ASCII);

    @MockitoBean private CaptchaService captchaService;
    @MockitoBean private JavaMailSender mailSender;

    @Autowired private MockMvc mockMvc;
    @Autowired private ApplicationRepository applicationRepository;
    @Autowired private ApplicantRepository applicantRepository;
    @Autowired private DocumentRepository documentRepository;
    @Autowired private ResidentRepository residentRepository;
    @Autowired private ManagementUserRepository managementUserRepository;
    @Autowired private PasswordEncoder passwordEncoder;


    @BeforeEach
    void setUp() {

        when(captchaService.verify(nullable(String.class), nullable(String.class))).thenReturn(true);
        reset(mailSender);

        documentRepository.findAll().forEach(d -> { d.setReplyTo(null); documentRepository.save(d); });
        documentRepository.deleteAll();
        applicantRepository.deleteAll();
        residentRepository.deleteAll();
        applicationRepository.deleteAll();
        managementUserRepository.deleteAll();

        managementUserRepository.save(new ManagementUser(
                "Test Manager", "manager@example.com",
                MANAGER, passwordEncoder.encode(MANAGER_PASSWORD)));
    }


    @Test
    void wholeProcedureFromApprovalToResident() throws Exception {

        MockHttpSession donna = signIn(MANAGER, MANAGER_PASSWORD);
        Long applicationId = newApplication("Thandi Nkosi", "thandi@example.com", "irene-3");


        // ---- 1. The approval pop-up suggests the room and username
        mockMvc.perform(get("/api/management/applications/" + applicationId + "/approval-draft").session(donna))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.house").value("IRENE"))
                .andExpect(jsonPath("$.roomNumber").value("03"))
                .andExpect(jsonPath("$.username").value("IRENE-(03)-(THANDI)"))
                .andExpect(jsonPath("$.emailReady").value(true));


        // ---- Approve and email
        MvcResult approved = mockMvc.perform(post("/api/management/applications/" + applicationId + "/approve")
                        .session(donna)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"house\":\"IRENE\",\"roomNumber\":\"3\",\"message\":\"Welcome aboard!\",\"sendEmail\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("IRENE-(03)-(THANDI)"))
                .andExpect(jsonPath("$.emailSent").value(true))
                .andReturn();

        String setupLink = JsonPath.read(approved.getResponse().getContentAsString(), "$.setupLink");
        assertThat(setupLink).startsWith("http://portal.test/applicant/setup?code=");

        assertThat(applicationRepository.findById(applicationId).orElseThrow().getStatus())
                .isEqualTo(ApplicationStatus.APPROVED);


        // ---- The email: to the applicant, replies go to Donna, has the username and link
        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, timeout(5000)).send(sent.capture());

        SimpleMailMessage email = sent.getValue();
        assertThat(email.getTo()).containsExactly("thandi@example.com");
        assertThat(email.getReplyTo()).isEqualTo("donna@barchouse.co.za");
        assertThat(email.getText())
                .contains("Hi Thandi,")
                .contains("Welcome aboard!")
                .contains("IRENE-(03)-(THANDI)")
                .contains(setupLink)
                .contains("Prospective applicants");

        System.out.println("\n----- APPROVAL EMAIL -----\nSubject: " + email.getSubject()
                + "\n\n" + email.getText() + "--------------------------\n");


        // ---- No password yet: can't sign in
        mockMvc.perform(formLogin("/login").user("IRENE-(03)-(THANDI)").password("anything"))
                .andExpect(unauthenticated());


        // ---- 2. The setup link: page shows the username; password saved once
        String code = setupLink.substring(setupLink.indexOf("code=") + 5);

        mockMvc.perform(get("/applicant/setup").param("code", code))
                .andExpect(status().isOk())
                .andExpect(view().name("applicant-setup"))
                .andExpect(content().string(containsString("IRENE-(03)-(THANDI)")));

        mockMvc.perform(post("/api/auth/applicant-setup").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\",\"password\":\"short\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/auth/applicant-setup").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\",\"password\":\"" + APPLICANT_PASSWORD + "\"}"))
                .andExpect(status().isOk());

        // The link only works once
        mockMvc.perform(post("/api/auth/applicant-setup").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\",\"password\":\"Another123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("expired")));


        // ---- Signs in and lands on the checklist page
        MockHttpSession thandi = signIn("IRENE-(03)-(THANDI)", APPLICANT_PASSWORD);

        mockMvc.perform(get("/").session(thandi))
                .andExpect(view().name("applicant"));

        mockMvc.perform(get("/api/applicant/me").session(thandi))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checklist.items.length()").value(14))
                .andExpect(jsonPath("$.checklist.done").value(0));

        // Only their checklist: no resident or management pages
        mockMvc.perform(get("/api/management/applicants").session(thandi)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/resident/me").session(thandi)).andExpect(status().isForbidden());
        mockMvc.perform(get("/maintenance").session(thandi)).andExpect(status().isForbidden());


        // ---- Donna shares Addendum A with every applicant
        MvcResult form = mockMvc.perform(multipart("/api/management/documents")
                        .file(new MockMultipartFile("file", "Addendum A.pdf", "application/pdf", PDF))
                        .param("audience", "ALL_APPLICANTS")
                        .param("item", "ADDENDUM_A")
                        .session(donna))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.signatureRequired").value(true))
                .andReturn();

        Long formId = ((Number) JsonPath.read(form.getResponse().getContentAsString(), "$.id")).longValue();

        mockMvc.perform(get("/api/documents/" + formId + "/download").session(thandi))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().bytes(PDF));


        // ---- 3. Uploads: real PDF accepted; disguised and wrong files refused
        mockMvc.perform(multipart("/api/applicant/documents")
                        .file(new MockMultipartFile("file", "id.pdf", "application/pdf",
                                "MZ this is a program".getBytes(StandardCharsets.US_ASCII)))
                        .param("item", "TENANT_ID").session(thandi))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("PDF or a photo")));

        mockMvc.perform(multipart("/api/applicant/documents")
                        .file(new MockMultipartFile("file", "id.html", "text/html", PDF))
                        .param("item", "TENANT_ID").session(thandi))
                .andExpect(status().isBadRequest());

        MvcResult upload = mockMvc.perform(multipart("/api/applicant/documents")
                        .file(new MockMultipartFile("file", "../../my ID.pdf", "application/pdf", PDF))
                        .param("item", "TENANT_ID").session(thandi))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checklist.waiting").value(1))
                .andReturn();

        Long idCopy = ((Number) JsonPath.read(upload.getResponse().getContentAsString(),
                "$.checklist.items[3].uploads[0].id")).longValue();

        Document saved = documentRepository.findById(idCopy).orElseThrow();
        assertThat(saved.getFileName()).isEqualTo("my ID.pdf");
        assertThat(saved.getStoredName()).doesNotContain("..").endsWith(".pdf");

        // Signed Addendum A, linked to Donna's form
        mockMvc.perform(multipart("/api/applicant/documents")
                        .file(new MockMultipartFile("file", "addendum-signed.jpg", "image/jpeg",
                                new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0, 0, 0 }))
                        .param("item", "ADDENDUM_A")
                        .param("replyToId", formId.toString())
                        .session(thandi))
                .andExpect(status().isOk());

        // Only bank statements "if you pay rent yourself" can be marked not needed by them
        mockMvc.perform(put("/api/applicant/checklist/TENANT_ID/not-needed").param("value", "true").session(thandi))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/applicant/checklist/TENANT_BANK_STATEMENTS/not-needed").param("value", "true")
                        .session(thandi))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checklist.items[7].status").value("NOT_NEEDED"));


        // ---- Someone else can't download Thandi's ID copy
        Long otherApplication = newApplication("Sipho Dlamini", "sipho@example.com", "karoo-4");
        MvcResult other = mockMvc.perform(post("/api/management/applications/" + otherApplication + "/approve")
                        .session(donna).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"house\":\"KAROO\",\"roomNumber\":\"4\",\"sendEmail\":false}"))
                .andExpect(jsonPath("$.emailSent").value(false))
                .andReturn();

        String otherCode = ((String) JsonPath.read(other.getResponse().getContentAsString(), "$.setupLink"))
                .replaceAll(".*code=", "");

        mockMvc.perform(post("/api/auth/applicant-setup").contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"" + otherCode + "\",\"password\":\"Sipho12345\"}"));

        MockHttpSession sipho = signIn("KAROO-(04)-(SIPHO)", "Sipho12345");

        mockMvc.perform(get("/api/documents/" + idCopy + "/download").session(sipho))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/applicant/documents/" + idCopy).session(sipho))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/documents/" + idCopy + "/download"))
                .andExpect(status().is3xxRedirection());

        mockMvc.perform(get("/api/documents/" + idCopy + "/download").session(donna))
                .andExpect(status().isOk());


        // ---- Donna checks: sending back needs a note; accepting marks it done
        mockMvc.perform(put("/api/management/documents/" + idCopy + "/review").session(donna)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"review\":\"REJECTED\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/management/documents/" + idCopy + "/review").session(donna)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"review\":\"REJECTED\",\"note\":\"Please send a certified copy.\"}"))
                .andExpect(jsonPath("$.review").value("REJECTED"));

        mockMvc.perform(get("/api/applicant/me").session(thandi))
                .andExpect(jsonPath("$.checklist.items[3].status").value("REDO"))
                .andExpect(jsonPath("$.checklist.items[3].uploads[0].reviewNote").value("Please send a certified copy."));

        mockMvc.perform(put("/api/management/documents/" + idCopy + "/review").session(donna)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"review\":\"ACCEPTED\"}"))
                .andExpect(jsonPath("$.review").value("ACCEPTED"));

        // Accepted documents can't be removed by the applicant
        mockMvc.perform(delete("/api/applicant/documents/" + idCopy).session(thandi))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/management/applicants").session(donna))
                .andExpect(jsonPath("$[?(@.username=='IRENE-(03)-(THANDI)')].done").value(org.hamcrest.Matchers.hasItem(2)))
                .andExpect(jsonPath("$[?(@.username=='IRENE-(03)-(THANDI)')].waiting").value(org.hamcrest.Matchers.hasItem(1)));


        // ---- 4. Final approval (and its email)
        Long thandiId = applicantRepository.findByUsername("IRENE-(03)-(THANDI)").orElseThrow().getId();
        reset(mailSender);

        mockMvc.perform(post("/api/management/applicants/" + thandiId + "/final-approval").session(donna)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"sendEmail\":true}"))
                .andExpect(jsonPath("$.stage").value("FINAL_APPROVED"))
                .andExpect(jsonPath("$.emailSent").value(true));

        verify(mailSender, timeout(5000)).send(sent.capture());
        assertThat(sent.getValue().getSubject()).contains("Final approval");

        // The sign-up form fills in their details
        mockMvc.perform(get("/api/auth/applicant-prefill").session(thandi))
                .andExpect(jsonPath("$.house").value("IRENE"))
                .andExpect(jsonPath("$.roomNumber").value("03"))
                .andExpect(jsonPath("$.email").value("thandi@example.com"));

        mockMvc.perform(get("/api/auth/applicant-prefill").session(sipho))
                .andExpect(jsonPath("$.house").doesNotExist());


        // ---- 5. Creates the resident profile: documents move, applicant sign-in closes
        mockMvc.perform(post("/api/auth/register").session(thandi).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Thandi Nkosi\",\"email\":\"thandi@example.com\",\"house\":\"Irene\","
                                + "\"roomNumber\":\"3\",\"password\":\"Resident123\",\"captchaToken\":\"human\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("IRENE-(03)"));

        Resident resident = residentRepository.findByUsername("IRENE-(03)").orElseThrow();
        assertThat(resident.isPending()).isTrue();

        Applicant movedIn = applicantRepository.findById(thandiId).orElseThrow();
        assertThat(movedIn.getStage()).isEqualTo(ApplicantStage.MOVED_IN);
        assertThat(movedIn.getResidentId()).isEqualTo(resident.getId());

        assertThat(documentRepository.findByResidentIdOrderByUploadedAtDesc(resident.getId()))
                .extracting(Document::getItem)
                .contains(ChecklistItem.TENANT_ID, ChecklistItem.ADDENDUM_A);

        mockMvc.perform(formLogin("/login").user("IRENE-(03)-(THANDI)").password(APPLICANT_PASSWORD))
                .andExpect(unauthenticated());

        // Donna switches the resident account on, as usual
        mockMvc.perform(put("/api/management/residents/" + resident.getId() + "/activate").session(donna))
                .andExpect(status().isOk());

        MockHttpSession thandiResident = signIn("IRENE-(03)", "Resident123");

        mockMvc.perform(get("/api/resident/documents").session(thandiResident))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.uploads.length()").value(2));

        mockMvc.perform(get("/api/documents/" + idCopy + "/download").session(thandiResident))
                .andExpect(status().isOk());
    }


    @Test
    void residentDocumentsSection() throws Exception {

        MockHttpSession donna = signIn(MANAGER, MANAGER_PASSWORD);

        Long aId = newResident("Liam Jacobs", "KAROO", "12");
        newResident("Kat Molefe", "KAROO", "01");

        MockHttpSession liam = signIn("KAROO-(12)", "Resident123");
        MockHttpSession kat = signIn("KAROO-(01)", "Resident123");

        // A personal lease for Liam, and house rules for everyone
        MvcResult lease = mockMvc.perform(multipart("/api/management/documents")
                        .file(new MockMultipartFile("file", "Lease 2027.pdf", "application/pdf", PDF))
                        .param("audience", "PERSON").param("residentId", aId.toString())
                        .param("title", "Lease 2027").param("signatureRequired", "true")
                        .session(donna))
                .andExpect(status().isOk())
                .andReturn();

        Long leaseId = ((Number) JsonPath.read(lease.getResponse().getContentAsString(), "$.id")).longValue();

        // Word files are fine from Barc House
        mockMvc.perform(multipart("/api/management/documents")
                        .file(new MockMultipartFile("file", "House rules.docx",
                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                new byte[] { 'P', 'K', 3, 4, 0, 0, 0, 0 }))
                        .param("audience", "ALL_RESIDENTS").param("title", "House rules")
                        .session(donna))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/resident/documents").session(liam))
                .andExpect(jsonPath("$.fromBarcHouse.length()").value(2));

        mockMvc.perform(get("/api/resident/documents").session(kat))
                .andExpect(jsonPath("$.fromBarcHouse.length()").value(1))
                .andExpect(jsonPath("$.fromBarcHouse[0].title").value("House rules"));

        // Kat can't get Liam's lease
        mockMvc.perform(get("/api/documents/" + leaseId + "/download").session(kat))
                .andExpect(status().isNotFound());

        // Liam uploads the signed lease; it shows under the form
        mockMvc.perform(multipart("/api/resident/documents")
                        .file(new MockMultipartFile("file", "signed lease.pdf", "application/pdf", PDF))
                        .param("replyToId", leaseId.toString())
                        .session(liam))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.uploads[0].title").value("Signed: Lease 2027"))
                .andExpect(jsonPath("$.fromBarcHouse[?(@.id==" + leaseId + ")].signedCopies.length()")
                        .value(org.hamcrest.Matchers.hasItem(1)));

        // Kat can't send a "signed copy" of Liam's lease
        mockMvc.perform(multipart("/api/resident/documents")
                        .file(new MockMultipartFile("file", "x.pdf", "application/pdf", PDF))
                        .param("replyToId", leaseId.toString())
                        .session(kat))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/management/documents/waiting").session(donna))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].ownerName").value("Liam Jacobs"));

        // Deleting the resident removes their documents too
        mockMvc.perform(delete("/api/management/residents/" + aId).session(donna))
                .andExpect(status().is2xxSuccessful());

        assertThat(documentRepository.findByResidentIdOrderByUploadedAtDesc(aId)).isEmpty();
    }


    @Test
    void loginPageHasTheThreeTabs() throws Exception {

        mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Prospective applicants")))
                .andExpect(content().string(containsString("Management")))
                .andExpect(content().string(containsString("Residents")));

        mockMvc.perform(get("/applicant/setup").param("code", "not-a-real-code"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("This link has expired")));
    }


    // ==========================================
    // HELPERS
    // ==========================================

    private MockHttpSession signIn(String username, String password) throws Exception {

        MvcResult result = mockMvc.perform(formLogin("/login").user(username).password(password))
                .andExpect(authenticated())
                .andReturn();

        return (MockHttpSession) result.getRequest().getSession();
    }

    private Long newApplication(String name, String email, String room) {

        Application application = new Application();
        application.setName(name);
        application.setEmail(email);
        application.setPhone("0821234567");
        application.setResidence(room.startsWith("irene") ? "Irene" : "Karoo");
        application.setRoom(room);
        application.setStatus(ApplicationStatus.NEW);
        return applicationRepository.save(application).getId();
    }

    private Long newResident(String name, String house, String room) {

        Resident resident = new Resident(name, name.split(" ")[0].toLowerCase() + "@example.com",
                room, house, house + "-(" + room + ")", passwordEncoder.encode("Resident123"));
        resident.setActive(true);
        return residentRepository.save(resident).getId();
    }
}
