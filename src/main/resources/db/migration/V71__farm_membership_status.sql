-- Revoking keeps the row because tasks refer to the membership of their assignee.
-- Existing memberships take ACTIVE, which satisfies the check.
ALTER TABLE farm_membership ADD COLUMN status VARCHAR(10) DEFAULT 'ACTIVE' NOT NULL;
ALTER TABLE farm_membership ADD CONSTRAINT farm_membership_status_check
  CHECK (status IN ('ACTIVE', 'SUSPENDED', 'REVOKED'));

-- The changes recorded so far are all role assignments.
ALTER TABLE farm_membership_change ADD COLUMN action VARCHAR(10) DEFAULT 'ASSIGN' NOT NULL;
ALTER TABLE farm_membership_change ADD CONSTRAINT farm_membership_change_action_check
  CHECK (action IN ('ASSIGN', 'SUSPEND', 'RESTORE', 'REVOKE'));
