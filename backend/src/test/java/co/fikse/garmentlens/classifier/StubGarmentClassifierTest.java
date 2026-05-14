package co.fikse.garmentlens.classifier;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class StubGarmentClassifierTest {

    private static final List<String> VALID_COMPLEXITIES = List.of("low", "medium", "high");

    private final StubGarmentClassifier classifier = new StubGarmentClassifier();

    @Test
    void returnsResultForAnyInput() {
        Optional<ClassificationResult> result = classifier.classify(
                new byte[]{1, 2, 3, 4}, "image/jpeg"
        );

        assertThat(result).isPresent();
    }

    @Test
    void resultHasAllFieldsPopulated() {
        ClassificationResult r = classifier.classify(new byte[]{1, 2, 3, 4}, "image/jpeg").orElseThrow();

        assertThat(r.type()).isNotBlank();
        assertThat(r.damage()).isNotBlank();
        assertThat(r.material()).isNotBlank();
        assertThat(r.complexity()).isIn(VALID_COMPLEXITIES);
    }

    @Test
    void isDeterministicForSameInput() {
        byte[] image = {10, 20, 30, 40, 50};

        ClassificationResult r1 = classifier.classify(image, "image/jpeg").orElseThrow();
        ClassificationResult r2 = classifier.classify(image, "image/jpeg").orElseThrow();

        assertThat(r1).isEqualTo(r2);
    }

    @Test
    void producesDifferentResultsForDifferentInputs() {
        // Not strictly required, but a deterministic hash should usually vary.
        ClassificationResult r1 = classifier.classify(new byte[]{1}, "image/jpeg").orElseThrow();
        ClassificationResult r2 = classifier.classify(new byte[]{2, 3, 4, 5, 6, 7, 8, 9}, "image/jpeg").orElseThrow();

        // At least one field should differ. If this ever fails by coincidence,
        // increase the input divergence.
        assertThat(r1).isNotEqualTo(r2);
    }
}
