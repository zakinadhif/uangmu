-- Rebuild inbox_emails as a pure dumb email relay table without server-side parsing columns.
CREATE TABLE "inbox_emails_new" (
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
  UNIQUE("inbox_id", "message_id"),
  FOREIGN KEY ("inbox_id") REFERENCES "inboxes"("id") ON DELETE CASCADE
);

INSERT INTO "inbox_emails_new" (
  "id",
  "inbox_id",
  "message_id",
  "from_address",
  "from_name",
  "to_address",
  "subject",
  "email_date",
  "text_body",
  "html_body",
  "raw_eml",
  "received_at"
)
SELECT
  "id",
  "inbox_id",
  "message_id",
  "from_address",
  "from_name",
  "to_address",
  "subject",
  "email_date",
  "text_body",
  "html_body",
  "raw_eml",
  "received_at"
FROM "inbox_emails";

DROP TABLE "inbox_emails";

ALTER TABLE "inbox_emails_new" RENAME TO "inbox_emails";

CREATE INDEX IF NOT EXISTS "idx_inbox_emails_inbox_received"
  ON "inbox_emails" ("inbox_id", "received_at" ASC);
