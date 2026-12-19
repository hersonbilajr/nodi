-- V5 generated the name of this cross-column constraint.
DO $$
DECLARE old_name name;
BEGIN
  SELECT conname INTO STRICT old_name FROM pg_constraint
  WHERE conrelid='payments'::regclass AND contype='c'
    AND pg_get_constraintdef(oid) LIKE '%sandbox%method%';
  EXECUTE format('ALTER TABLE payments DROP CONSTRAINT %I',old_name);
END $$;
ALTER TABLE payments
  ADD COLUMN provider_id text UNIQUE,
  ADD COLUMN checkout_url text,
  ADD COLUMN provider_receipt text UNIQUE,
  ADD COLUMN next_check timestamptz,
  ADD CONSTRAINT payment_channel CHECK (
    (NOT sandbox OR method <> 'CASH') AND
    ((provider_id IS NULL) = (checkout_url IS NULL)) AND
    (CASE WHEN sandbox OR method='CASH'
      THEN provider_id IS NULL AND provider_receipt IS NULL
      ELSE (paid_at IS NULL) = (provider_receipt IS NULL)
        AND (paid_at IS NULL OR provider_id IS NOT NULL) END)
  );
CREATE INDEX payment_reconciliation ON payments(next_check) WHERE paid_at IS NULL AND provider_id IS NOT NULL;
