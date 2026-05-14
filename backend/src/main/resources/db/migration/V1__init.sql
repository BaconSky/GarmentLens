CREATE TABLE garments (
    id                    UUID PRIMARY KEY,
    image_object_key      TEXT NOT NULL,
    type                  TEXT,
    damage                TEXT,
    material              TEXT,
    complexity            TEXT,
    classification_status TEXT NOT NULL,
    workflow_status       TEXT NOT NULL,
    created_at            TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_garments_workflow_status ON garments (workflow_status);
