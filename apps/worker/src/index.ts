import {
  buildGmailFilterSearchQuery,
  buildGmailFilterXml,
  getAllRegisteredEmailSenders,
} from "@uangmu/shared";
import {
  ingestEmailForInbox,
  resolveInboxByAlias,
  sha256Hex,
  type InboxEmailRow,
  type InboxRecord,
} from "./ingest";

export interface Env {
  DB: D1Database;
  EMAIL_DOMAIN?: string;
}

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET,POST,OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type,Authorization",
};

function jsonResponse(data: unknown, status = 200): Response {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      ...CORS_HEADERS,
    },
  });
}

function randomHex(byteCount: number): string {
  const bytes = new Uint8Array(byteCount);
  crypto.getRandomValues(bytes);
  return Array.from(bytes)
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

function getBearerToken(request: Request): string | null {
  const header = request.headers.get("Authorization") ?? "";
  const match = header.match(/^Bearer\s+(.+)$/i);
  return match?.[1]?.trim() || null;
}

async function authenticateInbox(
  db: D1Database,
  request: Request
): Promise<InboxRecord | null> {
  const token = getBearerToken(request);
  if (!token) return null;
  const tokenHash = await sha256Hex(token);
  return db
    .prepare(`SELECT * FROM "inboxes" WHERE "token_hash" = ? LIMIT 1`)
    .bind(tokenHash)
    .first<InboxRecord>();
}

function serializeEmailForClient(row: InboxEmailRow) {
  return {
    id: row.id,
    messageId: row.message_id,
    fromAddress: row.from_address,
    fromName: row.from_name,
    toAddress: row.to_address,
    subject: row.subject,
    emailDate: row.email_date,
    textBody: row.text_body,
    htmlBody: row.html_body,
    receivedAt: row.received_at,
    isGmailVerification: row.is_gmail_verification === 1,
    verificationCode: row.verification_code,
    verificationUrl: row.verification_url,
    parsedHandlerId: row.parsed_handler_id,
    parseStatus: row.parse_status,
    parseError: row.parse_error,
    parsedSignal: row.parsed_signal_json
      ? JSON.parse(row.parsed_signal_json)
      : null,
  };
}

export async function handleFetch(request: Request, env: Env): Promise<Response> {
  if (request.method === "OPTIONS") {
    return new Response(null, { status: 204, headers: CORS_HEADERS });
  }

  const url = new URL(request.url);
  const { pathname } = url;

  if (request.method === "GET" && pathname === "/api/health") {
    return jsonResponse({ ok: true, service: "uangmu-worker" });
  }

  if (request.method === "POST" && pathname === "/api/inboxes") {
    const domain = (env.EMAIL_DOMAIN || "uangmu.local").trim().toLowerCase();
    const inboxId = crypto.randomUUID();
    const aliasSuffix = randomHex(4);
    const aliasLocal = `receipts+${aliasSuffix}`;
    const aliasEmail = `${aliasLocal}@${domain}`;
    const token = randomHex(32);
    const tokenHash = await sha256Hex(token);
    const now = new Date().toISOString();

    await env.DB.prepare(
      `INSERT INTO "inboxes" ("id", "alias_local", "alias_email", "token_hash", "created_at")
       VALUES (?, ?, ?, ?, ?)`
    )
      .bind(inboxId, aliasLocal, aliasEmail, tokenHash, now)
      .run();

    const senderAddresses = getAllRegisteredEmailSenders();
    const gmailFilterQuery = buildGmailFilterSearchQuery(senderAddresses);
    const gmailFilterXml = buildGmailFilterXml({
      senderAddresses,
      forwardTo: aliasEmail,
      updatedAt: now,
    });

    return jsonResponse(
      {
        inboxId,
        aliasEmail,
        token,
        senderAddresses,
        gmailFilterQuery,
        gmailFilterXml,
      },
      201
    );
  }

  if (request.method === "GET" && pathname === "/api/inboxes/me/emails") {
    const inbox = await authenticateInbox(env.DB, request);
    if (!inbox) {
      return jsonResponse({ error: "Token inbox tidak valid" }, 401);
    }

    const after = url.searchParams.get("after")?.trim() || null;
    const rawLimit = Number.parseInt(url.searchParams.get("limit") ?? "100", 10);
    const limit = Number.isFinite(rawLimit)
      ? Math.max(1, Math.min(200, rawLimit))
      : 100;

    const query = after
      ? env.DB.prepare(
          `SELECT * FROM "inbox_emails"
           WHERE "inbox_id" = ? AND "received_at" > ?
           ORDER BY "received_at" ASC
           LIMIT ?`
        ).bind(inbox.id, after, limit)
      : env.DB.prepare(
          `SELECT * FROM "inbox_emails"
           WHERE "inbox_id" = ?
           ORDER BY "received_at" ASC
           LIMIT ?`
        ).bind(inbox.id, limit);

    const { results } = await query.all<InboxEmailRow>();
    const rows = results ?? [];

    const latestVerificationRow = await env.DB.prepare(
      `SELECT "verification_code", "verification_url", "received_at"
       FROM "inbox_emails"
       WHERE "inbox_id" = ? AND "is_gmail_verification" = 1
       ORDER BY "received_at" DESC
       LIMIT 1`
    )
      .bind(inbox.id)
      .first<{
        verification_code: string | null;
        verification_url: string | null;
        received_at: string;
      }>();

    const serverTime = new Date().toISOString();
    await env.DB.prepare(
      `UPDATE "inboxes" SET "last_polled_at" = ? WHERE "id" = ?`
    )
      .bind(serverTime, inbox.id)
      .run();

    return jsonResponse({
      inboxId: inbox.id,
      aliasEmail: inbox.alias_email,
      emails: rows.map(serializeEmailForClient),
      latestGmailVerification: latestVerificationRow
        ? {
            confirmationCode: latestVerificationRow.verification_code,
            confirmationUrl: latestVerificationRow.verification_url,
            receivedAt: latestVerificationRow.received_at,
          }
        : null,
      serverTime,
    });
  }

  if (request.method === "POST" && pathname === "/api/inboxes/me/ingest") {
    const inbox = await authenticateInbox(env.DB, request);
    if (!inbox) {
      return jsonResponse({ error: "Token inbox tidak valid" }, 401);
    }

    const contentType = request.headers.get("Content-Type") ?? "";
    let rawEml = "";
    if (contentType.includes("application/json")) {
      const body = (await request.json()) as { rawEml?: string };
      rawEml = body.rawEml ?? "";
    } else {
      rawEml = await request.text();
    }

    if (!rawEml.trim()) {
      return jsonResponse({ error: "rawEml wajib diisi" }, 400);
    }

    const result = await ingestEmailForInbox(env.DB, inbox.id, {
      raw: rawEml,
      envelopeTo: inbox.alias_email,
    });

    return jsonResponse(
      {
        deduplicated: result.deduplicated,
        email: serializeEmailForClient(result.email),
      },
      result.deduplicated ? 200 : 201
    );
  }

  return jsonResponse({ error: "Endpoint tidak ditemukan" }, 404);
}

export default {
  async fetch(
    request: Request,
    env: Env,
    _ctx: ExecutionContext
  ): Promise<Response> {
    return handleFetch(request, env);
  },

  async email(
    message: ForwardableEmailMessage,
    env: Env,
    _ctx: ExecutionContext
  ): Promise<void> {
    const toHeader = message.headers.get("to") ?? message.headers.get("To");
    const inbox = await resolveInboxByAlias(env.DB, message.to, toHeader);
    if (!inbox) {
      console.log("[uangmu-worker] Unmatched email alias", { to: message.to });
      return;
    }

    const headerMessageId =
      message.headers.get("message-id") ?? message.headers.get("Message-ID");

    const result = await ingestEmailForInbox(env.DB, inbox.id, {
      raw: message.raw,
      envelopeFrom: message.from,
      envelopeTo: message.to,
      headerMessageId,
    });

    console.log(
      `[uangmu-worker] ${result.deduplicated ? "Deduplicated" : "Stored"} email`,
      {
        inboxId: inbox.id,
        emailId: result.email.id,
        parseStatus: result.email.parse_status,
        handlerId: result.email.parsed_handler_id,
      }
    );
  },
};
