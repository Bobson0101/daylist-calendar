CREATE TABLE IF NOT EXISTS scheduled_reminders (
  device_hash TEXT NOT NULL,
  task_id TEXT NOT NULL,
  revision INTEGER NOT NULL,
  binding_id TEXT NOT NULL,
  retry_key TEXT NOT NULL,
  payload_hash TEXT NOT NULL,
  message TEXT NOT NULL,
  due_at INTEGER NOT NULL,
  next_at INTEGER NOT NULL,
  attempts INTEGER NOT NULL DEFAULT 0,
  terminal INTEGER NOT NULL DEFAULT 0,
  lease_until INTEGER NOT NULL DEFAULT 0,
  last_error TEXT NOT NULL DEFAULT '',
  sent_due_at INTEGER NOT NULL DEFAULT 0,
  sent_binding_id TEXT NOT NULL DEFAULT '',
  updated_at INTEGER NOT NULL,
  PRIMARY KEY(device_hash, task_id)
);
CREATE INDEX IF NOT EXISTS scheduled_due ON scheduled_reminders(terminal, next_at);
CREATE TABLE IF NOT EXISTS cloud_runtime (name TEXT PRIMARY KEY, value INTEGER NOT NULL);
