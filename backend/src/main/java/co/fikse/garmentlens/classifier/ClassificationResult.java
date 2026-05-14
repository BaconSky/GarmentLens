package co.fikse.garmentlens.classifier;

/**
 * Result of classifying a garment image.
 * Free-text fields accepted today; controlled vocabulary in v2 once the taxonomy is agreed
 * (see DECISIONS.md §4). `complexity` convention: lowercase "low" | "medium" | "high".
 */
public record ClassificationResult(
        String type,
        String damage,
        String material,
        String complexity
) {
}
