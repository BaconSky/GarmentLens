package co.fikse.garmentlens;

import co.fikse.garmentlens.api.GarmentResponse;
import co.fikse.garmentlens.config.MinioProperties;
import co.fikse.garmentlens.domain.ClassificationStatus;
import co.fikse.garmentlens.domain.GarmentRepository;
import co.fikse.garmentlens.domain.WorkflowStatus;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end integration test: real Spring context, real Postgres + MinIO
 * (via Testcontainers), stub classifier (deterministic, no real AI call).
 *
 * Uses MockMvc which exercises the full controller / validation / serialization
 * pipeline without HTTP socket overhead. The real-HTTP end-to-end check lives
 * in scripts/smoke.sh.
 *
 * Covers the full lifecycle: upload → classify → list → override → mark done.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class GarmentIntakeIntegrationTest {

    @Autowired
    private WebApplicationContext webApplicationContext;

    /**
     * Spring Boot 4 with split starters doesn't expose a default ObjectMapper bean —
     * instantiated locally with JavaTimeModule so OffsetDateTime deserializes correctly.
     */
    private final ObjectMapper objectMapper = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    @Autowired
    private GarmentRepository repo;

    @Autowired
    private S3Client s3;

    @Autowired
    private MinioProperties minioProps;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
    }

    @Test
    void uploadCreatesGarmentClassifiesAndStoresImage() throws Exception {
        byte[] imageBytes = fakeJpeg("garment-upload");

        MvcResult result = mvc.perform(
                multipart("/api/garments")
                        .file(new MockMultipartFile("image", "test.jpg", "image/jpeg", imageBytes))
        )
                .andExpect(status().isCreated())
                .andReturn();

        GarmentResponse g = parseAs(result, GarmentResponse.class);

        assertThat(g.id()).isNotNull();
        assertThat(g.workflowStatus()).isEqualTo(WorkflowStatus.OPEN);
        assertThat(g.classificationStatus()).isEqualTo(ClassificationStatus.CLASSIFIED);
        assertThat(g.type()).isNotBlank();
        assertThat(g.damage()).isNotBlank();
        assertThat(g.material()).isNotBlank();
        assertThat(g.complexity()).isIn("low", "medium", "high");
        assertThat(g.imageUrl()).isEqualTo("/api/garments/" + g.id() + "/image");

        // Row persisted in Postgres
        assertThat(repo.findById(g.id())).isPresent();

        // Object actually stored in MinIO
        ListObjectsV2Response listing = s3.listObjectsV2(b -> b.bucket(minioProps.bucket()));
        assertThat(listing.contents()).isNotEmpty();
    }

    @Test
    void listIncludesNewlyCreatedActiveGarment() throws Exception {
        UUID id = upload(fakeJpeg("garment-list")).id();

        MvcResult result = mvc.perform(get("/api/garments"))
                .andExpect(status().isOk())
                .andReturn();

        List<GarmentResponse> list = parseListAs(result);
        assertThat(list).extracting(GarmentResponse::id).contains(id);
    }

    @Test
    void overrideUpdatesPerFieldAndLeavesOthersUnchanged() throws Exception {
        GarmentResponse created = upload(fakeJpeg("garment-override"));

        String body = """
                { "type": "denim-jacket", "complexity": "high" }
                """;

        MvcResult result = mvc.perform(
                patch("/api/garments/" + created.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
        )
                .andExpect(status().isOk())
                .andReturn();

        GarmentResponse patched = parseAs(result, GarmentResponse.class);
        assertThat(patched.type()).isEqualTo("denim-jacket");
        assertThat(patched.complexity()).isEqualTo("high");
        // damage + material weren't in the patch — should remain unchanged.
        assertThat(patched.damage()).isEqualTo(created.damage());
        assertThat(patched.material()).isEqualTo(created.material());
    }

    @Test
    void markDoneTransitionsWorkflowAndRemovesFromActiveList() throws Exception {
        UUID id = upload(fakeJpeg("garment-done")).id();

        MvcResult doneResult = mvc.perform(post("/api/garments/" + id + "/done"))
                .andExpect(status().isOk())
                .andReturn();
        GarmentResponse done = parseAs(doneResult, GarmentResponse.class);
        assertThat(done.workflowStatus()).isEqualTo(WorkflowStatus.DONE);

        MvcResult listResult = mvc.perform(get("/api/garments")).andReturn();
        List<GarmentResponse> list = parseListAs(listResult);
        assertThat(list).extracting(GarmentResponse::id).doesNotContain(id);
    }

    @Test
    void imageEndpointStreamsBytesBackWithNosniffHeader() throws Exception {
        byte[] bytes = fakeJpeg("garment-image");
        GarmentResponse created = upload(bytes);

        mvc.perform(get("/api/garments/" + created.id() + "/image"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_JPEG))
                .andExpect(content().bytes(bytes))
                // SR-H2: nosniff prevents browser MIME-sniffing from reinterpreting
                // labelled-image bytes as HTML/script.
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }

    @Test
    void rejectsUnsupportedMimeTypeWith400() throws Exception {
        mvc.perform(
                multipart("/api/garments")
                        .file(new MockMultipartFile("image", "doc.pdf", "application/pdf", "not-an-image".getBytes()))
        )
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("Unsupported")));
    }

    // --- helpers ---

    private GarmentResponse upload(byte[] imageBytes) throws Exception {
        MvcResult result = mvc.perform(
                multipart("/api/garments")
                        .file(new MockMultipartFile("image", "test.jpg", "image/jpeg", imageBytes))
        )
                .andExpect(status().isCreated())
                .andReturn();
        return parseAs(result, GarmentResponse.class);
    }

    private <T> T parseAs(MvcResult result, Class<T> type) throws Exception {
        return objectMapper.readValue(result.getResponse().getContentAsString(), type);
    }

    private List<GarmentResponse> parseListAs(MvcResult result) throws Exception {
        return objectMapper.readValue(
                result.getResponse().getContentAsString(),
                new TypeReference<List<GarmentResponse>>() {
                }
        );
    }

    private static byte[] fakeJpeg(String seed) {
        // Fake JPEG bytes — sufficient because the validator only checks size + content-type
        // header, and the stub classifier doesn't decode image structure.
        return ("fake-jpeg-" + seed + "-").repeat(50).getBytes();
    }
}
