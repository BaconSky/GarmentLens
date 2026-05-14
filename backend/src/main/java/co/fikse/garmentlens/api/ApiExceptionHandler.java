package co.fikse.garmentlens.api;

import co.fikse.garmentlens.domain.GarmentNotFoundException;
import co.fikse.garmentlens.upload.InvalidUploadException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(InvalidUploadException.class)
    public ResponseEntity<ErrorResponse> handleInvalidUpload(InvalidUploadException e) {
        return ResponseEntity.badRequest().body(new ErrorResponse("invalid_upload", e.getMessage()));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleTooLarge(MaxUploadSizeExceededException e) {
        return ResponseEntity
                .status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(new ErrorResponse("file_too_large", "Upload exceeded the configured multipart limit"));
    }

    @ExceptionHandler(GarmentNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(GarmentNotFoundException e) {
        return ResponseEntity
                .status(HttpStatus.NOT_FOUND)
                .body(new ErrorResponse("not_found", e.getMessage()));
    }

    public record ErrorResponse(String code, String message) {
    }
}
