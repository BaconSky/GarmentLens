package co.fikse.garmentlens.classifier;

import co.fikse.garmentlens.config.ClassifierProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Real classifier that calls Anthropic's multimodal Messages API.
 * Active only when {@code app.classifier.mode=claude}; the {@link StubGarmentClassifier}
 * stays the default (so dev / test / no-API-key environments are unaffected).
 *
 * Uses Anthropic's tool-use feature to force structured output that matches
 * {@link ClassificationResult} — this is more reliable than asking for JSON in prose.
 *
 * Any failure (missing key, HTTP error, timeout, malformed response) returns
 * {@code Optional.empty()} so the {@link GarmentClassifier} contract holds and
 * AI2 (graceful failure) keeps working — garment is still persisted and can be
 * manually overridden by the intake employee.
 */
@Component
@ConditionalOnProperty(name = "app.classifier.mode", havingValue = "claude")
@EnableConfigurationProperties(ClassifierProperties.class)
public class ClaudeGarmentClassifier implements GarmentClassifier {

    private static final Logger log = LoggerFactory.getLogger(ClaudeGarmentClassifier.class);

    private static final String API_URL = "https://api.anthropic.com/v1/messages";
    private static final String ANTHROPIC_VERSION = "2023-06-01";
    private static final String TOOL_NAME = "record_garment_classification";

    private final ClassifierProperties.Anthropic config;
    private final HttpClient http;
    private final ObjectMapper mapper;

    public ClaudeGarmentClassifier(ClassifierProperties props) {
        this.config = props.anthropic();
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        this.mapper = new ObjectMapper();
    }

    @Override
    public Optional<ClassificationResult> classify(byte[] imageBytes, String mimeType) {
        if (config.apiKey() == null || config.apiKey().isBlank()) {
            log.warn("ANTHROPIC_API_KEY not configured; cannot run Claude classifier");
            return Optional.empty();
        }

        try {
            String requestBody = buildRequestBody(imageBytes, mimeType);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(API_URL))
                    .header("x-api-key", config.apiKey())
                    .header("anthropic-version", ANTHROPIC_VERSION)
                    .header("content-type", "application/json")
                    .timeout(Duration.ofSeconds(config.timeoutSeconds()))
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                    .build();

            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != 200) {
                log.warn("Anthropic API returned {}: {}",
                        response.statusCode(), truncateForLog(response.body()));
                return Optional.empty();
            }

            return parseToolUseResponse(response.body());
        } catch (Exception e) {
            log.warn("Claude classification failed: {}", e.toString());
            return Optional.empty();
        }
    }

    private String buildRequestBody(byte[] imageBytes, String mimeType) throws Exception {
        String base64Image = Base64.getEncoder().encodeToString(imageBytes);

        Map<String, Object> toolSchema = Map.of(
                "type", "object",
                "properties", Map.of(
                        "type", Map.of(
                                "type", "string",
                                "description", "Garment type, lowercase, e.g. 'jeans', 'jacket', 'shirt', 'trousers', 'dress', 'sweater', 'coat'."
                        ),
                        "damage", Map.of(
                                "type", "string",
                                "description", "Visible damage that needs repair, lowercase kebab-case, e.g. 'tear', 'missing-button', 'broken-zipper', 'stain', 'loose-seam', 'frayed-hem'. Use 'none' if no clear damage is visible."
                        ),
                        "material", Map.of(
                                "type", "string",
                                "description", "Primary visible material, lowercase, e.g. 'denim', 'cotton', 'wool', 'polyester', 'linen', 'leather'."
                        ),
                        "complexity", Map.of(
                                "type", "string",
                                "enum", List.of("low", "medium", "high"),
                                "description", "Estimated repair complexity: low = quick fix (button, simple stitch), medium = some skill required, high = significant work or specialist materials."
                        )
                ),
                "required", List.of("type", "damage", "material", "complexity")
        );

        Map<String, Object> tool = Map.of(
                "name", TOOL_NAME,
                "description", "Record the AI's classification of an incoming garment for repair-shop intake.",
                "input_schema", toolSchema
        );

        Map<String, Object> imagePart = Map.of(
                "type", "image",
                "source", Map.of(
                        "type", "base64",
                        "media_type", mimeType,
                        "data", base64Image
                )
        );

        Map<String, Object> textPart = Map.of(
                "type", "text",
                "text", "This image was taken by an intake employee at a clothing-repair shop. "
                        + "Classify the garment using the " + TOOL_NAME + " tool. "
                        + "If the image is unclear or doesn't show a garment, still produce your best guess — "
                        + "the employee will manually correct any errors."
        );

        Map<String, Object> body = Map.of(
                "model", config.model(),
                "max_tokens", 1024,
                "tools", List.of(tool),
                "tool_choice", Map.of("type", "tool", "name", TOOL_NAME),
                "messages", List.of(Map.of(
                        "role", "user",
                        "content", List.of(imagePart, textPart)
                ))
        );

        return mapper.writeValueAsString(body);
    }

    /**
     * Extracts the classification fields from Claude's tool-use response.
     * Package-private so it can be unit-tested without HTTP.
     */
    Optional<ClassificationResult> parseToolUseResponse(String body) throws Exception {
        JsonNode root = mapper.readTree(body);
        JsonNode contentArray = root.path("content");

        for (JsonNode block : contentArray) {
            if (!"tool_use".equals(block.path("type").asText())) {
                continue;
            }
            if (!TOOL_NAME.equals(block.path("name").asText())) {
                continue;
            }

            JsonNode input = block.path("input");
            String type = textOrNull(input, "type");
            String damage = textOrNull(input, "damage");
            String material = textOrNull(input, "material");
            String complexity = textOrNull(input, "complexity");

            if (type == null || damage == null || material == null || complexity == null) {
                log.warn("Tool-use block missing required fields: {}", input);
                return Optional.empty();
            }

            return Optional.of(new ClassificationResult(type, damage, material, complexity));
        }

        log.warn("Anthropic response contained no '{}' tool_use block: {}", TOOL_NAME, body);
        return Optional.empty();
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isMissingNode() || value.isNull() ? null : value.asText(null);
    }

    /**
     * Cap upstream response bodies before logging — protects against accidental
     * leakage of large or sensitive content into the log aggregator. See SR-M4.
     */
    private static String truncateForLog(String body) {
        if (body == null) {
            return "";
        }
        return body.length() <= 500 ? body : body.substring(0, 500) + "…(truncated)";
    }
}
