package co.fikse.garmentlens.storage;

import co.fikse.garmentlens.config.MinioProperties;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.util.UUID;

@Service
public class MinioStorageService {

    private static final Logger log = LoggerFactory.getLogger(MinioStorageService.class);

    private final S3Client s3;
    private final MinioProperties props;

    public MinioStorageService(S3Client s3, MinioProperties props) {
        this.s3 = s3;
        this.props = props;
    }

    /**
     * Idempotent bucket bootstrap. Works for docker-compose (bucket may already exist
     * via minio-init service) and for Testcontainers (fresh container, no bucket).
     */
    @PostConstruct
    public void ensureBucket() {
        try {
            s3.headBucket(HeadBucketRequest.builder().bucket(props.bucket()).build());
            log.debug("Bucket {} already exists", props.bucket());
        } catch (NoSuchBucketException e) {
            s3.createBucket(CreateBucketRequest.builder().bucket(props.bucket()).build());
            log.info("Created bucket {}", props.bucket());
        }
    }

    public String store(byte[] bytes, String mimeType) {
        String key = "garments/" + UUID.randomUUID() + extension(mimeType);
        s3.putObject(
                PutObjectRequest.builder()
                        .bucket(props.bucket())
                        .key(key)
                        .contentType(mimeType)
                        .build(),
                RequestBody.fromBytes(bytes)
        );
        return key;
    }

    public ImageBytes fetch(String key) {
        ResponseBytes<GetObjectResponse> response = s3.getObjectAsBytes(
                GetObjectRequest.builder()
                        .bucket(props.bucket())
                        .key(key)
                        .build()
        );
        return new ImageBytes(response.asByteArray(), response.response().contentType());
    }

    private static String extension(String mimeType) {
        return switch (mimeType.toLowerCase()) {
            case "image/jpeg" -> ".jpg";
            case "image/png" -> ".png";
            case "image/webp" -> ".webp";
            default -> "";
        };
    }
}
