package co.fikse.garmentlens.api;

/**
 * Partial-update body for PATCH /api/garments/{id}.
 * Any non-null field is applied; null fields are left as-is.
 */
public record OverrideRequest(
        String type,
        String damage,
        String material,
        String complexity
) {
}
