-- A refund and its idempotency key commit with the payment state, journal, and outbox event.
-- Keep these records after the short-lived response cache expires.
create table refunds (
    id              uuid primary key,
    payment_id      uuid not null references payments (id),
    merchant_id     varchar(64) not null,
    idempotency_key varchar(255) not null,
    amount_minor    bigint not null check (amount_minor > 0),
    currency        varchar(3) not null,
    created_at      timestamptz not null,
    unique (merchant_id, idempotency_key)
);
create index refunds_payment_idx on refunds (payment_id);
