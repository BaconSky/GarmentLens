package co.fikse.garmentlens.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "garments")
public class Garment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "image_object_key", nullable = false)
    private String imageObjectKey;

    private String type;
    private String damage;
    private String material;
    private String complexity;

    @Enumerated(EnumType.STRING)
    @Column(name = "classification_status", nullable = false)
    private ClassificationStatus classificationStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "workflow_status", nullable = false)
    private WorkflowStatus workflowStatus;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected Garment() {
        // JPA
    }

    public Garment(String imageObjectKey) {
        this.imageObjectKey = imageObjectKey;
        this.classificationStatus = ClassificationStatus.PENDING;
        this.workflowStatus = WorkflowStatus.OPEN;
    }

    @PrePersist
    void onCreate() {
        OffsetDateTime now = OffsetDateTime.now();
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = OffsetDateTime.now();
    }

    public void applyClassification(String type, String damage, String material, String complexity) {
        this.type = type;
        this.damage = damage;
        this.material = material;
        this.complexity = complexity;
        this.classificationStatus = ClassificationStatus.CLASSIFIED;
    }

    public void markClassificationFailed() {
        this.classificationStatus = ClassificationStatus.FAILED;
    }

    public void markDone() {
        this.workflowStatus = WorkflowStatus.DONE;
    }

    public UUID getId() {
        return id;
    }

    public String getImageObjectKey() {
        return imageObjectKey;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getDamage() {
        return damage;
    }

    public void setDamage(String damage) {
        this.damage = damage;
    }

    public String getMaterial() {
        return material;
    }

    public void setMaterial(String material) {
        this.material = material;
    }

    public String getComplexity() {
        return complexity;
    }

    public void setComplexity(String complexity) {
        this.complexity = complexity;
    }

    public ClassificationStatus getClassificationStatus() {
        return classificationStatus;
    }

    public WorkflowStatus getWorkflowStatus() {
        return workflowStatus;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }
}
