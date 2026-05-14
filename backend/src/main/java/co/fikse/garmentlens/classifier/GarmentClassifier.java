package co.fikse.garmentlens.classifier;

import java.util.Optional;

/**
 * Classifies a garment from its image bytes.
 * Implementations must not throw — return Optional.empty() if classification fails.
 * The service layer translates empty results into a FAILED classification status
 * so the garment can still be created and manually overridden (see PLAN.md D1).
 */
public interface GarmentClassifier {

    Optional<ClassificationResult> classify(byte[] imageBytes, String mimeType);
}
