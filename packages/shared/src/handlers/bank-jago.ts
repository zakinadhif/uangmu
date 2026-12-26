import {
  matchesSenderOrForwarded,
  normalizePersonName,
  parseEmailHeaderDate,
  parseIdrAmountString,
  parseWibDateTime,
  stripHtmlTags,
} from "../idr";
import type {
  HandlerParseResult,
  RawEmailInput,
  RawNotificationInput,
  SpendHandler,
  TransactionKind,
} from "../types";

const JAGO_SENDER = "noreply@jago.com";
const JAGO_PACKAGES = [
  "com.jago.digitalBanking",
  "com.jago.digitalBanking.syariah",
] as const;

const EWALLET_OR_POCKET_PATTERN =
  /\b(?:gopay|go-pay|ovo|dana|shopeepay|shopee\s*pay|linkaja|isaku|top\s*up|top-up|isi\s+saldo|pocket|kantong|tabungan)\b/i;

const NON_TX_NOTIFICATION_PATTERN =
  /\b(?:otp|kode\s+verifikasi|verification\s+code|login|masuk\s+dari\s+perangkat|perangkat\s+baru|new\s+device|pin\s+(?:berubah|diubah|changed)|password|kata\s+sandi|promo|cashback\s+hingga|diskon\s+hingga|undang\s+teman|invite\s+friends|bunga|interest\s+rate)\b/i;

function extractJagoGreetingName(html: string, text: string): string | null {
  const combined = `${stripHtmlTags(html)}\n${text}`;
  const m = combined.match(
    /\b(?:Assalamu['’]?alaikum|Hello|Hi|Halo|Dear|Yth\.?)\s+([A-Za-z][A-Za-z0-9 .'-]{1,60}?)\s*,/i
  );
  return m?.[1]?.trim() ?? null;
}

function parseJagoTransactionDate(rawDate: string | undefined): Date | null {
  if (!rawDate) return null;
  const m = rawDate.match(
    /\b(\d{1,2})\s+([A-Za-z]+)\s+(\d{4})(?:[,\s]+(\d{1,2})[:.](\d{2}))?/
  );
  if (!m) return null;

  const day = Number.parseInt(m[1], 10);
  const year = Number.parseInt(m[3], 10);
  const hours = m[4] ? Number.parseInt(m[4], 10) : 12;
  const minutes = m[5] ? Number.parseInt(m[5], 10) : 0;

  return parseWibDateTime(year, m[2], day, hours, minutes, 0);
}

