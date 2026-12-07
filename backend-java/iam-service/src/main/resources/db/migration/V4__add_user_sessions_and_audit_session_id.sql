CREATE TABLE user_sessions (
    id                  VARCHAR(36) PRIMARY KEY,
    user_id             VARCHAR(36) NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    started_at          TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_activity_at    TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ended_at            TIMESTAMPTZ,
    expires_at          TIMESTAMPTZ NOT NULL,
    ip_address          VARCHAR(45),
    user_agent          VARCHAR(512),
    status              VARCHAR(20) NOT NULL,
    closure_reason      VARCHAR(100),
    organization_id     VARCHAR(36),
    CONSTRAINT ck_user_sessions_status
        CHECK (status IN ('ACTIVE', 'ENDED', 'EXPIRED', 'REVOKED'))
);

CREATE INDEX ix_user_sessions_user_status ON user_sessions (user_id, status);
CREATE INDEX ix_user_sessions_last_activity ON user_sessions (last_activity_at DESC);
CREATE INDEX ix_user_sessions_expires_at ON user_sessions (expires_at);

ALTER TABLE refresh_tokens
    ADD COLUMN session_id VARCHAR(36);

ALTER TABLE refresh_tokens
    ADD CONSTRAINT fk_refresh_tokens_session
        FOREIGN KEY (session_id) REFERENCES user_sessions (id) ON DELETE RESTRICT;

CREATE INDEX ix_refresh_tokens_session_id ON refresh_tokens (session_id);

ALTER TABLE audit_logs
    ADD COLUMN session_id VARCHAR(36);

ALTER TABLE audit_logs
    ADD CONSTRAINT fk_audit_logs_session
        FOREIGN KEY (session_id) REFERENCES user_sessions (id) ON DELETE RESTRICT;

CREATE INDEX ix_audit_logs_session_timestamp ON audit_logs (session_id, timestamp DESC);
CREATE INDEX ix_audit_logs_record_id ON audit_logs (record_id);
