CREATE TABLE devices (secret_hash TEXT PRIMARY KEY, user_id TEXT, binding_id TEXT NOT NULL DEFAULT '', blocked INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL, paired_at INTEGER);
CREATE INDEX devices_user ON devices(user_id);
CREATE TABLE pair_codes (code_hash TEXT PRIMARY KEY, device_hash TEXT NOT NULL UNIQUE, expires_at INTEGER NOT NULL);
CREATE INDEX pair_expiry ON pair_codes(expires_at);
CREATE TABLE deliveries (device_hash TEXT NOT NULL, retry_key TEXT NOT NULL, payload_hash TEXT NOT NULL, binding_id TEXT NOT NULL, line_key TEXT NOT NULL UNIQUE, month TEXT NOT NULL, created_at INTEGER NOT NULL, accepted INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(device_hash,retry_key));
CREATE INDEX delivery_month ON deliveries(month);
CREATE TABLE webhook_events (event_id TEXT PRIMARY KEY, created_at INTEGER NOT NULL);
CREATE TABLE rate_limits (bucket TEXT PRIMARY KEY, count INTEGER NOT NULL, expires_at INTEGER NOT NULL);
