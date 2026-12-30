-- Packaging enquiry site. No blanket grants, no catalogue data, no stock or prices.
-- Native ERP rows own category, product, standard and unit. Extension keys are immutable.
CREATE TABLE erp_packaging_catalog (
  tenant_id BIGINT NOT NULL PRIMARY KEY,
  revision BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE erp_packaging_category (
  tenant_id BIGINT NOT NULL, category_id BIGINT NOT NULL, slug VARCHAR(60) NOT NULL,
  name_en VARCHAR(128) NOT NULL, scene VARCHAR(32) NOT NULL,
  intro_zh VARCHAR(512) NOT NULL DEFAULT '', intro_en VARCHAR(512) NOT NULL DEFAULT '',
  PRIMARY KEY(tenant_id, category_id), UNIQUE KEY uk_category_slug(tenant_id, slug)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE erp_packaging_variant (
  tenant_id BIGINT NOT NULL, product_id BIGINT NOT NULL, item_key VARCHAR(60) NOT NULL,
  slug VARCHAR(128) NOT NULL, sku VARCHAR(64) NULL,
  name_en VARCHAR(255) NOT NULL, size_en VARCHAR(255) NOT NULL,
  material_zh VARCHAR(96) NOT NULL, material_en VARCHAR(96) NOT NULL,
  capacity VARCHAR(64) NOT NULL DEFAULT '', pieces_per_carton INT NULL,
  description_zh VARCHAR(1200) NOT NULL, description_en VARCHAR(1200) NOT NULL,
  image_key VARCHAR(48) NOT NULL, source_key VARCHAR(32) NOT NULL, source_page INT NOT NULL,
  sort_order INT NOT NULL, spec_version INT NOT NULL DEFAULT 1,
  PRIMARY KEY(tenant_id, product_id), UNIQUE KEY uk_item_key(tenant_id, item_key),
  UNIQUE KEY uk_item_slug(tenant_id, slug), UNIQUE KEY uk_item_sku(tenant_id, sku)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Each pair is stored once. Confirmation applies to the exact two specification versions only.
CREATE TABLE erp_packaging_accessory (
  tenant_id BIGINT NOT NULL, product_a BIGINT NOT NULL, product_b BIGINT NOT NULL,
  version_a INT NOT NULL, version_b INT NOT NULL, confirmed BIT(1) NOT NULL DEFAULT b'0',
  evidence VARCHAR(512) NOT NULL DEFAULT '', updated_by BIGINT NOT NULL, updated_at DATETIME NOT NULL,
  PRIMARY KEY(tenant_id,product_a,product_b), KEY ix_accessory_b(tenant_id,product_b)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE erp_packaging_revision (
  tenant_id BIGINT NOT NULL, revision BIGINT NOT NULL, operation VARCHAR(24) NOT NULL,
  object_key VARCHAR(160) NOT NULL, actor BIGINT NOT NULL, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  detail JSON NOT NULL, PRIMARY KEY(tenant_id,revision)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE erp_packaging_reader (
  tenant_id BIGINT NOT NULL, locale VARCHAR(8) NOT NULL, revision BIGINT NOT NULL, last_seen DATETIME NOT NULL,
  PRIMARY KEY(tenant_id,locale)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO system_menu(name,permission,type,sort,parent_id,path,icon,component,component_name,status,visible,keep_alive,always_show,creator,updater)
SELECT '包装商品库','erp:packaging:query',2,9,parent_id,'packaging','ep:box','crm/packaging/index','CrmPackaging',0,1,0,1,'1','1'
FROM system_menu WHERE component='crm/clue/index' AND deleted=0 LIMIT 1;
INSERT INTO system_menu (name,permission,type,sort,parent_id,status)
SELECT '维护包装商品','erp:packaging:update',3,1,id,0 FROM system_menu WHERE permission='erp:packaging:query' AND deleted=0 LIMIT 1;
INSERT INTO system_menu (name,permission,type,sort,parent_id,status)
SELECT '核实配件适配','erp:packaging:verify',3,2,id,0 FROM system_menu WHERE permission='erp:packaging:query' AND deleted=0 LIMIT 1;