function extractJagoSummaryRows(html: string): Map<string, string[]> {
  const rows = new Map<string, string[]>();
  const trMatches = html.matchAll(
    /<tr\b[^>]*>((?:(?!<tr\b)[\s\S])*?)<\/tr>/gi
  );

  for (const trMatch of trMatches) {
    const rowHtml = trMatch[1];
    const titleMatch = rowHtml.match(
      /<p[^>]*class=["'][^"']*transfer-table-title[^"']*["'][^>]*>([\s\S]*?)<\/p>/i
    );
    if (!titleMatch) continue;

    const key = stripHtmlTags(titleMatch[1]).toLowerCase();
    const contents = Array.from(
      rowHtml.matchAll(
        /<p[^>]*class=["'][^"']*transfer-table-content[^"']*["'][^>]*>([\s\S]*?)<\/p>/gi
      )
    )
      .map((m) => stripHtmlTags(m[1]))
      .filter(Boolean);

    if (key && contents.length > 0) {
      rows.set(key, contents);
    }
  }

  return rows;
}

function getSummaryValue(
  rows: Map<string, string[]>,
  keys: readonly string[]
): string[] | undefined {
  for (const k of keys) {
    const hit = rows.get(k);
    if (hit && hit.length > 0) return hit;
  }
  return undefined;
}

function resolveEmailTimestamp(email: RawEmailInput): string {
  const parsed = parseEmailHeaderDate(email.emailDate);
  if (parsed) return parsed.toISOString();
  const recv = parseEmailHeaderDate(email.receivedAt);
  if (recv) return recv.toISOString();
  return new Date().toISOString();
}

function cleanMerchantText(raw: string): string {
  return raw
    .replace(/\s+(?:dari|from|via|melalui)\s+(?:kantong|pocket).*$/i, "")
    .replace(/\s+(?:pukul|at|on|pada)\s+\d{1,2}[:.]\d{2}.*$/i, "")
    .replace(/\s*\.\s*$/, "")
    .replace(/\s+/g, " ")
    .trim();
}

function extractFirstRpAmount(text: string): number {
  const m = text.match(/(?:Rp|IDR)\.?\s*([\d.,]+)/i);
  if (!m) return NaN;
  return parseIdrAmountString(m[1]);
}

function buildEmailRawPayload(email: RawEmailInput): string {
  const body = (email.textBody?.trim() || stripHtmlTags(email.htmlBody ?? "")).slice(
    0,
    1800
  );
  return JSON.stringify(
    {
      from: email.fromAddress,
      subject: email.subject ?? "",
      date: email.emailDate ?? email.receivedAt,
      snippet: body,
    },
    null,
    2
  );
}

function parseJagoEmail(email: RawEmailInput): HandlerParseResult {
  const html = email.htmlBody ?? "";
  const text = email.textBody ?? "";

  if (!html.trim() && !text.trim()) {
    return {
      status: "unparsed",
      reason: "Email Bank Jago tidak memiliki isi teks maupun HTML",
    };
  }

  const accountHolderName = extractJagoGreetingName(html, text);
  const holderNorm = normalizePersonName(accountHolderName);
  const rawPayload = buildEmailRawPayload(email);

  // 1. Structured Transaction Summary table (EN & ID)
  const summaryRows = extractJagoSummaryRows(html);
  if (summaryRows.size > 0) {
    const status = getSummaryValue(summaryRows, [
      "transaction status",
      "status transaksi",
      "status",
    ])?.[0];
    if (
      status &&
      !["successful", "success", "berhasil", "sukses"].includes(
        status.trim().toLowerCase()
      )
    ) {
      return {
        status: "ignored",
        reason: `Status transaksi "${status}" (bukan transaksi berhasil)`,
      };
    }

    const rawAmount =
      getSummaryValue(summaryRows, ["amount", "jumlah", "nominal"])?.[0] ?? "";
    const amount = extractFirstRpAmount(rawAmount);
    if (!Number.isFinite(amount) || amount <= 0) {
      return {
        status: "unparsed",
        reason: `Gagal membaca nominal dari "${rawAmount}"`,
      };
    }

    const toLines =
      getSummaryValue(summaryRows, ["to", "ke", "penerima", "merchant"]) ?? [];
    const merchant = toLines[0]?.trim();
    if (!merchant) {
      return {
        status: "unparsed",
        reason: "Gagal membaca nama merchant/penerima dari tabel transaksi",
      };
    }

    const fromPocket =
      getSummaryValue(summaryRows, ["from", "dari"])?.[0]?.trim() ?? null;
    const externalTxId =
      getSummaryValue(summaryRows, [
        "transaction id",
        "id transaksi",
        "reference",
        "no. referensi",
        "terminal id",
      ])?.[0]?.trim() ?? null;

    const merchantNorm = normalizePersonName(merchant);
    const isSelfRecipient =
      holderNorm.length >= 3 && merchantNorm === holderNorm;
    const isEwalletOrPocketTopup = EWALLET_OR_POCKET_PATTERN.test(merchant);
    const kind: TransactionKind =
      isSelfRecipient || isEwalletOrPocketTopup ? "transfer" : "expense";

    const rawDate = getSummaryValue(summaryRows, [
      "transaction date",
      "tanggal transaksi",
      "tanggal",
    ])?.[0];
    const txDate = parseJagoTransactionDate(rawDate);
    const occurredAt = txDate
      ? txDate.toISOString()
      : resolveEmailTimestamp(email);

    return {
      status: "parsed",
      signal: {
        handlerId: "bank-jago",
        channel: "email",
        amount,
        currency: "IDR",
        direction: "out",
        kind,
        merchant,
        occurredAt,
        externalTxId,
        sourcePocket: fromPocket,
        rawSummary: email.subject?.trim() || `Pembayaran ke ${merchant}`,
        rawPayload,
      },
    };
  }

  const combinedText = `${stripHtmlTags(html)}\n${text}`;

  // 2. Pocket-to-Pocket transfer (EN & ID)
  const paramSpans = Array.from(
    html.matchAll(
      /<span[^>]*class=["'][^"']*param[^"']*["'][^>]*>([\s\S]*?)<\/span>/gi
    )
  )
    .map((m) => stripHtmlTags(m[1]))
    .filter(Boolean);

  const movedEnMatch = combinedText.match(
    /(?:Rp|IDR)\.?\s*([\d.,]+)\s+has\s+been\s+moved\s+from\s+your\s+(.+?)\s+Pocket\s+to\s+your\s+(.+?)\s+Pocket/i
  );
  const movedIdMatch = combinedText.match(
    /(?:Rp|IDR)\.?\s*([\d.,]+)\s+(?:telah|berhasil)\s+dipindahkan\s+dari\s+(?:Kantong\s+)?(.+?)\s+ke\s+(?:Kantong\s+)?(.+?)(?:\.|Anda|Kamu|$)/i
  );
  const movedMatch = movedEnMatch ?? movedIdMatch;
  if (movedMatch) {
    const amount = parseIdrAmountString(movedMatch[1]);
    if (!Number.isFinite(amount) || amount <= 0) {
      return {
        status: "unparsed",
        reason: "Nominal pindah kantong Bank Jago tidak valid",
      };
    }
    const fromPocket =
      paramSpans.length >= 2 ? paramSpans[0] : movedMatch[2].trim();
    const toPocket =
      paramSpans.length >= 2 ? paramSpans[1] : movedMatch[3].trim();

    return {
      status: "parsed",
      signal: {
        handlerId: "bank-jago",
        channel: "email",
        amount,
        currency: "IDR",
        direction: "out",
        kind: "transfer",
        merchant: `${fromPocket} → ${toPocket}`,
        occurredAt: resolveEmailTimestamp(email),
        sourcePocket: fromPocket,
        destinationPocket: toPocket,
        rawSummary: email.subject?.trim() || `Pindah kantong ${fromPocket} → ${toPocket}`,
        rawPayload,
      },
    };
  }

  // 3. Incoming Transfer (EN & ID)
  const receivedEnMatch = combinedText.match(
    /has\s+received\s+(?:Rp|IDR)\.?\s*([\d.,]+)\s+from\s+(?:a\s+|an\s+)?(.+?)(?:\s+account)?(?:\.|You\s+can|$)/i
  );
  const receivedIdMatch = combinedText.match(
    /(?:telah|berhasil)\s+menerima\s+(?:Rp|IDR)\.?\s*([\d.,]+)\s+dari\s+(?:akun\s+)?(.+?)(?:\.|Kamu\s+bisa|Anda\s+dapat|$)/i
  );
  const receivedMatch = receivedEnMatch ?? receivedIdMatch;
  if (receivedMatch) {
    const amount = parseIdrAmountString(receivedMatch[1]);
    if (!Number.isFinite(amount) || amount <= 0) {
      return {
        status: "unparsed",
        reason: "Nominal uang masuk Bank Jago tidak valid",
      };
    }
    const subjectSenderMatch = (email.subject ?? "").match(
      /(?:received\s+some\s+money\s+from|menerima\s+(?:sejumlah\s+)?(?:uang|dana)\s+dari)\s+(.+)$/i
    );
    const merchant = (subjectSenderMatch?.[1] ?? receivedMatch[2]).trim();
    const senderNorm = normalizePersonName(merchant);
    const isSelfSender = holderNorm.length >= 3 && senderNorm === holderNorm;
    const kind: TransactionKind = isSelfSender ? "transfer" : "income";

    return {
      status: "parsed",
      signal: {
        handlerId: "bank-jago",
        channel: "email",
        amount,
        currency: "IDR",
        direction: "in",
        kind,
        merchant,
        occurredAt: resolveEmailTimestamp(email),
        rawSummary: email.subject?.trim() || `Uang masuk dari ${merchant}`,
        rawPayload,
      },
    };
  }

  return {
    status: "unparsed",
    reason: "Format email Bank Jago tidak dikenali",
  };
}

function parseJagoNotification(notif: RawNotificationInput): HandlerParseResult {
  const title = (notif.title ?? "").trim();
  const body = (notif.bigText?.trim() || notif.text?.trim() || "").trim();
  const combined = `${title}\n${body}`.trim();
  const rawPayload = JSON.stringify(
    {
      packageName: notif.packageName,
      title,
      text: notif.text,
      bigText: notif.bigText ?? null,
      subText: notif.subText ?? null,
      postedAt: notif.postedAt,
    },
    null,
    2
  );

  if (!combined) {
    return { status: "ignored", reason: "Notifikasi kosong" };
  }

  const amount = extractFirstRpAmount(combined);
  if (!Number.isFinite(amount) || amount <= 0) {
    if (NON_TX_NOTIFICATION_PATTERN.test(combined)) {
      return {
        status: "ignored",
        reason: "Notifikasi non-transaksi (keamanan/promo/info)",
      };
    }
    return {
      status: "ignored",
      reason: "Tidak ada nominal rupiah pada notifikasi Bank Jago",
    };
  }

  const lower = combined.toLowerCase();

  // Check failed notification
  if (/\b(?:gagal|failed|ditolak|declined|dibatalkan|cancelled)\b/i.test(lower)) {
    return {
      status: "ignored",
      reason: "Notifikasi transaksi gagal/dibatalkan",
    };
  }

  // 1. Pocket-to-pocket transfer (EN & ID)
  const pocketMoveEn = combined.match(
    /(?:(?:moved|transferred)\s+(?:Rp|IDR)\.?\s*[\d.,]+|(?:Rp|IDR)\.?\s*[\d.,]+\s+(?:has\s+been\s+|was\s+)?(?:moved|transferred))\s+from\s+(?:your\s+)?(.+?)\s+(?:Pocket\s+)?to\s+(?:your\s+)?(.+?)(?:\s+Pocket)?(?:\.|$)/i
  );
  const pocketMoveId = combined.match(
    /(?:(?:memindahkan|dipindahkan|pindah)\s+(?:Rp|IDR)\.?\s*[\d.,]+|(?:Rp|IDR)\.?\s*[\d.,]+\s+(?:telah\s+|berhasil\s+)?(?:dipindahkan|berpindah|pindah))\s+dari\s+(?:Kantong\s+)?(.+?)\s+ke\s+(?:Kantong\s+)?(.+?)(?:\.|$)/i
  );
  const pocketMoveMatch = pocketMoveEn ?? pocketMoveId;
  if (
    pocketMoveMatch ||
    /\b(?:money\s+moved\s+between|pindah\s+kantong|antar\s+kantong|moved\s+to\s+.+\s+pocket|dipindahkan\s+ke\s+kantong)\b/i.test(
      lower
    )
  ) {
    const fromPocket = pocketMoveMatch?.[1]
      ? cleanMerchantText(pocketMoveMatch[1])
      : null;
    const toPocket = pocketMoveMatch?.[2]
      ? cleanMerchantText(pocketMoveMatch[2])
      : null;
    const merchant =
      fromPocket && toPocket
        ? `${fromPocket} → ${toPocket}`
        : title || "Pindah Kantong Jago";

    return {
      status: "parsed",
      signal: {
        handlerId: "bank-jago",
        channel: "android_notification",
        amount,
        currency: "IDR",
        direction: "out",
        kind: "transfer",
        merchant,
        occurredAt: notif.postedAt,
        sourcePocket: fromPocket,
        destinationPocket: toPocket,
        rawSummary: `${title}${body ? ` — ${body}` : ""}`.slice(0, 140),
        rawPayload,
      },
    };
  }

  // 2. Incoming transfer / money received (EN & ID)
  if (
    /\b(?:received|uang\s+masuk|menerima|dana\s+masuk|added\s+to|ditambahkan\s+ke|refund|cashback\s+masuk)\b/i.test(
      lower
    )
  ) {
    const fromMatch =
      combined.match(/(?:from|dari)\s+(?:a\s+|an\s+|akun\s+)?([^\n.!]+?)(?:\s+(?:to|ke|account)\b|[.!]|$)/i) ??
      null;
    const merchant = fromMatch?.[1]
      ? cleanMerchantText(fromMatch[1])
      : "Transfer Masuk";

    return {
      status: "parsed",
      signal: {
        handlerId: "bank-jago",
        channel: "android_notification",
        amount,
        currency: "IDR",
        direction: "in",
        kind: "income",
        merchant,
        occurredAt: notif.postedAt,
        rawSummary: `${title}${body ? ` — ${body}` : ""}`.slice(0, 140),
        rawPayload,
      },
    };
  }

  // 3. Outgoing payment / QRIS / transfer (EN & ID)
  const outgoingPatterns = [
    /(?:paid|sent|dibayar|mengirim)\s+(?:Rp|IDR)\.?\s*[\d.,]+\s+(?:to|ke)\s+([^\n!]+?)(?:\.\s|\.$|!|$)/i,
    /(?:payment\s+to|pembayaran\s+ke|bayar\s+ke|transfer\s+ke)\s+([^\n!]+?)(?:\.\s|\.$|!|$)/i,
    /\b(?:to|ke)\s+([^\n!]+?)(?:\.\s|\.$|!|$)/i,
  ];

  let merchant = "";
  for (const pattern of outgoingPatterns) {
    const match = body.match(pattern) ?? title.match(pattern);
    if (match?.[1]) {
      const cleaned = cleanMerchantText(match[1]);
      if (cleaned && !/^(?:your|kantong|pocket)\b/i.test(cleaned)) {
        merchant = cleaned;
        break;
      }
    }
  }

  if (!merchant) {
    return {
      status: "unparsed",
      reason: "Nominal ditemukan, namun nama merchant tidak dapat diekstrak",
    };
  }

  const isEwalletOrPocketTopup = EWALLET_OR_POCKET_PATTERN.test(merchant);
  const kind: TransactionKind = isEwalletOrPocketTopup ? "transfer" : "expense";

  return {
    status: "parsed",
    signal: {
      handlerId: "bank-jago",
      channel: "android_notification",
      amount,
      currency: "IDR",
      direction: "out",
      kind,
      merchant,
      occurredAt: notif.postedAt,
      rawSummary: `${title}${body ? ` — ${body}` : ""}`.slice(0, 140),
      rawPayload,
    },
  };
}

export const bankJagoHandler: SpendHandler = {
  id: "bank-jago",
  name: "Bank Jago",
  description:
    "Melacak notifikasi Android & email struk Bank Jago (QRIS, transfer, pindah kantong) dalam Bahasa Indonesia dan Inggris.",
  emailSenderAddresses: [JAGO_SENDER],
  androidPackageNames: JAGO_PACKAGES,

  matchesEmail(email: RawEmailInput): boolean {
    return matchesSenderOrForwarded(email, {
      addresses: [JAGO_SENDER],
      domains: ["jago.com"],
    });
  },

  parseEmail: parseJagoEmail,

  matchesNotification(notif: RawNotificationInput): boolean {
    const pkg = notif.packageName.trim();
    return (JAGO_PACKAGES as readonly string[]).includes(pkg);
  },

  parseNotification: parseJagoNotification,
};
