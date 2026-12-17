-- AI 가구 후보·추천 태그에 대한 신고. 분석 1건당 1건이고, 분석이 지워지면(회원 탈퇴 포함) 같이 지워진다.
CREATE TABLE image_analysis_report
(
    id                BIGINT      NOT NULL AUTO_INCREMENT,
    image_analysis_id BIGINT      NOT NULL,
    category_reported BOOLEAN     NOT NULL,
    tag_reported      BOOLEAN     NOT NULL,
    reason            VARCHAR(20) NOT NULL,
    created_at        DATETIME(6) NOT NULL,
    updated_at        DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_image_analysis_report_analysis UNIQUE (image_analysis_id),
    INDEX idx_image_analysis_report_created_at (created_at),
    CONSTRAINT fk_image_analysis_report_analysis FOREIGN KEY (image_analysis_id)
        REFERENCES image_analysis (id) ON DELETE CASCADE
);
