-- Preserve submitted fields in full. Legacy sites still enforce their original limits at intake.
ALTER TABLE crm_clue
  MODIFY COLUMN contact_name varchar(200) NOT NULL DEFAULT '' COMMENT '网页联系人姓名',
  MODIFY COLUMN company_name varchar(200) NOT NULL DEFAULT '' COMMENT '网页公司名称';
ALTER TABLE crm_customer MODIFY COLUMN name varchar(200) NOT NULL DEFAULT '' COMMENT '客户名称';
ALTER TABLE crm_contact MODIFY COLUMN name varchar(200) NOT NULL DEFAULT '' COMMENT '联系人姓名';

-- Public itemized offers are an immutable projection of a saved version. No internal costs here.
ALTER TABLE crm_website_case_event MODIFY payload mediumtext NOT NULL, MODIFY buyer_payload mediumtext NULL;
CREATE TABLE crm_website_quote_item (
  tenant_id bigint NOT NULL,
  clue_id bigint NOT NULL,
  quote_version int NOT NULL,
  line_no int NOT NULL,
  source_line varchar(100) COLLATE utf8mb4_bin NOT NULL,
  description varchar(360) NOT NULL,
  quantity bigint NOT NULL,
  unit varchar(12) NOT NULL,
  unit_price decimal(18,6) NOT NULL,
  line_total decimal(32,4) NOT NULL,
  currency char(3) NOT NULL,
  valid_until date NOT NULL,
  PRIMARY KEY(tenant_id,clue_id,quote_version,line_no),
  UNIQUE KEY uk_quote_source(tenant_id,clue_id,quote_version,source_line)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- One mutex per tenant and normalized name. Existing unrelated CRM permissions are not changed.
CREATE TABLE crm_website_customer_lock (
  tenant_id bigint NOT NULL,
  company varchar(200) COLLATE utf8mb4_unicode_ci NOT NULL,
  PRIMARY KEY(tenant_id,company)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE crm_website_outcome (
  tenant_id bigint NOT NULL,
  clue_id bigint NOT NULL,
  result varchar(8) NOT NULL,
  customer_id bigint NULL,
  contact_id bigint NULL,
  quote_version int NULL,
  currency char(3) NULL,
  subtotal decimal(34,4) NULL,
  loss_reason varchar(24) NULL,
  evidence varchar(1000) NOT NULL,
  actor_id bigint NOT NULL,
  finished_at bigint NOT NULL,
  PRIMARY KEY(tenant_id,clue_id),
  KEY ix_customer(tenant_id,customer_id,result,finished_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- No assignment or management permissions are granted by this migration.
