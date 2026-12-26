import * as SecureStore from "expo-secure-store";
import type { ParsedSignal } from "@uangmu/shared";
import { getSetting, setSetting } from "./db";

const KEY_WORKER_URL = "worker_base_url";
const KEY_ALIAS_EMAIL = "worker_alias_email";
const KEY_INBOX_ID = "worker_inbox_id";
const KEY_LAST_SYNC_ISO = "worker_last_sync_iso";
const KEY_GMAIL_FILTER_QUERY = "worker_gmail_filter_query";
const KEY_GMAIL_FILTER_XML = "worker_gmail_filter_xml";
const KEY_LAST_VERIF_CODE = "worker_last_gmail_verif_code";
const SECURE_KEY_WORKER_TOKEN = "uangmu_worker_bearer_token";

export const DEFAULT_WORKER_BASE_URL = "https://finci.web.id";

export interface PairedInboxState {
  workerBaseUrl: string;
  inboxId: string | null;
  aliasEmail: string | null;
  lastSyncIso: string | null;
  gmailFilterQuery: string | null;
  gmailFilterXml: string | null;
  lastVerificationCode: string | null;
  hasToken: boolean;
}

export interface WorkerEmailDto {
  id: string;
  messageId: string;
  fromAddress: string;
  fromName: string | null;
  toAddress: string;
  subject: string | null;
  emailDate: string | null;
  textBody: string | null;
  htmlBody: string | null;
  receivedAt: string;
  isGmailVerification: boolean;
  verificationCode: string | null;
  verificationUrl: string | null;
  parsedHandlerId: string | null;
  parseStatus: string;
  parseError: string | null;
  parsedSignal: ParsedSignal | null;
}

export interface PullEmailsResponse {
  inboxId: string;
  aliasEmail: string;
  emails: WorkerEmailDto[];
  latestGmailVerification: {
    confirmationCode: string | null;
    confirmationUrl: string | null;
    receivedAt: string;
  } | null;
  serverTime: string;
}

function normalizeBaseUrl(raw: string): string {
  return raw.trim().replace(/\/+$/, "");
}

export async function getWorkerBaseUrl(): Promise<string> {
  const saved = await getSetting(KEY_WORKER_URL);
  return saved ? normalizeBaseUrl(saved) : DEFAULT_WORKER_BASE_URL;
}

export async function setWorkerBaseUrl(url: string): Promise<string> {
  const normalized = normalizeBaseUrl(url) || DEFAULT_WORKER_BASE_URL;
  await setSetting(KEY_WORKER_URL, normalized);
  return normalized;
}

export async function loadPairedInboxState(): Promise<PairedInboxState> {
  const [
    workerBaseUrl,
    inboxId,
    aliasEmail,
    lastSyncIso,
    gmailFilterQuery,
    gmailFilterXml,
    lastVerificationCode,
    token,
  ] = await Promise.all([
    getWorkerBaseUrl(),
    getSetting(KEY_INBOX_ID),
    getSetting(KEY_ALIAS_EMAIL),
    getSetting(KEY_LAST_SYNC_ISO),
    getSetting(KEY_GMAIL_FILTER_QUERY),
    getSetting(KEY_GMAIL_FILTER_XML),
    getSetting(KEY_LAST_VERIF_CODE),
    SecureStore.getItemAsync(SECURE_KEY_WORKER_TOKEN).catch(() => null),
  ]);

  return {
    workerBaseUrl,
    inboxId,
    aliasEmail,
    lastSyncIso,
    gmailFilterQuery,
    gmailFilterXml,
    lastVerificationCode,
    hasToken: Boolean(token),
  };
}

export async function pairNewInbox(
  baseUrlOverride?: string
): Promise<PairedInboxState> {
  const baseUrl = baseUrlOverride
    ? await setWorkerBaseUrl(baseUrlOverride)
    : await getWorkerBaseUrl();

  const res = await fetch(`${baseUrl}/api/inboxes`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
  });

  if (!res.ok) {
    throw new Error(`Gagal menghubungkan worker (HTTP ${res.status})`);
  }

  const data = (await res.json()) as {
    inboxId: string;
    aliasEmail: string;
    token: string;
    gmailFilterQuery: string;
    gmailFilterXml: string;
  };

  await SecureStore.setItemAsync(SECURE_KEY_WORKER_TOKEN, data.token);
  await Promise.all([
    setSetting(KEY_INBOX_ID, data.inboxId),
    setSetting(KEY_ALIAS_EMAIL, data.aliasEmail),
    setSetting(KEY_GMAIL_FILTER_QUERY, data.gmailFilterQuery),
    setSetting(KEY_GMAIL_FILTER_XML, data.gmailFilterXml),
    setSetting(KEY_LAST_SYNC_ISO, null),
  ]);

  return loadPairedInboxState();
}

export async function pullInboxEmails(): Promise<PullEmailsResponse | null> {
  const [baseUrl, token, lastSyncIso] = await Promise.all([
    getWorkerBaseUrl(),
    SecureStore.getItemAsync(SECURE_KEY_WORKER_TOKEN).catch(() => null),
    getSetting(KEY_LAST_SYNC_ISO),
  ]);

  if (!token) return null;

  const qs = lastSyncIso
    ? `?after=${encodeURIComponent(lastSyncIso)}&limit=100`
    : "?limit=100";

  const res = await fetch(`${baseUrl}/api/inboxes/me/emails${qs}`, {
    method: "GET",
    headers: {
      Authorization: `Bearer ${token}`,
    },
  });

  if (!res.ok) {
    throw new Error(`Gagal sinkronisasi email (HTTP ${res.status})`);
  }

  const data = (await res.json()) as PullEmailsResponse;

  if (data.latestGmailVerification?.confirmationCode) {
    await setSetting(
      KEY_LAST_VERIF_CODE,
      data.latestGmailVerification.confirmationCode
    );
  }

  const newestReceived =
    data.emails.length > 0
      ? data.emails[data.emails.length - 1].receivedAt
      : data.serverTime;
  await setSetting(KEY_LAST_SYNC_ISO, newestReceived);

  return data;
}
