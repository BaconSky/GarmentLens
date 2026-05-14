package co.fikse.garmentlens.classifier;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Deterministic stub classifier. Default in dev/test (no API key required).
 * Produces a plausible-looking, repeatable classification based on a hash of the
 * image bytes — same image, same result, every time.
 */
@Component
@ConditionalOnProperty(name = "app.classifier.mode", havingValue = "stub", matchIfMissing = true)
public class StubGarmentClassifier implements GarmentClassifier {

    private static final List<String> TYPES = List.of(
            "jeans", "jacket", "shirt", "trousers", "dress", "skirt", "coat", "sweater"
    );
    private static final List<String> DAMAGES = List.of(
            "tear", "missing-button", "broken-zipper", "stain", "loose-seam", "frayed-hem"
    );
    private static final List<String> MATERIALS = List.of(
            "denim", "cotton", "wool", "polyester", "linen", "leather"
    );
    private static final List<String> COMPLEXITIES = List.of("low", "medium", "high");

    @Override
    public Optional<ClassificationResult> classify(byte[] imageBytes, String mimeType) {
        int seed = Arrays.hashCode(imageBytes);
        return Optional.of(new ClassificationResult(
                pick(TYPES, seed, 1),
                pick(DAMAGES, seed, 2),
                pick(MATERIALS, seed, 3),
                pick(COMPLEXITIES, seed, 4)
        ));
    }

    private static <T> T pick(List<T> options, int seed, int salt) {
        int index = Math.floorMod(seed * 31 + salt, options.size());
        return options.get(index);
    }
}
