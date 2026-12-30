-- Operational findings contain no mail bodies, credentials or buyer identities.
-- Action history is appended to erp_packaging_review_log (target = site_issue).
CREATE TABLE erp_packaging_issue (
 id BIGINT NOT NULL AUTO_INCREMENT,
 tenant_id BIGINT NOT NULL,
 channel VARCHAR(16) NOT NULL,
 locale VARCHAR(8) NOT NULL,
 kind VARCHAR(24) NOT NULL,
 fingerprint CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 title VARCHAR(320) NOT NULL,
 stage VARCHAR(16) NOT NULL DEFAULT 'open',
 owner_id BIGINT NULL,
 due DATE NULL,
 revision INT NOT NULL DEFAULT 1,
 discovered_at DATETIME NOT NULL,
 last_seen DATETIME NOT NULL,
 last_checked DATETIME NOT NULL,
 present TINYINT NOT NULL DEFAULT 1,
 updated_at DATETIME NOT NULL,
 PRIMARY KEY(id),
 UNIQUE KEY uk_pack_issue_scope(tenant_id,channel,locale,kind,fingerprint),
 KEY ix_pack_issue_inbox(tenant_id,channel,stage,due,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
