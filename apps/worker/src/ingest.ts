import PostalMime from "postal-mime";
import {
  extractGmailForwardingVerification,
  findHandlerForEmail,
  formatGmailForwardingStatusMessage,
  type ParsedSignal,
  type RawEmailInput,
} from "@uangmu/shared";

export interface InboxRecord {
  id: string;
  alias_local: string;
  alias_email: string;
  token_hash: string;
  created_at: string;
  last_polled_at: string | null;
}

export interface InboxEmailRow {
  id: string;
  inbox_id: string;
  message_id: string;
  from_address: string;
  from_name: string | null;
  to_address: string;
  subject: string | null;
  email_date: string | null;
  text_body: string | null;
  html_body: string | null;
  raw_eml: string;
  received_at: string;
  is_gmail_verification: number;
  verification_code: string | null;
  verification_url: string | null;
  parsed_handler_id: string | null;
  parsed_signal_json: string | null;
  parse_status: string;
  parse_error: string | null;
}

export interface IngestEmailForInboxInput {
  raw: ReadableStream<Uint8Array> | ArrayBuffer | Uint8Array | string;
  envelopeFrom?: string | null;
  envelopeTo?: string | null;
  headerMessageId?: string | null;
}

export interface IngestEmailForInboxResult {
  deduplicated: boolean;
  email: InboxEmailRow;
  parsedSignal: ParsedSignal | null;
}

