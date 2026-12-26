import type { RawEmailInput } from "./types";

const WIB_OFFSET_MS = 7 * 60 * 60 * 1000;
const DAY_MS = 24 * 60 * 60 * 1000;

export const MONTH_INDEX: Readonly<Record<string, number>> = {
  jan: 0,
  january: 0,
  januari: 0,
  feb: 1,
  february: 1,
  februari: 1,
  mar: 2,
  march: 2,
  maret: 2,
  apr: 3,
  april: 3,
  may: 4,
  mei: 4,
  jun: 5,
  june: 5,
  juni: 5,
  jul: 6,
  july: 6,
  juli: 6,
  aug: 7,
  agu: 7,
  ags: 7,
  august: 7,
  agustus: 7,
  sep: 8,
  sept: 8,
  september: 8,
  oct: 9,
  okt: 9,
  october: 9,
  oktober: 9,
  nov: 10,
  november: 10,
  dec: 11,
  des: 11,
  december: 11,
  desember: 11,
};

const ID_MONTHS_SHORT = [
  "Jan",
  "Feb",
  "Mar",
  "Apr",
  "Mei",
  "Jun",
  "Jul",
  "Agu",
  "Sep",
  "Okt",
  "Nov",
  "Des",
] as const;

export function decodeHtmlEntities(input: string): string {
  return input
    .replace(/&nbsp;/gi, " ")
    .replace(/&amp;/gi, "&")
    .replace(/&lt;/gi, "<")
    .replace(/&gt;/gi, ">")
    .replace(/&quot;/gi, '"')
    .replace(/&#39;/gi, "'")
    .replace(/&#x27;/gi, "'");
}

export function stripHtmlTags(html: string): string {
  return decodeHtmlEntities(
    html
      .replace(/<style[\s\S]*?<\/style>/gi, " ")
      .replace(/<script[\s\S]*?<\/script>/gi, " ")
      .replace(/<[^>]+>/g, " ")
  )
    .replace(/\s+/g, " ")
    .trim();
}

/**
 * Parses an Indonesian Rupiah number string like "22.900", "1.250.000", "38.500,00", or "1,442,500.00" into an integer.
 * Returns NaN if the input cannot be parsed as a positive integer amount.
 */
export function parseIdrAmountString(rawNumeric: string): number {
  const cleaned = rawNumeric.trim().replace(/\s+/g, "");
  if (!cleaned) return NaN;

  // Strip optional 1- or 2-digit decimal cents suffix (e.g. ",00" or ".00") while preserving 3-digit thousand groups
  const withoutDecimals = cleaned.replace(/[.,]\d{1,2}$/, "");
  const digitsOnly = withoutDecimals.replace(/[.,]/g, "");
  if (!/^\d+$/.test(digitsOnly)) {
    return NaN;
  }
  return Number.parseInt(digitsOnly, 10);
}

/**
 * Formats an integer rupiah amount using Indonesian dot separators.
 * e.g. 50000 -> "Rp 50.000", -2200 -> "-Rp 2.200", (1500, { signed: true }) -> "+Rp 1.500"
 */
export function formatIdr(
  amount: number,
  opts?: { signed?: boolean; compact?: boolean }
): string {
  const rounded = Math.round(amount);
  const abs = Math.abs(rounded);
  const sign =
    rounded < 0 ? "-" : opts?.signed && rounded > 0 ? "+" : "";

  if (opts?.compact) {
    if (abs >= 1_000_000) {
      const jt = abs / 1_000_000;
      const text = Number.isInteger(jt) ? String(jt) : jt.toFixed(1).replace(".", ",");
      return `${sign}Rp ${text}jt`;
    }
    if (abs >= 1_000) {
      const rb = Math.round(abs / 1_000);
      return `${sign}Rp ${rb}rb`;
    }
  }

  const formatted = String(abs).replace(/\B(?=(\d{3})+(?!\d))/g, ".");
  return `${sign}Rp ${formatted}`;
}

/**
 * Normalizes a person's name for self-transfer comparison by stripping common Indonesian/English honorifics and punctuation.
 */
export function normalizePersonName(name: string | undefined | null): string {
  if (!name) return "";
  return name
    .replace(/\b(?:bpk|ibu|sdr|sdri|mr|mrs|ms|dr|drs|ir)\b\.?/gi, "")
    .replace(/[^a-zA-Z0-9\s]/g, " ")
    .replace(/\s+/g, " ")
    .trim()
    .toLowerCase();
}

/**
 * Constructs a UTC Date from a WIB (UTC+7) calendar date and time.
 * Returns null if the month name or day is invalid.
 */
export function parseWibDateTime(
  year: number,
  monthName: string,
  day: number,
  hours = 12,
  minutes = 0,
  seconds = 0
): Date | null {
  const monthIdx = MONTH_INDEX[monthName.toLowerCase()];
  if (monthIdx === undefined || day < 1 || day > 31) {
    return null;
  }
  const utcMs =
    Date.UTC(year, monthIdx, day, hours, minutes, seconds) - WIB_OFFSET_MS;
  const date = new Date(utcMs);
  return Number.isNaN(date.getTime()) ? null : date;
}

export function parseEmailHeaderDate(
  emailDate: string | null | undefined
): Date | null {
  if (!emailDate) return null;
  const parsed = new Date(emailDate);
  return Number.isNaN(parsed.getTime()) ? null : parsed;
}

/**
 * Checks whether an email came directly from a sender address/domain or was forwarded with the sender marker in the body.
 */
export function matchesSenderOrForwarded(
  email: RawEmailInput,
  options: {
    addresses: readonly string[];
    domains?: readonly string[];
    bodyMarkers?: readonly string[];
  }
): boolean {
  const fromAddr = email.fromAddress.trim().toLowerCase();
  for (const addr of options.addresses) {
    if (fromAddr === addr.toLowerCase()) {
      return true;
    }
  }
  for (const domain of options.domains ?? []) {
    const suffix = domain.startsWith("@")
      ? domain.toLowerCase()
      : `@${domain.toLowerCase()}`;
    if (fromAddr.endsWith(suffix)) {
      return true;
    }
  }

  const bodyCombined = `${email.textBody ?? ""}\n${email.htmlBody ?? ""}`.toLowerCase();
  const markers = options.bodyMarkers ?? options.addresses;
  for (const marker of markers) {
    if (bodyCombined.includes(marker.toLowerCase())) {
      return true;
    }
  }

  return false;
}

/**
 * Returns the calendar date key `YYYY-MM-DD` in WIB (Asia/Jakarta, UTC+7).
 */
export function getWibDateKey(dateOrIso: Date | string = new Date()): string {
  const d = typeof dateOrIso === "string" ? new Date(dateOrIso) : dateOrIso;
  const shifted = new Date(d.getTime() + WIB_OFFSET_MS);
  const year = shifted.getUTCFullYear();
  const month = String(shifted.getUTCMonth() + 1).padStart(2, "0");
  const day = String(shifted.getUTCDate()).padStart(2, "0");
  return `${year}-${month}-${day}`;
}

function parseDateKeyUtcMs(dateKey: string): number {
  const [y, m, d] = dateKey.split("-").map((part) => Number.parseInt(part, 10));
  if (!Number.isFinite(y) || !Number.isFinite(m) || !Number.isFinite(d)) {
    throw new Error(`Invalid WIB date key: "${dateKey}"`);
  }
  return Date.UTC(y, m - 1, d);
}

/**
 * Signed whole-day difference (`toKey - fromKey`).
 */
export function diffWibDays(fromKey: string, toKey: string): number {
  return Math.round(
    (parseDateKeyUtcMs(toKey) - parseDateKeyUtcMs(fromKey)) / DAY_MS
  );
}

/**
 * Adds `deltaDays` to a `YYYY-MM-DD` WIB date key.
 */
export function addWibDays(dateKey: string, deltaDays: number): string {
  const next = new Date(parseDateKeyUtcMs(dateKey) + deltaDays * DAY_MS);
  const year = next.getUTCFullYear();
  const month = String(next.getUTCMonth() + 1).padStart(2, "0");
  const day = String(next.getUTCDate()).padStart(2, "0");
  return `${year}-${month}-${day}`;
}

/**
 * Formats an ISO timestamp as `HH:mm` in WIB (UTC+7).
 */
export function formatWibTime(iso: string): string {
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return "--:--";
  const shifted = new Date(d.getTime() + WIB_OFFSET_MS);
  const hh = String(shifted.getUTCHours()).padStart(2, "0");
  const mm = String(shifted.getUTCMinutes()).padStart(2, "0");
  return `${hh}:${mm}`;
}

/**
 * Formats a `YYYY-MM-DD` key into a human Bahasa Indonesia label (`"Hari ini"`, `"Kemarin"`, or `"24 Des"`).
 */
export function formatWibDateLabel(
  dateKey: string,
  todayKey: string = getWibDateKey()
): string {
  const delta = diffWibDays(dateKey, todayKey);
  if (delta === 0) return "Hari ini";
  if (delta === 1) return "Kemarin";
  const parts = dateKey.split("-");
  if (parts.length !== 3) return dateKey;
  const monthIdx = Number.parseInt(parts[1], 10) - 1;
  const day = Number.parseInt(parts[2], 10);
  const monthLabel = ID_MONTHS_SHORT[monthIdx] ?? parts[1];
  return `${day} ${monthLabel}`;
}
