import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { handleFetch, type Env } from "../src/index";
import { ingestEmailForInbox, resolveInboxByAlias } from "../src/ingest";
import { createInMemoryD1 } from "./mock-d1";

function createEnv(): { env: Env; close: () => void } {
  const d1 = createInMemoryD1();
  d1.applyAllMigrations();
  return {
    env: { DB: d1.db, EMAIL_DOMAIN: "uangmu.test" },
    close: () => d1.sqlite.close(),
  };
}

describe("Uangmu dumb email relay worker", () => {
  it("pairs a zero-login inbox, relays raw MIME with deduplication, enforces auth, and purges acknowledged emails", async () => {
    const { env, close } = createEnv();
    try {
      // 1. Health check reports relay mode
      const healthRes = await handleFetch(
        new Request("https://worker.test/api/health"),
        env
      );
      assert.equal(healthRes.status, 200);
      const health = (await healthRes.json()) as {
        ok: boolean;
        service: string;
        mode: string;
      };
      assert.equal(health.ok, true);
      assert.equal(health.service, "uangmu-worker");
      assert.equal(health.mode, "relay");

      // 2. Pair inbox returns ONLY { inboxId, aliasEmail, token }
      const pairRes = await handleFetch(
        new Request("https://worker.test/api/inboxes", { method: "POST" }),
        env
      );
      assert.equal(pairRes.status, 201);
      const paired = (await pairRes.json()) as Record<string, unknown>;
      assert.deepEqual(
        Object.keys(paired).sort(),
        ["aliasEmail", "inboxId", "token"]
      );
      const inboxId = paired.inboxId as string;
      const aliasEmail = paired.aliasEmail as string;
      const token = paired.token as string;
      assert.ok(aliasEmail.startsWith("receipts+"));
      assert.ok(aliasEmail.endsWith("@uangmu.test"));

      // 3. Reject missing/invalid bearer token on GET and DELETE
      const unauthGet = await handleFetch(
        new Request("https://worker.test/api/inboxes/me/emails", {
          headers: { Authorization: "Bearer wrong-token" },
        }),
        env
      );
      assert.equal(unauthGet.status, 401);

      const unauthDel = await handleFetch(
        new Request("https://worker.test/api/inboxes/me/emails", {
          method: "DELETE",
          headers: {
            Authorization: "Bearer wrong-token",
            "Content-Type": "application/json",
          },
          body: JSON.stringify({ ids: ["abc"] }),
        }),
        env
      );
      assert.equal(unauthDel.status, 401);

      // 4. Resolve alias via email routing helper
      const resolvedInbox = await resolveInboxByAlias(
        env.DB,
        aliasEmail,
        null
      );
      assert.equal(resolvedInbox?.id, inboxId);

      // 5. Ingest synthetic raw MIME email and verify dedup on duplicate Message-ID
      const firstEml = [
        "From: Synthetic Sender <sender@example.com>",
        `To: ${aliasEmail}`,
        "Subject: Synthetic Receipt #1",
        "Message-ID: <msg-1@example.com>",
        "Date: Fri, 30 Oct 2026 01:16:32 GMT",
        "Content-Type: text/html; charset=utf-8",
        "",
        "<html><body><p>Hello world receipt</p></body></html>",
      ].join("\r\n");

      const firstIngest = await ingestEmailForInbox(env.DB, inboxId, {
        raw: firstEml,
        envelopeTo: aliasEmail,
      });
      assert.equal(firstIngest.deduplicated, false);
      assert.equal(firstIngest.email.from_address, "sender@example.com");
      assert.equal(firstIngest.email.from_name, "Synthetic Sender");
      assert.equal(firstIngest.email.subject, "Synthetic Receipt #1");
      assert.ok(firstIngest.email.html_body?.includes("Hello world receipt"));

      const secondIngest = await ingestEmailForInbox(env.DB, inboxId, {
        raw: firstEml,
        envelopeTo: aliasEmail,
      });
      assert.equal(secondIngest.deduplicated, true);

      // 6. Ingest second synthetic email via HTTP endpoint
      const secondEml = [
        "From: Forwarding Service <noreply@example.org>",
        `To: ${aliasEmail}`,
        "Subject: Synthetic Message #2",
        "Message-ID: <msg-2@example.org>",
        "Date: Fri, 30 Oct 2026 04:00:00 GMT",
        "Content-Type: text/plain; charset=utf-8",
        "",
        "Plain text body for relay test",
      ].join("\r\n");

      const apiIngestRes = await handleFetch(
        new Request("https://worker.test/api/inboxes/me/ingest", {
          method: "POST",
          headers: {
            Authorization: `Bearer ${token}`,
            "Content-Type": "application/json",
          },
          body: JSON.stringify({ rawEml: secondEml }),
        }),
        env
      );
      assert.equal(apiIngestRes.status, 201);
      const apiIngestJson = (await apiIngestRes.json()) as {
        deduplicated: boolean;
        email: Record<string, unknown>;
      };
      assert.equal(apiIngestJson.deduplicated, false);
      assert.equal("parsedSignal" in apiIngestJson.email, false);
      assert.equal("parseStatus" in apiIngestJson.email, false);
      const secondId = apiIngestJson.email.id as string;

      // 7. Poll all emails & verify pure relay shape
      const pollRes = await handleFetch(
        new Request("https://worker.test/api/inboxes/me/emails", {
          headers: { Authorization: `Bearer ${token}` },
        }),
        env
      );
      assert.equal(pollRes.status, 200);
      const polled = (await pollRes.json()) as {
        emails: Array<{
          id: string;
          messageId: string;
          fromAddress: string;
          receivedAt: string;
          textBody: string | null;
          htmlBody: string | null;
        }>;
        latestGmailVerification?: unknown;
      };
      assert.equal(polled.emails.length, 2);
      assert.equal(polled.latestGmailVerification, undefined);

      // 8. Poll with ?after= cursor
      const afterRes = await handleFetch(
        new Request(
          `https://worker.test/api/inboxes/me/emails?after=${encodeURIComponent(
            polled.emails[1].receivedAt
          )}`,
          { headers: { Authorization: `Bearer ${token}` } }
        ),
        env
      );
      const afterJson = (await afterRes.json()) as { emails: unknown[] };
      assert.equal(afterJson.emails.length, 0);

      // 9. DELETE empty payload returns 400
      const badDelRes = await handleFetch(
        new Request("https://worker.test/api/inboxes/me/emails", {
          method: "DELETE",
          headers: {
            Authorization: `Bearer ${token}`,
            "Content-Type": "application/json",
          },
          body: JSON.stringify({}),
        }),
        env
      );
      assert.equal(badDelRes.status, 400);

      // 10. DELETE ack removes specified email(s)
      const delRes = await handleFetch(
        new Request("https://worker.test/api/inboxes/me/emails", {
          method: "DELETE",
          headers: {
            Authorization: `Bearer ${token}`,
            "Content-Type": "application/json",
          },
          body: JSON.stringify({ ids: [firstIngest.email.id, secondId] }),
        }),
        env
      );
      assert.equal(delRes.status, 200);
      const delJson = (await delRes.json()) as { deleted: number };
      assert.equal(delJson.deleted, 2);

      // 11. Subsequent GET returns empty queue
      const afterDelPoll = await handleFetch(
        new Request("https://worker.test/api/inboxes/me/emails", {
          headers: { Authorization: `Bearer ${token}` },
        }),
        env
      );
      const afterDelJson = (await afterDelPoll.json()) as { emails: unknown[] };
      assert.equal(afterDelJson.emails.length, 0);
    } finally {
      close();
    }
  });
});
