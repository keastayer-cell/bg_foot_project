ALTER TABLE work.w_season_transfer_request ADD COLUMN approved_at timestamptz;

-- For old revocations processed_at contains only the time of revocation.
UPDATE work.w_season_transfer_request
SET approved_at = processed_at
WHERE status = 'APPROVED';
