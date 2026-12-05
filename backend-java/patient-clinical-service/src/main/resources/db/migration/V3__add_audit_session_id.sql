-- session_id referencia logicamente user_sessions no banco IAM. Não há FK entre bancos.
ALTER TABLE audit_logs
    ADD COLUMN session_id VARCHAR(36);

CREATE INDEX ix_audit_logs_session_timestamp ON audit_logs (session_id, timestamp DESC);
CREATE INDEX ix_audit_logs_record_id ON audit_logs (record_id);
