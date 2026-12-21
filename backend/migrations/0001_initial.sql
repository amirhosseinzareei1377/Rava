-- RAVA Optional Backend D1 Migration 0001
-- Privacy Invariant: NEVER stores raw call audio, SMS content, or contact lists.

CREATE TABLE IF NOT EXISTS devices (
  device_id TEXT PRIMARY KEY,
  platform TEXT NOT NULL CHECK (platform IN ('android', 'ios')),
  identity_public_key_b64 TEXT NOT NULL,
  apns_voip_token TEXT,
  app_version TEXT NOT NULL,
  created_at_ms INTEGER NOT NULL,
  last_seen_ms INTEGER NOT NULL,
  revoked INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS pairing_sessions (
  pairing_token_id TEXT PRIMARY KEY,
  gateway_device_id TEXT NOT NULL,
  ephemeral_public_key_b64 TEXT NOT NULL,
  expires_at_ms INTEGER NOT NULL,
  consumed INTEGER NOT NULL DEFAULT 0,
  created_at_ms INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_pairing_expires ON pairing_sessions(expires_at_ms);

CREATE TABLE IF NOT EXISTS subscriptions (
  account_id TEXT PRIMARY KEY,
  tier TEXT NOT NULL CHECK (tier IN ('local_free', 'cloud_relay_pro')),
  status TEXT NOT NULL CHECK (status IN ('active', 'expired', 'revoked')),
  expires_at_ms INTEGER NOT NULL,
  updated_at_ms INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS compatibility_configs (
  config_version TEXT PRIMARY KEY,
  published_at_utc TEXT NOT NULL,
  payload_json TEXT NOT NULL,
  ed25519_signature_b64 TEXT NOT NULL,
  is_active INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS privacy_diagnostics (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  received_at_ms INTEGER NOT NULL,
  manufacturer TEXT NOT NULL,
  model_hash TEXT NOT NULL,
  android_sdk INTEGER NOT NULL,
  compatibility_class TEXT NOT NULL,
  active_transport TEXT NOT NULL,
  packet_loss_pct REAL,
  jitter_ms REAL,
  rtt_ms INTEGER
);

CREATE INDEX IF NOT EXISTS idx_diag_received ON privacy_diagnostics(received_at_ms);
