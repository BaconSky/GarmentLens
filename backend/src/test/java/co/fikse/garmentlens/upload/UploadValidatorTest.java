package co.fikse.garmentlens.upload;

import co.fikse.garmentlens.config.UploadProperties;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UploadValidatorTest {

    private static final long MAX_BYTES = 1_000_000;
    private static final List<String> ALLOWED = List.of("image/jpeg", "image/png", "image/webp");

    private final UploadValidator validator = new UploadValidator(
            new UploadProperties(MAX_BYTES, ALLOWED)
    );

    @Test
    void rejectsEmptyFile() {
        assertThatThrownBy(() -> validator.validate(0, "image/jpeg"))
                .isInstanceOf(InvalidUploadException.class)
                .hasMessageContaining("empty");
    }

    @Test
    void rejectsOversizedFile() {
        assertThatThrownBy(() -> validator.validate(MAX_BYTES + 1, "image/jpeg"))
                .isInstanceOf(InvalidUploadException.class)
                .hasMessageContaining("too large");
    }

    @Test
    void rejectsUnsupportedMimeType() {
        assertThatThrownBy(() -> validator.validate(1000, "application/pdf"))
                .isInstanceOf(InvalidUploadException.class)
                .hasMessageContaining("Unsupported");
    }

    @Test
    void rejectsNullMimeType() {
        assertThatThrownBy(() -> validator.validate(1000, null))
                .isInstanceOf(InvalidUploadException.class)
                .hasMessageContaining("Unsupported");
    }

    @Test
    void acceptsValidJpeg() {
        assertThatCode(() -> validator.validate(500, "image/jpeg")).doesNotThrowAnyException();
    }

    @Test
    void acceptsValidPng() {
        assertThatCode(() -> validator.validate(500, "image/png")).doesNotThrowAnyException();
    }

    @Test
    void acceptsValidWebp() {
        assertThatCode(() -> validator.validate(500, "image/webp")).doesNotThrowAnyException();
    }

    @Test
    void mimeMatchingIsCaseInsensitive() {
        assertThatCode(() -> validator.validate(500, "IMAGE/JPEG")).doesNotThrowAnyException();
    }

    @Test
    void acceptsExactlyMaxSize() {
        assertThatCode(() -> validator.validate(MAX_BYTES, "image/jpeg")).doesNotThrowAnyException();
    }
}
