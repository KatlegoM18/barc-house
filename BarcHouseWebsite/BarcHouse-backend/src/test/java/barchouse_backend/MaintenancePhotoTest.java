package barchouse_backend;

import barchouse_backend.entity.MaintenanceRequest;
import barchouse_backend.entity.Resident;
import barchouse_backend.repository.MaintenanceRequestRepository;
import barchouse_backend.repository.ResidentRepository;
import barchouse_backend.service.CaptchaService;
import barchouse_backend.service.DocumentService;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A photo of the problem on a maintenance request: saved privately,
 * seen only by the resident who sent it and management.
 * Uses the throwaway barchouse_test database and a throwaway folder.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:mysql://localhost:3306/barchouse_test?createDatabaseIfNotExist=true",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "barchouse.documents.dir=target/test-documents"
})
@AutoConfigureMockMvc
class MaintenancePhotoTest {

    private static final byte[] PNG = {
            (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0 };

    @MockitoBean private CaptchaService captchaService;

    @Autowired private MockMvc mockMvc;
    @Autowired private ResidentRepository residentRepository;
    @Autowired private MaintenanceRequestRepository maintenanceRequestRepository;
    @Autowired private DocumentService documentService;
    @Autowired private PasswordEncoder passwordEncoder;


    @BeforeEach
    void setUp() {

        maintenanceRequestRepository.deleteAll();
        residentRepository.deleteAll();

        for (String room : new String[] { "03", "04" }) {
            Resident resident = new Resident("Resident " + room, "r" + room + "@example.com",
                    room, "IRENE", "IRENE-(" + room + ")", passwordEncoder.encode("Resident123"));
            resident.setActive(true);
            residentRepository.save(resident);
        }
    }


    @Test
    void photoIsSavedAndOnlyTheSenderAndManagementSeeIt() throws Exception {

        MvcResult sent = mockMvc.perform(multipart("/api/maintenance")
                        .file(new MockMultipartFile("photo", "leak.png", "image/png", PNG))
                        .param("description", "The kitchen tap is leaking")
                        .with(user("IRENE-(03)").roles("RESIDENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.photoUrl", containsString("/photo")))
                .andExpect(jsonPath("$.photoStoredName").doesNotExist())
                .andReturn();

        String photoUrl = JsonPath.read(sent.getResponse().getContentAsString(), "$.photoUrl");

        // The sender
        mockMvc.perform(get(photoUrl).with(user("IRENE-(03)").roles("RESIDENT")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/png"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().bytes(PNG));

        // Management sees it too, and in the list
        mockMvc.perform(get(photoUrl).with(user("manager").roles("MANAGEMENT")))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/management/maintenance").with(user("manager").roles("MANAGEMENT")))
                .andExpect(jsonPath("$[0].photoUrl").value(photoUrl));

        // Another resident doesn't
        mockMvc.perform(get(photoUrl).with(user("IRENE-(04)").roles("RESIDENT")))
                .andExpect(status().isNotFound());

        // Deleting the request deletes the photo file
        MaintenanceRequest saved = maintenanceRequestRepository.findAll().get(0);
        Path file = documentService.storedFile(saved.getPhotoStoredName());
        assertThat(Files.exists(file)).isTrue();

        mockMvc.perform(delete("/api/maintenance/" + saved.getId()).with(user("IRENE-(03)").roles("RESIDENT")))
                .andExpect(status().isNoContent());

        assertThat(Files.exists(file)).isFalse();
    }


    @Test
    void withoutAPhotoAndBadFiles() throws Exception {

        // No photo: still fine (and the old text-only way still works)
        mockMvc.perform(multipart("/api/maintenance")
                        .param("description", "Wi-Fi is down")
                        .with(user("IRENE-(03)").roles("RESIDENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.photoUrl").doesNotExist());

        mockMvc.perform(post("/api/maintenance")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"description\":\"Light is broken\"}")
                        .with(user("IRENE-(03)").roles("RESIDENT")))
                .andExpect(status().isOk());

        // A "photo" that is really something else
        mockMvc.perform(multipart("/api/maintenance")
                        .file(new MockMultipartFile("photo", "photo.jpg", "image/jpeg",
                                "<html>not a photo</html>".getBytes()))
                        .param("description", "Door handle")
                        .with(user("IRENE-(03)").roles("RESIDENT")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Please add a photo (JPG, PNG or WebP)."));

        // A description is needed
        mockMvc.perform(multipart("/api/maintenance")
                        .file(new MockMultipartFile("photo", "leak.png", "image/png", PNG))
                        .param("description", "  ")
                        .with(user("IRENE-(03)").roles("RESIDENT")))
                .andExpect(status().isBadRequest());

        assertThat(maintenanceRequestRepository.count()).isEqualTo(2);
    }
}
