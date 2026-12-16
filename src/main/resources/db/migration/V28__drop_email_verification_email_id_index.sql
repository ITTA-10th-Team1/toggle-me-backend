-- V23의 (email, purpose, id) 인덱스가 email 조회까지 처리하므로 V22의 (email, id) 인덱스는 필요 없다
ALTER TABLE email_verification DROP INDEX idx_email_verification_email_id;
