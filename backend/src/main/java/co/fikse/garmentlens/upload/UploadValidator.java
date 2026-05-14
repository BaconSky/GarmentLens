package co.fikse.garmentlens.upload;

import co.fikse.garmentlens.config.UploadProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Validates uploaded files at the boundary.
 * Throws {@link InvalidUploadException} (→ HTTP 400) on any rule violation.
 * Public-facing endpoint hygiene per PLAN.md S1.
 */
@Component
@EnableConfigurationProperties(UploadProperties.class)
public class UploadValidator {

    private final UploadProperties props;

    public UploadValidator(UploadProperties props) {
        this.props = props;
    }

    public void validate(long sizeBytes, String mimeType) {
        if (sizeBytes <= 0) {
            throw new InvalidUploadException("File is empty");
        }
        if (sizeBytes > props.maxFileSizeBytes()) {
            throw new InvalidUploadException(
                    "File too large: %d bytes (max %d)".formatted(sizeBytes, props.maxFileSizeBytes())
            );
        }
        if (mimeType == null || !props.allowedMimeTypes().contains(mimeType.toLowerCase())) {
            throw new InvalidUploadException(
                    "Unsupported MIME type: %s (allowed: %s)".formatted(mimeType, props.allowedMimeTypes())
            );
        }
    }
}
