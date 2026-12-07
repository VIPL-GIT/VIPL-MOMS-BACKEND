-- The report verification setting now also covers billing and stores approvals (discount, refund, purchase
-- requisition, purchase order). Same permission and the same holders; only its wording changes.
UPDATE auth_permissions
SET display_name = 'Choose second-person checks (one or two people)',
    description  = 'Decide per hospital whether lab results, imaging reports and procedure/ECG reports need a second person to verify them, and whether discounts, refunds, purchase requisitions and purchase orders need a second person to approve them.',
    updated_at   = NOW()
WHERE code = 'hospital.report-verification.manage';
