package co.fikse.garmentlens.classifier;

import co.fikse.garmentlens.config.ClassifierProperties;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for ClaudeGarmentClassifier's response-parsing logic.
 * We do NOT test the HTTP call itself — that's covered manually via
 * AI_CLASSIFIER=claude + ANTHROPIC_API_KEY=... in a real-world run.
 */
class ClaudeGarmentClassifierTest {

    private final ClaudeGarmentClassifier classifier = new ClaudeGarmentClassifier(
            new ClassifierProperties("claude", new ClassifierProperties.Anthropic("test-key", "claude-haiku-4-5", 30))
    );

    @Test
    void parsesToolUseResponseCorrectly() throws Exception {
        String body = """
                {
                  "id": "msg_01abc",
                  "type": "message",
                  "role": "assistant",
                  "model": "claude-haiku-4-5",
                  "content": [
                    {
                      "type": "tool_use",
                      "id": "toolu_01",
                      "name": "record_garment_classification",
                      "input": {
                        "type": "jeans",
                        "damage": "tear",
                        "material": "denim",
                        "complexity": "low"
                      }
                    }
                  ],
                  "stop_reason": "tool_use"
                }
                """;

        Optional<ClassificationResult> result = classifier.parseToolUseResponse(body);

        assertThat(result).isPresent();
        ClassificationResult r = result.get();
        assertThat(r.type()).isEqualTo("jeans");
        assertThat(r.damage()).isEqualTo("tear");
        assertThat(r.material()).isEqualTo("denim");
        assertThat(r.complexity()).isEqualTo("low");
    }

    @Test
    void returnsEmptyWhenToolUseBlockIsMissing() throws Exception {
        // Claude refused to call the tool and answered in prose instead.
        String body = """
                {
                  "id": "msg_01abc",
                  "content": [
                    { "type": "text", "text": "I can't classify this image." }
                  ],
                  "stop_reason": "end_turn"
                }
                """;

        Optional<ClassificationResult> result = classifier.parseToolUseResponse(body);

        assertThat(result).isEmpty();
    }

    @Test
    void returnsEmptyWhenToolUseHasWrongName() throws Exception {
        String body = """
                {
                  "content": [
                    {
                      "type": "tool_use",
                      "name": "some_other_tool",
                      "input": { "type": "jeans", "damage": "tear", "material": "denim", "complexity": "low" }
                    }
                  ]
                }
                """;

        assertThat(classifier.parseToolUseResponse(body)).isEmpty();
    }

    @Test
    void returnsEmptyWhenRequiredFieldIsMissing() throws Exception {
        String body = """
                {
                  "content": [
                    {
                      "type": "tool_use",
                      "name": "record_garment_classification",
                      "input": { "type": "jeans", "damage": "tear", "material": "denim" }
                    }
                  ]
                }
                """;

        assertThat(classifier.parseToolUseResponse(body)).isEmpty();
    }

    @Test
    void picksTheFirstClassificationToolUseBlockEvenIfOthersAreInterleaved() throws Exception {
        // Claude sometimes emits a text block before the tool_use; we should still find the tool call.
        String body = """
                {
                  "content": [
                    { "type": "text", "text": "Here is my classification:" },
                    {
                      "type": "tool_use",
                      "name": "record_garment_classification",
                      "input": {
                        "type": "wool-coat",
                        "damage": "missing-button",
                        "material": "wool",
                        "complexity": "medium"
                      }
                    }
                  ]
                }
                """;

        Optional<ClassificationResult> result = classifier.parseToolUseResponse(body);

        assertThat(result).isPresent();
        assertThat(result.get().type()).isEqualTo("wool-coat");
        assertThat(result.get().complexity()).isEqualTo("medium");
    }
}
