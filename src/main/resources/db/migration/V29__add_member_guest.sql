ALTER TABLE member
    ADD COLUMN guest BOOLEAN NOT NULL DEFAULT FALSE;

-- 시간당 게스트 생성 수 제한(GuestService)이 쓴다
CREATE INDEX idx_member_guest_created_at ON member (guest, created_at);
