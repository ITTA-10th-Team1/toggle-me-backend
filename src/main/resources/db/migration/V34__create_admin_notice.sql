CREATE TABLE admin_notice
(
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    author     VARCHAR(20)  NOT NULL,
    content    VARCHAR(500) NOT NULL,
    created_at DATETIME(6)  NOT NULL,
    updated_at DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_admin_notice_created_at (created_at, id)
);
