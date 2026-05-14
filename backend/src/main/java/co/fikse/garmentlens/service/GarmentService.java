package co.fikse.garmentlens.service;

import co.fikse.garmentlens.api.OverrideRequest;
import co.fikse.garmentlens.classifier.GarmentClassifier;
import co.fikse.garmentlens.domain.Garment;
import co.fikse.garmentlens.domain.GarmentNotFoundException;
import co.fikse.garmentlens.domain.GarmentRepository;
import co.fikse.garmentlens.domain.WorkflowStatus;
import co.fikse.garmentlens.storage.MinioStorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@Transactional
public class GarmentService {

    private static final Logger log = LoggerFactory.getLogger(GarmentService.class);

    private final GarmentRepository repo;
    private final MinioStorageService storage;
    private final GarmentClassifier classifier;

    public GarmentService(GarmentRepository repo,
                          MinioStorageService storage,
                          GarmentClassifier classifier) {
        this.repo = repo;
        this.storage = storage;
        this.classifier = classifier;
    }

    public Garment ingest(byte[] imageBytes, String mimeType) {
        String key = storage.store(imageBytes, mimeType);
        Garment g = repo.save(new Garment(key));

        classifier.classify(imageBytes, mimeType).ifPresentOrElse(
                r -> g.applyClassification(r.type(), r.damage(), r.material(), r.complexity()),
                () -> {
                    log.warn("Classifier returned empty result for garment {}", g.getId());
                    g.markClassificationFailed();
                }
        );
        return g;
    }

    @Transactional(readOnly = true)
    public List<Garment> listActive() {
        return repo.findAllByWorkflowStatusOrderByCreatedAtDesc(WorkflowStatus.OPEN);
    }

    @Transactional(readOnly = true)
    public Garment find(UUID id) {
        return repo.findById(id).orElseThrow(() -> new GarmentNotFoundException(id));
    }

    public Garment override(UUID id, OverrideRequest req) {
        Garment g = find(id);
        if (req.type() != null) {
            g.setType(req.type());
        }
        if (req.damage() != null) {
            g.setDamage(req.damage());
        }
        if (req.material() != null) {
            g.setMaterial(req.material());
        }
        if (req.complexity() != null) {
            g.setComplexity(req.complexity());
        }
        return g;
    }

    public Garment markDone(UUID id) {
        Garment g = find(id);
        g.markDone();
        return g;
    }
}
