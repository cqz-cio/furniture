-- Private product artwork. The shared public-file API must never expose a draft.
-- No implicit grants, catalogue updates, tenant copies or bulk publication.
CREATE TABLE erp_packaging_image (
  tenant_id BIGINT NOT NULL,
  image_key VARCHAR(48) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  title VARCHAR(128) NOT NULL,
  rights_ref VARCHAR(400) NOT NULL,
  digest CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  mime VARCHAR(24) NOT NULL,
  pixel_width INT NOT NULL, pixel_height INT NOT NULL,
  picture MEDIUMBLOB NOT NULL, thumbnail BLOB NOT NULL,
  created_by BIGINT NOT NULL, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  archived BIT(1) NOT NULL DEFAULT b'0',
  PRIMARY KEY (tenant_id,image_key), UNIQUE KEY uk_pack_image_digest (tenant_id,digest)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE erp_packaging_image_event (
  id BIGINT NOT NULL AUTO_INCREMENT, tenant_id BIGINT NOT NULL, image_key VARCHAR(48) NOT NULL,
  operation VARCHAR(16) NOT NULL, actor BIGINT NOT NULL, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id), KEY ix_pack_image_event (tenant_id,image_key,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
