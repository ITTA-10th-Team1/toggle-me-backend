CREATE TABLE member_consent
(
    id           BIGINT      NOT NULL AUTO_INCREMENT,
    member_id    BIGINT      NOT NULL,
    type         VARCHAR(20) NOT NULL,
    version      VARCHAR(20) NOT NULL,
    agreed_at    DATETIME(6) NOT NULL,
    withdrawn_at DATETIME(6) NULL,
    created_at   DATETIME(6) NOT NULL,
    updated_at   DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_member_consent_member_type_version UNIQUE (member_id, type, version),
    CONSTRAINT fk_member_consent_member FOREIGN KEY (member_id) REFERENCES member (id) ON DELETE CASCADE
);
