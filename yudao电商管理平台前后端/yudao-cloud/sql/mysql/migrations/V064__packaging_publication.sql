-- A release is pinned to an exact reviewed product. No automatic promotion of legacy evidence.
CREATE TABLE erp_packaging_publication (
  tenant_id BIGINT NOT NULL, product_id BIGINT NOT NULL, spec_version INT NOT NULL,
  sku VARCHAR(64) NOT NULL, image_key VARCHAR(48) NOT NULL, evidence_revision INT NOT NULL,
  released_revision BIGINT NOT NULL, released_by BIGINT NOT NULL, released_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (tenant_id,product_id), UNIQUE KEY uk_packaging_release (tenant_id,released_revision)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Add an action only. Each dedicated tenant package and role must be granted explicitly.
INSERT INTO system_menu(name,permission,type,sort,parent_id,status)
SELECT '包装商品发布和下架','erp:packaging:publish',3,4,id,0
FROM system_menu WHERE permission='erp:packaging:query' AND deleted=0 LIMIT 1;
