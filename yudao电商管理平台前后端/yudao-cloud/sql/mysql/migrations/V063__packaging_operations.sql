-- Packaging-only review records. No blanket package, role or tenant grants.
CREATE TABLE erp_packaging_evidence (
  tenant_id BIGINT NOT NULL, product_id BIGINT NOT NULL, spec_version INT NOT NULL,
  image_key VARCHAR(48) NOT NULL, rights_ref VARCHAR(400) NOT NULL, supply_ref VARCHAR(400) NOT NULL,
  state VARCHAR(16) NOT NULL, revision INT NOT NULL,
  actor BIGINT NOT NULL, updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (tenant_id,product_id,spec_version)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- A revision is immutable. Only workflow fields change. The current public version remains
-- live until the reviewed replacement is explicitly published or the prior version expires.
CREATE TABLE erp_packaging_document (
  id BIGINT NOT NULL AUTO_INCREMENT, tenant_id BIGINT NOT NULL, series CHAR(32) NOT NULL,
  version INT NOT NULL, kind VARCHAR(16) NOT NULL, item_key VARCHAR(60) NOT NULL,
  spec_version INT NOT NULL, title_zh VARCHAR(140) NOT NULL, title_en VARCHAR(180) NOT NULL,
  locale VARCHAR(8) NOT NULL, expires_on DATE NOT NULL, state VARCHAR(16) NOT NULL,
  reason VARCHAR(300) NOT NULL DEFAULT '', actor BIGINT NOT NULL, created_by BIGINT NOT NULL,
  file_pdf MEDIUMBLOB NOT NULL, content_hash CHAR(64) NOT NULL, file_size INT NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY(id), UNIQUE KEY uk_packaging_file_version(tenant_id,series,version),
  KEY ix_packaging_file_reader(tenant_id,state,item_key,spec_version,expires_on)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE erp_packaging_review_log (
  id BIGINT NOT NULL AUTO_INCREMENT, tenant_id BIGINT NOT NULL,
  target VARCHAR(16) NOT NULL, object_id BIGINT NOT NULL, version INT NOT NULL,
  action VARCHAR(24) NOT NULL, note VARCHAR(900) NOT NULL, actor BIGINT NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY(id), KEY ix_packaging_review(tenant_id,target,object_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT INTO system_menu(name,permission,type,sort,parent_id,path,icon,component,component_name,status,visible,keep_alive,always_show,creator,updater)
SELECT '包装站运营','erp:packaging:operations',2,8,parent_id,'packaging-operations','ep:data-analysis','crm/packagingOps/index','CrmPackagingOps',0,1,0,1,'1','1'
FROM system_menu WHERE component='crm/clue/index' AND deleted=0 LIMIT 1;

