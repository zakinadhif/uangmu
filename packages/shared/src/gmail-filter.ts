import { decodeHtmlEntities, stripHtmlTags } from "./idr";

export const GMAIL_FORWARDING_NOREPLY = "forwarding-noreply@google.com";

export interface GmailForwardingVerificationInfo {
  requestingEmail: string | null;
  destinationEmail: string | null;
  confirmationCode: string | null;
  confirmationUrl: string | null;
}

export function isGmailForwardingVerificationEmail(input: {
  fromAddress?: string | null;
  envelopeFrom?: string | null;
  subject?: string | null;
}): boolean {
  const from = (input.fromAddress ?? "").trim().toLowerCase();
  const envFrom = (input.envelopeFrom ?? "").trim().toLowerCase();
  return (
    from.includes(GMAIL_FORWARDING_NOREPLY) ||
    envFrom.includes(GMAIL_FORWARDING_NOREPLY)
  );
}

/**
 * Extracts the requesting Gmail address, destination inbox, confirmation code, and confirmation URL
 * from a Gmail Forwarding Verification email (`from: forwarding-noreply@google.com`).
 */
export function extractGmailForwardingVerification(input: {
  fromAddress?: string | null;
  envelopeFrom?: string | null;
  toAddress?: string | null;
  subject?: string | null;
  textBody?: string | null;
  htmlBody?: string | null;
}): GmailForwardingVerificationInfo | null {
  if (!isGmailForwardingVerificationEmail(input)) {
    return null;
  }

  const subject = input.subject ?? "";
  const textBody = input.textBody ?? "";
  const htmlBody = input.htmlBody ?? "";
  const strippedHtml = htmlBody ? stripHtmlTags(htmlBody) : "";
  const combinedText = `${subject}\n${textBody}\n${strippedHtml}`;

  const explicitRequesterPatterns = [
    /(?:Menerima Email dari|Receive Mail from)\s+([a-zA-Z0-9._%+=-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,})/i,
    /([a-zA-Z0-9._%+=-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,})\s+(?:telah meminta untuk meneruskan|has requested to automatically forward)/i,
    /(?:Untuk mengizinkan|To allow)\s+([a-zA-Z0-9._%+=-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,})/i,
  ];

  let requestingEmail: string | null = null;
  for (const pattern of explicitRequesterPatterns) {
    const match = combinedText.match(pattern);
    if (match?.[1]) {
      requestingEmail = match[1].trim().toLowerCase();
      break;
    }
  }

  const toAddressClean =
    (input.toAddress ?? "")
      .match(/[a-zA-Z0-9._%+=-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}/)?.[0]
      ?.toLowerCase() ?? null;

  if (!requestingEmail) {
    const allMatches =
      combinedText.match(/[a-zA-Z0-9._%+=-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}/g) ??
      [];
    for (const rawAddr of allMatches) {
      const addr = rawAddr.toLowerCase();
      if (
        addr === GMAIL_FORWARDING_NOREPLY ||
        addr.endsWith("@google.com") ||
        addr === toAddressClean ||
        addr.startsWith("receipts@") ||
        addr.startsWith("ingest@") ||
        addr.startsWith("receipts+") ||
        addr.startsWith("ingest+") ||
        addr.endsWith("@uangmu.test") ||
        addr === "user@example.com"
      ) {
        continue;
      }
      requestingEmail = addr;
      break;
    }
  }

  const destMatch = combinedText.match(
    /(?:ke alamat email Anda|to your email address)\s+([a-zA-Z0-9._%+=-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,})/i
  );
  const destinationEmail =
    destMatch?.[1]?.toLowerCase() ?? toAddressClean ?? null;

  const subjectCodeMatch = subject.match(/\(#\s*(\d{6,12})\s*\)/);
  const bodyCodeMatch = combinedText.match(
    /(?:Confirmation code|Kode konfirmasi|Kode verifikasi)\s*:\s*(\d{6,12})/i
  );
  const confirmationCode =
    bodyCodeMatch?.[1] ?? subjectCodeMatch?.[1] ?? null;

  const rawCombinedForUrl = `${textBody}\n${decodeHtmlEntities(htmlBody)}`;
  const urlMatch = rawCombinedForUrl.match(
    /https:\/\/(?:[a-z0-9-]+\.)*google\.com\/mail\/vf-[^\s"'<>]+/i
  );
  const confirmationUrl = urlMatch?.[0]
    ? urlMatch[0].replace(/[.,;)>]+$/, "")
    : null;

  return {
    requestingEmail,
    destinationEmail,
    confirmationCode,
    confirmationUrl,
  };
}

export function formatGmailForwardingStatusMessage(
  info: GmailForwardingVerificationInfo
): string {
  const parts = ["Verifikasi penerusan Gmail"];
  if (info.requestingEmail) {
    parts.push(`untuk ${info.requestingEmail}`);
  }
  if (info.confirmationCode) {
    parts.push(`(Kode: ${info.confirmationCode})`);
  }
  return parts.join(" ");
}

function escapeXmlAttribute(value: string): string {
  return value
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&apos;");
}

export function normalizeGmailFilterSenders(
  senderAddresses: readonly string[]
): string[] {
  const seen = new Set<string>();
  const result: string[] = [];

  for (const raw of senderAddresses) {
    for (const part of raw.split(/[\s,;]+/)) {
      const cleaned = part.trim().toLowerCase();
      if (!cleaned || cleaned === "or") continue;
      if (seen.has(cleaned)) continue;
      seen.add(cleaned);
      result.push(cleaned);
    }
  }

  return result;
}

export function buildGmailFilterFromValue(
  senderAddresses: readonly string[]
): string {
  return normalizeGmailFilterSenders(senderAddresses).join(" OR ");
}

export function buildGmailFilterSearchQuery(
  senderAddresses: readonly string[]
): string {
  const fromValue = buildGmailFilterFromValue(senderAddresses);
  return fromValue ? `from:(${fromValue})` : "";
}

export interface BuildGmailFilterXmlOptions {
  senderAddresses: readonly string[];
  forwardTo: string;
  shouldNeverSpam?: boolean;
  shouldAlwaysMarkAsImportant?: boolean;
  updatedAt?: string;
}

export function buildGmailFilterXml(
  options: BuildGmailFilterXmlOptions
): string {
  const fromValue = buildGmailFilterFromValue(options.senderAddresses);
  if (!fromValue) {
    throw new Error(
      "Cannot build Gmail filter XML: at least one sender address is required."
    );
  }

  const forwardTo = options.forwardTo.trim().toLowerCase();
  if (!forwardTo) {
    throw new Error(
      "Cannot build Gmail filter XML: forwardTo address is required."
    );
  }

  const shouldNeverSpam = options.shouldNeverSpam ?? true;
  const shouldAlwaysMarkAsImportant =
    options.shouldAlwaysMarkAsImportant ?? false;
  const updatedAt = options.updatedAt ?? new Date().toISOString();

  const properties = [
    `    <apps:property name="from" value="${escapeXmlAttribute(fromValue)}"/>`,
    `    <apps:property name="forwardTo" value="${escapeXmlAttribute(forwardTo)}"/>`,
  ];

  if (shouldNeverSpam) {
    properties.push(`    <apps:property name="shouldNeverSpam" value="true"/>`);
  }
  if (shouldAlwaysMarkAsImportant) {
    properties.push(
      `    <apps:property name="shouldAlwaysMarkAsImportant" value="true"/>`
    );
  }

  return [
    `<?xml version="1.0" encoding="UTF-8"?>`,
    `<feed xmlns="http://www.w3.org/2005/Atom" xmlns:apps="http://schemas.google.com/apps/2006">`,
    `  <title>Uangmu Receipt Auto-Forwarding Filter</title>`,
    `  <updated>${escapeXmlAttribute(updatedAt)}</updated>`,
    `  <entry>`,
    `    <category term="filter"></category>`,
    `    <title>Uangmu Receipt Auto-Forwarding</title>`,
    `    <content></content>`,
    ...properties,
    `  </entry>`,
    `</feed>`,
    ``,
  ].join("\n");
}
