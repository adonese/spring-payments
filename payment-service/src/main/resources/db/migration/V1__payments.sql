CREATE TABLE payments (
    id uuid PRIMARY KEY,
    idempotency_key varchar(128) NOT NULL UNIQUE,
    merchant_reference varchar(80) NOT NULL,
    amount bigint NOT NULL CHECK (amount > 0),
    currency varchar(3) NOT NULL CHECK (currency = 'AED'),
    status varchar(16) NOT NULL CHECK (status IN ('CREATED', 'PENDING', 'SUCCEEDED', 'FAILED')),
    session_id uuid UNIQUE,
    redirect_url text,
    event_id uuid UNIQUE,
    created_at timestamptz NOT NULL DEFAULT now(),
    CHECK ((status = 'CREATED') = (session_id IS NULL)),
    CHECK ((status = 'CREATED') = (redirect_url IS NULL)),
    CHECK ((status IN ('SUCCEEDED', 'FAILED')) = (event_id IS NOT NULL))
);
