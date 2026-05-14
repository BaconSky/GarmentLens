package co.fikse.garmentlens.domain;

import java.util.UUID;

public class GarmentNotFoundException extends RuntimeException {

    public GarmentNotFoundException(UUID id) {
        super("Garment not found: " + id);
    }
}