export async function sha256Hex(input: string | Uint8Array): Promise<string> {
  const bytes =
    typeof input === "string" ? new TextEncoder().encode(input) : input;
  const copy = new Uint8Array(bytes.byteLength);
  copy.set(bytes);
  const digest = await crypto.subtle.digest("SHA-256", copy.buffer);
  return Array.from(new Uint8Array(digest))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

async function rawToUint8Array(
  raw: ReadableStream<Uint8Array> | ArrayBuffer | Uint8Array | string
): Promise<Uint8Array> {
  if (typeof raw === "string") {
    return new TextEncoder().encode(raw);
  }
  if (raw instanceof Uint8Array) {
    return raw;
  }
  if (raw instanceof ArrayBuffer) {
    return new Uint8Array(raw);
  }
  const response = new Response(raw);
  return new Uint8Array(await response.arrayBuffer());
}

function extractEmailAddresses(raw: string | null | undefined): string[] {
  if (!raw) return [];
  const matches = raw.match(
    /[a-zA-Z0-9._%+=-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}/g
  );
  if (!matches) return [];
  return Array.from(new Set(matches.map((m) => m.toLowerCase())));
}

export async function resolveInboxByAlias(
  db: D1Database,
  envelopeTo: string | null | undefined,
  toHeader: string | null | undefined
): Promise<InboxRecord | null> {
  const candidates = Array.from(
    new Set([
      ...extractEmailAddresses(envelopeTo),
      ...extractEmailAddresses(toHeader),
    ])
  );

  for (const addr of candidates) {
    const byEmail = await db
      .prepare(
        `SELECT * FROM "inboxes" WHERE LOWER("alias_email") = ? LIMIT 1`
      )
      .bind(addr)
      .first<InboxRecord>();
    if (byEmail) return byEmail;

    const localPart = addr.split("@")[0] ?? "";
    if (localPart) {
      const byLocal = await db
        .prepare(
          `SELECT * FROM "inboxes" WHERE LOWER("alias_local") = ? LIMIT 1`
        )
        .bind(localPart)
        .first<InboxRecord>();
      if (byLocal) return byLocal;
    }
  }

  return null;
}

export async function ingestEmailForInbox(
  db: D1Database,
  inboxId: string,
  input: IngestEmailForInboxInput
): Promise<IngestEmailForInboxResult> {
  const rawBytes = await rawToUint8Array(input.raw);
  const rawEml = new TextDecoder().decode(rawBytes);
  const parsedMime = await PostalMime.parse(rawBytes);

  const fallbackHash = await sha256Hex(rawBytes);
  const messageId =
    input.headerMessageId?.trim() ||
    parsedMime.messageId?.trim() ||
    `<sha256-${fallbackHash.slice(0, 32)}@uangmu.local>`;

  const existing = await db
    .prepare(
      `SELECT * FROM "inbox_emails" WHERE "inbox_id" = ? AND "message_id" = ? LIMIT 1`
    )
    .bind(inboxId, messageId)
    .first<InboxEmailRow>();

  if (existing) {
    let parsedSignal: ParsedSignal | null = null;
    if (existing.parsed_signal_json) {
      try {
        parsedSignal = JSON.parse(existing.parsed_signal_json) as ParsedSignal;
      } catch {
        parsedSignal = null;
      }
    }
    return { deduplicated: true, email: existing, parsedSignal };
  }

  const fromAddress = (
    parsedMime.from?.address ??
    input.envelopeFrom ??
    ""
  )
    .trim()
    .toLowerCase();
  const fromName = parsedMime.from?.name?.trim() || null;
  const toAddress = (
    parsedMime.to?.map((t) => t.address).filter(Boolean).join(", ") ||
    input.envelopeTo ||
    ""
  ).trim();
  const subject = parsedMime.subject?.trim() || null;
  const emailDate = parsedMime.date ?? null;
  const textBody = parsedMime.text ?? null;
  const htmlBody = parsedMime.html ?? null;
  const receivedAt = new Date().toISOString();
  const id = crypto.randomUUID();

  const verification = extractGmailForwardingVerification({
    fromAddress,
    envelopeFrom: input.envelopeFrom,
    toAddress,
    subject,
    textBody,
    htmlBody,
  });

  let isGmailVerification = 0;
  let verificationCode: string | null = null;
  let verificationUrl: string | null = null;
  let parsedHandlerId: string | null = null;
  let parsedSignal: ParsedSignal | null = null;
  let parseStatus = "unparsed";
  let parseError: string | null = null;

  if (verification) {
    isGmailVerification = 1;
    verificationCode = verification.confirmationCode;
    verificationUrl = verification.confirmationUrl;
    parsedHandlerId = "gmail_forwarding";
    parseStatus = "ignored";
    parseError = formatGmailForwardingStatusMessage(verification);
  } else {
    const emailInput: RawEmailInput = {
      id,
      messageId,
      fromAddress,
      fromName,
      toAddress,
      subject,
      emailDate,
      textBody,
      htmlBody,
      receivedAt,
    };
    const handler = findHandlerForEmail(emailInput);
    if (!handler) {
      parseStatus = "unparsed";
      parseError = `Belum ada handler untuk pengirim "${fromAddress || "unknown"}"`;
    } else {
      parsedHandlerId = handler.id;
      const outcome = handler.parseEmail(emailInput);
      if (outcome.status === "parsed") {
        parseStatus = "parsed";
        parsedSignal = outcome.signal;
      } else if (outcome.status === "ignored") {
        parseStatus = "ignored";
        parseError = outcome.reason;
      } else {
        parseStatus = "unparsed";
        parseError = outcome.reason;
      }
    }
  }

  await db
    .prepare(
      `INSERT INTO "inbox_emails" (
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
        "received_at",
        "is_gmail_verification",
        "verification_code",
        "verification_url",
        "parsed_handler_id",
        "parsed_signal_json",
        "parse_status",
        "parse_error"
      ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`
    )
    .bind(
      id,
      inboxId,
      messageId,
      fromAddress,
      fromName,
      toAddress,
      subject,
      emailDate,
      textBody,
      htmlBody,
      rawEml,
      receivedAt,
      isGmailVerification,
      verificationCode,
      verificationUrl,
      parsedHandlerId,
      parsedSignal ? JSON.stringify(parsedSignal) : null,
      parseStatus,
      parseError
    )
    .run();

  const stored = await db
    .prepare(`SELECT * FROM "inbox_emails" WHERE "id" = ? LIMIT 1`)
    .bind(id)
    .first<InboxEmailRow>();

  return {
    deduplicated: false,
    email: stored!,
    parsedSignal,
  };
}
