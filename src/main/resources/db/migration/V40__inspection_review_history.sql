CREATE TABLE inspection_review (
  inspection_id BIGINT NOT NULL REFERENCES phytosanitary_inspection(id) ON DELETE CASCADE,
  version BIGINT NOT NULL CHECK (version >= 0),
  assessment_status VARCHAR(20) NOT NULL CHECK (assessment_status IN ('SUSPECTED', 'CONFIRMED', 'DISCARDED')),
  resolved BOOLEAN NOT NULL,
  review_notes TEXT,
  reviewed_by_user_id BIGINT REFERENCES app_user(id),
  reviewed_at TIMESTAMP WITH TIME ZONE,
  PRIMARY KEY (inspection_id, version)
);

-- An annulment increments the inspection version after the last recorded review.
INSERT INTO inspection_review (inspection_id, version, assessment_status, resolved, review_notes, reviewed_by_user_id, reviewed_at)
SELECT id, CASE WHEN canceled_at IS NOT NULL AND version > 0 THEN version - 1 ELSE version END,
       assessment_status, resolved, review_notes, reviewed_by_user_id, reviewed_at
FROM phytosanitary_inspection
WHERE reviewed_at IS NOT NULL OR reviewed_by_user_id IS NOT NULL OR review_notes IS NOT NULL
   OR assessment_status <> 'SUSPECTED' OR resolved;
