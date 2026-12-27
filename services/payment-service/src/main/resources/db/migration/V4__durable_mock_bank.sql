-- The demo bank must answer lookups from any payment-service replica, including after a restart.
-- A real bank adapter would query the acquiring bank instead of this table.
create table mock_bank_authorizations (
    reference      uuid primary key,
    approved       boolean not null,
    bank_reference varchar(128),
    decline_reason varchar(128),
    check ((approved and bank_reference is not null and decline_reason is null)
        or (not approved and bank_reference is null and decline_reason is not null))
);
