ALTER TABLE alert_origin ADD COLUMN selfcheck_id varchar(64) NULL DEFAULT NULL COMMENT '功能自检消息关联标识';
CREATE INDEX idx_alert_origin_selfcheck_id ON alert_origin (selfcheck_id);
