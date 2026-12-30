-- Opt-in website sales workflow. Existing CRM clues remain on the legacy path.
ALTER TABLE crm_clue
    ADD COLUMN inquiry_site varchar(32) NOT NULL DEFAULT '' COMMENT '经鉴权的双向接入站点' AFTER inquiry_type;

CREATE TABLE crm_website_case (
    tenant_id bigint NOT NULL,
    clue_id bigint NOT NULL,
    site_key varchar(32) NOT NULL,
    external_id varchar(64) NOT NULL,
    locale varchar(32) NOT NULL,
    request_snapshot mediumtext NOT NULL COMMENT '询盘原件与私有附件索引，无文件内容',
    state_json text NOT NULL COMMENT '销售流程与版本',
    version int NOT NULL DEFAULT 0,
    acknowledged_version int NOT NULL DEFAULT 0 COMMENT '网站上次确认同步的版本',
    create_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (tenant_id, clue_id),
    UNIQUE KEY uk_site_reference (tenant_id, site_key, external_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='官网询盘销售处理';

CREATE TABLE crm_website_case_event (
    tenant_id bigint NOT NULL,
    clue_id bigint NOT NULL,
    version int NOT NULL,
    request_key varchar(96) NOT NULL,
    request_hash char(64) NOT NULL,
    actor_id bigint NULL COMMENT '客户追问为空',
    actor_name varchar(128) NOT NULL,
    action varchar(32) NOT NULL,
    payload text NOT NULL COMMENT '经校验的内部事件',
    buyer_payload text NULL COMMENT '只存明确对客发布的字段',
    created_at bigint NOT NULL COMMENT 'UTC epoch milliseconds',
    PRIMARY KEY (tenant_id,clue_id,version),
    UNIQUE KEY uk_case_request (tenant_id,clue_id,request_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='官网询盘处理时间线与回执增量';

-- Permissions are opt-in, not granted to existing packages, staff or other tenants.
INSERT INTO system_menu (name, permission, type, sort, parent_id, status)
SELECT '询盘分派', 'crm:inquiry:assign', 3, 91, parent_id, 0
FROM system_menu WHERE permission='crm:clue:query' AND deleted=0 LIMIT 1;
INSERT INTO system_menu (name, permission, type, sort, parent_id, status)
SELECT '负责询盘跟进回复与报价', 'crm:inquiry:handle', 3, 92, parent_id, 0
FROM system_menu WHERE permission='crm:clue:query' AND deleted=0 LIMIT 1;
