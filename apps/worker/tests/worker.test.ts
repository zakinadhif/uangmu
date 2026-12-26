import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import { describe, it } from "node:test";
import { handleFetch, type Env } from "../src/index";
import { ingestEmailForInbox, resolveInboxByAlias } from "../src/ingest";
import { createInMemoryD1 } from "./mock-d1";

const FIXTURES_DIR = path.resolve(
  process.cwd(),
  "../../packages/shared/tests/fixtures/emails"
);

function createEnv(): { env: Env; close: () => void } {
  const d1 = createInMemoryD1();
  d1.applyAllMigrations();
  return {
    env: { DB: d1.db, EMAIL_DOMAIN: "uangmu.test" },
    close: () => d1.sqlite.close(),
  };
}

describe("Uangmu Cloudflare Email Worker", () => {
  it("pairs a zero-login inbox, rejects bad tokens, ingests Jago emails with deduplication, and extracts Gmail verification", async () => {
    const { env, close } = createEnv();
    try {
      // 1. Health check
      const healthRes = await handleFetch(
        new Request("https://worker.test/api/health"),
        env
      );
      assert.equal(healthRes.status, 200);

      // 2. Pair inbox
      const pairRes = await handleFetch(
        new Request("https://worker.test/api/inboxes", { method: "POST" }),
        env
      );
      assert.equal(pairRes.status, 201);
      const paired = (await pairRes.json()) as {
        inboxId: string;
        aliasEmail: string;
        token: string;
        gmailFilterQuery: string;
        gmailFilterXml: string;
      };
      assert.ok(paired.aliasEmail.startsWith("receipts+"));
      assert.ok(paired.aliasEmail.endsWith("@uangmu.test"));
      assert.ok(paired.gmailFilterQuery.includes("noreply@jago.com"));
      assert.ok(paired.gmailFilterXml.includes("Uangmu"));

      // 3. Reject missing/invalid bearer token
      const unauthRes = await handleFetch(
        new Request("https://worker.test/api/inboxes/me/emails", {
          headers: { Authorization: "Bearer wrong-token" },
        }),
        env
      );
      assert.equal(unauthRes.status, 401);

      // 4. Resolve alias via email routing helper
      const resolvedInbox = await resolveInboxByAlias(
        env.DB,
        paired.aliasEmail,
        null
      );
      assert.equal(resolvedInbox?.id, paired.inboxId);

      // 5. Ingest Bank Jago QRIS payment fixture twice (verify dedup)
      const qrisEml = fs.readFileSync(
        path.join(FIXTURES_DIR, "jago_qris-payment.eml"),
        "utf8"
      );
      const firstIngest = await ingestEmailForInbox(env.DB, paired.inboxId, {
        raw: qrisEml,
        envelopeTo: paired.aliasEmail,
      });
      assert.equal(firstIngest.deduplicated, false);
      assert.equal(firstIngest.email.parse_status, "parsed");
      assert.equal(firstIngest.parsedSignal?.kind, "expense");
      assert.equal(firstIngest.parsedSignal?.amount, 3000);

      const secondIngest = await ingestEmailForInbox(env.DB, paired.inboxId, {
        raw: qrisEml,
        envelopeTo: paired.aliasEmail,
      });
      assert.equal(secondIngest.deduplicated, true);

      // 6. Ingest pocket transfer & incoming transfer via API
      const pocketEml = fs.readFileSync(
        path.join(FIXTURES_DIR, "jago_pocket-transfer.eml"),
        "utf8"
      );
      const apiIngestRes = await handleFetch(
        new Request("https://worker.test/api/inboxes/me/ingest", {
          method: "POST",
          headers: {
            Authorization: `Bearer ${paired.token}`,
            "Content-Type": "application/json",
          },
          body: JSON.stringify({ rawEml: pocketEml }),
        }),
        env
      );
      assert.equal(apiIngestRes.status, 201);

      // 7. Ingest Gmail forwarding verification email
      const gmailVerifEml = [
        "From: Google Forwarding <forwarding-noreply@google.com>",
        `To: ${paired.aliasEmail}`,
        "Subject: Gmail Forwarding Confirmation (#987654321)",
        "Message-ID: <gmail-verif@google.com>",
        "Date: Fri, 30 Oct 2026 04:00:00 GMT",
        "Content-Type: text/plain; charset=utf-8",
        "",
        `alice@example.com has requested to automatically forward mail to ${paired.aliasEmail}. Confirmation code: 987654321`,
      ].join("\r\n");

      await ingestEmailForInbox(env.DB, paired.inboxId, {
        raw: gmailVerifEml,
        envelopeTo: paired.aliasEmail,
      });

      // 8. Poll emails
      const pollRes = await handleFetch(
        new Request("https://worker.test/api/inboxes/me/emails", {
          headers: { Authorization: `Bearer ${paired.token}` },
        }),
        env
      );
      assert.equal(pollRes.status, 200);
      const polled = (await pollRes.json()) as {
        emails: Array<{ parseStatus: string; parsedSignal: { kind: string } | null }>;
        latestGmailVerification: { confirmationCode: string | null } | null;
      };
      assert.equal(polled.emails.length, 3);
      assert.equal(polled.latestGmailVerification?.confirmationCode, "987654321");
    } finally {
      close();
    }
  });
});
