-- 탈퇴한 회원을 대상으로 한 신고를 1년 뒤 지우기 위한 컬럼
-- target_member_id: 신고당한 회원(기록 신고면 기록 주인). 탈퇴 때 기록이 지워지므로 신고 시점에 남겨 둔다
-- target_withdrawn_at: 그 회원이 탈퇴한 시각. 비어 있으면 보관 기간이 시작되지 않은 것이다
ALTER TABLE report
    ADD COLUMN target_member_id    BIGINT      NULL AFTER target_id,
    ADD COLUMN target_withdrawn_at DATETIME(6) NULL,
    ADD INDEX idx_report_target_member (target_member_id),
    ADD INDEX idx_report_target_withdrawn_at (target_withdrawn_at);

UPDATE report r
    JOIN member m ON r.target_type = 'MEMBER' AND m.id = r.target_id
SET r.target_member_id = m.id;

UPDATE report r
    JOIN item i ON r.target_type = 'ITEM' AND i.id = r.target_id
SET r.target_member_id = i.member_id;

-- 이미 대상(회원·기록)이 없는 신고는 탈퇴 시각을 알 수 없어 지금부터 1년을 센다
UPDATE report
SET target_withdrawn_at = UTC_TIMESTAMP(6)
WHERE target_member_id IS NULL;
