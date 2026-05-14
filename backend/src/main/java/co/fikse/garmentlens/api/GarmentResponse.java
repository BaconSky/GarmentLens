package co.fikse.garmentlens.api;

import co.fikse.garmentlens.domain.ClassificationStatus;
import co.fikse.garmentlens.domain.Garment;
import co.fikse.garmentlens.domain.WorkflowStatus;

import java.time.OffsetDateTime;
import java.util.UUID;

public record GarmentResponse(
        UUID id,
        String imageUrl,
        String type,
        String damage,
        String material,
        String complexity,
        ClassificationStatus classificationStatus,
        WorkflowStatus workflowStatus,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {

    public static GarmentResponse from(Garment g) {
        return new GarmentResponse(
                g.getId(),
                "/api/garments/" + g.getId() + "/image",
                g.getType(),
                g.getDamage(),
                g.getMaterial(),
                g.getComplexity(),
                g.getClassificationStatus(),
                g.getWorkflowStatus(),
                g.getCreatedAt(),
                g.getUpdatedAt()
        );
    }
}
