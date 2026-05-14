package co.fikse.garmentlens.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GarmentRepository extends JpaRepository<Garment, UUID> {

    List<Garment> findAllByWorkflowStatusOrderByCreatedAtDesc(WorkflowStatus status);
}
