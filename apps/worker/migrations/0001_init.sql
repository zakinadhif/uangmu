CREATE TABLE IF NOT EXISTS "inboxes" (
  "id" TEXT PRIMARY KEY NOT NULL,
  "alias_local" TEXT NOT NULL UNIQUE,
  "alias_email" TEXT NOT NULL UNIQUE,
  "token_hash" TEXT NOT NULL UNIQUE,
  "created_at" TEXT NOT NULL,
  "last_polled_at" TEXT
);

CREATE TABLE IF NOT EXISTS "inbox_emails" (
  "id" TEXT PRIMARY KEY NOT NULL,
  "inbox_id" TEXT NOT NULL,
  "message_id" TEXT NOT NULL,
  "from_address" TEXT NOT NULL,
  "from_name" TEXT,
  "to_address" TEXT NOT NULL,
  "subject" TEXT,
  "email_date" TEXT,
  "text_body" TEXT,
  "html_body" TEXT,
  "raw_eml" TEXT NOT NULL,
  "received_at" TEXT NOT NULL,
  "is_gmail_verification" INTEGER NOT NULL DEFAULT 0,
  "verification_code" TEXT,
  "verification_url" TEXT,
  "parsed_handler_id" TEXT,
  "parsed_signal_json" TEXT,
  "parse_status" TEXT NOT NULL,
  "parse_error" TEXT,
  UNIQUE("inbox_id", "message_id"),
  FOREIGN KEY ("inbox_id") REFERENCES "inboxes"("id") ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS "idx_inbox_emails_inbox_received"
  ON "inbox_emails" ("inbox_id", "received_at" ASC);
