-- 기관 이름이 같다는 이유만으로 다른 교사를 같은 기관에 넣지 않는다.
-- 이미 있는 기관의 교사가 초대코드를 공유해야 같은 기관에 합류할 수 있다.
-- 기존 기관에는 임의 코드를 채운다. 교사는 로그인 응답에서 자기 기관의 코드를 확인한다.

ALTER TABLE organizations ADD COLUMN invite_code VARCHAR(10);

UPDATE organizations
SET invite_code = upper(substr(md5(random()::text || id::text || clock_timestamp()::text), 1, 10))
WHERE invite_code IS NULL;

ALTER TABLE organizations ALTER COLUMN invite_code SET NOT NULL;
ALTER TABLE organizations ADD CONSTRAINT uq_organizations_invite_code UNIQUE (invite_code);
