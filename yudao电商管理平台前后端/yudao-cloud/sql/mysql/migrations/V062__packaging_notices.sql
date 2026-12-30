-- Opt-in packaging notifications, independent from buyer-facing replies and manual first response.
CREATE TABLE crm_website_notice (
    id bigint NOT NULL AUTO_INCREMENT,
    tenant_id bigint NOT NULL,
    clue_id bigint NOT NULL,
    event_type varchar(32) NOT NULL,
    anchor_key varchar(80) NOT NULL,
    user_id bigint NOT NULL,
    channel varchar(16) NOT NULL,
    state varchar(16) NOT NULL DEFAULT 'pending',
    attempts int NOT NULL DEFAULT 0,
    next_at bigint NOT NULL DEFAULT 0,
    sent_at bigint NULL,
    message_id bigint NULL,
    error_code varchar(40) NULL,
    created_at bigint NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_notice (tenant_id,clue_id,event_type,anchor_key,user_id,channel),
    INDEX by_notice_state (tenant_id,state,next_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='询盘主动提醒，按事项、接收人及渠道分别去重';
