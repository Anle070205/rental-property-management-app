CREATE TABLE IF NOT EXISTS uploaded_images (
    id VARCHAR(36) PRIMARY KEY,
    uploader_id BIGINT NOT NULL,
    purpose VARCHAR(20) NOT NULL,
    content_type VARCHAR(20) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    INDEX idx_uploaded_images_created_at (created_at)
) ENGINE=InnoDB;
