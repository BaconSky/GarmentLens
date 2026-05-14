package co.fikse.garmentlens.api;

import co.fikse.garmentlens.domain.Garment;
import co.fikse.garmentlens.service.GarmentService;
import co.fikse.garmentlens.storage.ImageBytes;
import co.fikse.garmentlens.storage.MinioStorageService;
import co.fikse.garmentlens.upload.UploadValidator;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/garments")
public class GarmentController {

    private final GarmentService service;
    private final UploadValidator validator;
    private final MinioStorageService storage;

    public GarmentController(GarmentService service,
                             UploadValidator validator,
                             MinioStorageService storage) {
        this.service = service;
        this.validator = validator;
        this.storage = storage;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<GarmentResponse> upload(@RequestParam("image") MultipartFile file) throws IOException {
        validator.validate(file.getSize(), file.getContentType());
        Garment g = service.ingest(file.getBytes(), file.getContentType());
        return ResponseEntity
                .created(URI.create("/api/garments/" + g.getId()))
                .body(GarmentResponse.from(g));
    }

    @GetMapping
    public List<GarmentResponse> list() {
        return service.listActive().stream().map(GarmentResponse::from).toList();
    }

    @GetMapping("/{id}")
    public GarmentResponse get(@PathVariable UUID id) {
        return GarmentResponse.from(service.find(id));
    }

    @PatchMapping("/{id}")
    public GarmentResponse override(@PathVariable UUID id, @RequestBody OverrideRequest req) {
        return GarmentResponse.from(service.override(id, req));
    }

    @PostMapping("/{id}/done")
    public GarmentResponse markDone(@PathVariable UUID id) {
        return GarmentResponse.from(service.markDone(id));
    }

    @GetMapping("/{id}/image")
    public ResponseEntity<byte[]> image(@PathVariable UUID id) {
        Garment g = service.find(id);
        ImageBytes img = storage.fetch(g.getImageObjectKey());
        // nosniff: MIME at storage time is client-asserted (see SR-H1 / REFLECTION Q5).
        // This header prevents browsers from re-interpreting the response body as
        // anything other than its declared content-type — closes the stored-XSS path.
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(img.mimeType()))
                .header("X-Content-Type-Options", "nosniff")
                .body(img.bytes());
    }
}
