import * as Crypto from "expo-crypto";
import {
  computeRunwaySnapshot,
  findHandlerForEmail,
  findHandlerForNotification,
  findMatchingEntryForEvidence,
  formatIdr,
  getWibDateKey,
  resolveMergedMerchant,
  type ParsedSignal,
  type RawEmailInput,
  type RawNotificationInput,
} from "@uangmu/shared";
import {
  getActiveCycle,
  getSetting,
  insertEvidence,
  insertSignalLog,
  insertSpendingEntry,
  isHandlerEnabled,
  listCycleEntriesWithEvidences,
  updateEntryOnMerge,
} from "./db";
import { postRealityCheckNotification } from "./notification-listener";
import type { WorkerEmailDto } from "./worker-client";

export const KEY_REALITY_CHECK_ENABLED = "reality_check_notif_enabled";

function uuid(): string {
  return Crypto.randomUUID();
}

export interface IngestOutcome {
  outcome: "expense" | "transfer" | "income" | "ignored" | "unparsed";
  merged: boolean;
  entryId: string | null;
}

async function maybeSendRealityCheck(
  cycleId: string,
  signal: ParsedSignal
): Promise<void> {
  const flag = await getSetting(KEY_REALITY_CHECK_ENABLED);
  if (flag !== "1") return;

  const cycle = await getActiveCycle();
  if (!cycle || cycle.id !== cycleId) return;

  const entries = await listCycleEntriesWithEvidences(cycle.id);
  const snap = computeRunwaySnapshot(cycle, entries, getWibDateKey());

  const title = `${formatIdr(signal.amount)} tercatat · ${signal.merchant}`;
  const body =
    snap.eatingIntoSavings > 0
      ? `Dana belanja habis — memakan target tabungan ${formatIdr(snap.eatingIntoSavings)}.`
      : snap.safeToSpendToday >= 0
        ? `Sisa hari ini ${formatIdr(snap.safeToSpendToday)}. Besok → gajian: ${formatIdr(snap.futureDailyPace)}/hari.`
        : `Lewat ${formatIdr(Math.abs(snap.safeToSpendToday))} hari ini. Ritme baru: ${formatIdr(snap.futureDailyPace)}/hari.`;

  await postRealityCheckNotification(title, body);
}

async function persistParsedSignal(signal: ParsedSignal): Promise<IngestOutcome> {
  const now = new Date().toISOString();
  const cycle = await getActiveCycle();

  // Always log behind the scenes (including pocket-to-pocket transfers & incoming transfers)
  if (signal.kind !== "expense" || !cycle) {
    await insertSignalLog({
      id: uuid(),
      handlerId: signal.handlerId,
      channel: signal.channel,
      outcome: signal.kind,
      amount: signal.amount,
      merchant: signal.merchant,
      reason:
        signal.kind === "transfer"
          ? "Transfer/pindah kantong dicatat di balik layar (tidak dihitung sebagai pengeluaran)"
          : signal.kind === "income"
            ? "Uang masuk dicatat di balik layar (tidak memengaruhi dana siklus)"
            : "Belum ada siklus aktif",
      rawSummary: signal.rawSummary,
      rawPayload: signal.rawPayload,
      linkedEntryId: null,
      occurredAt: signal.occurredAt,
      createdAt: now,
    });
    return { outcome: signal.kind, merged: false, entryId: null };
  }

  const existingEntries = await listCycleEntriesWithEvidences(cycle.id);
  const match = findMatchingEntryForEvidence(
    {
      cycleId: cycle.id,
      handlerId: signal.handlerId,
      channel: signal.channel,
      direction: signal.direction,
      kind: signal.kind,
      amount: signal.amount,
      merchant: signal.merchant,
      externalTxId: signal.externalTxId,
    },
    existingEntries
  );

  if (match) {
    const existingChannels = match.entry.evidences.map((ev) => ev.channel);
    const mergedMerchant = resolveMergedMerchant(
      match.entry.merchant,
      existingChannels,
      signal.merchant,
      signal.channel,
      match.entry.userEdited
    );

    await insertEvidence({
      id: uuid(),
      entryId: match.entry.id,
      handlerId: signal.handlerId,
      channel: signal.channel,
      externalTxId: signal.externalTxId ?? null,
      amount: signal.amount,
      merchant: signal.merchant,
      occurredAt: signal.occurredAt,
      rawSummary: signal.rawSummary,
      rawPayload: signal.rawPayload,
      createdAt: now,
    });

    await updateEntryOnMerge({
      entryId: match.entry.id,
      merchant: mergedMerchant,
      externalTxId: signal.externalTxId ?? null,
    });

    await insertSignalLog({
      id: uuid(),
      handlerId: signal.handlerId,
      channel: signal.channel,
      outcome: "expense",
      amount: signal.amount,
      merchant: signal.merchant,
      reason: `Digabungkan ke entri yang ada (${match.reason})`,
      rawSummary: signal.rawSummary,
      rawPayload: signal.rawPayload,
      linkedEntryId: match.entry.id,
      occurredAt: signal.occurredAt,
      createdAt: now,
    });

    return { outcome: "expense", merged: true, entryId: match.entry.id };
  }

  const entryId = uuid();
  const occurredDateKey = getWibDateKey(signal.occurredAt);

  await insertSpendingEntry({
    id: entryId,
    cycleId: cycle.id,
    handlerId: signal.handlerId,
    direction: signal.direction,
    kind: signal.kind,
    status: "active",
    amount: signal.amount,
    merchant: signal.merchant,
    occurredAt: signal.occurredAt,
    occurredDateKey,
    externalTxId: signal.externalTxId ?? null,
    userEdited: false,
    note: null,
    createdAt: now,
    updatedAt: now,
  });

  await insertEvidence({
    id: uuid(),
    entryId,
    handlerId: signal.handlerId,
    channel: signal.channel,
    externalTxId: signal.externalTxId ?? null,
    amount: signal.amount,
    merchant: signal.merchant,
    occurredAt: signal.occurredAt,
    rawSummary: signal.rawSummary,
    rawPayload: signal.rawPayload,
    createdAt: now,
  });

  await insertSignalLog({
    id: uuid(),
    handlerId: signal.handlerId,
    channel: signal.channel,
    outcome: "expense",
    amount: signal.amount,
    merchant: signal.merchant,
    reason: null,
    rawSummary: signal.rawSummary,
    rawPayload: signal.rawPayload,
    linkedEntryId: entryId,
    occurredAt: signal.occurredAt,
    createdAt: now,
  });

  await maybeSendRealityCheck(cycle.id, signal);
  return { outcome: "expense", merged: false, entryId };
}

export async function ingestNotification(
  notif: RawNotificationInput
): Promise<IngestOutcome> {
  const handler = findHandlerForNotification(notif);
  const now = new Date().toISOString();

  if (!handler) {
    return { outcome: "ignored", merged: false, entryId: null };
  }

  const enabled = await isHandlerEnabled(handler.id);
  if (!enabled) {
    return { outcome: "ignored", merged: false, entryId: null };
  }

  const result = handler.parseNotification(notif);
  if (result.status !== "parsed") {
    await insertSignalLog({
      id: uuid(),
      handlerId: handler.id,
      channel: "android_notification",
      outcome: result.status,
      amount: null,
      merchant: null,
      reason: result.reason,
      rawSummary: `${notif.title}${notif.text ? ` — ${notif.text}` : ""}`.slice(
        0,
        140
      ),
      rawPayload: JSON.stringify(notif, null, 2),
      linkedEntryId: null,
      occurredAt: notif.postedAt,
      createdAt: now,
    });
    return { outcome: result.status, merged: false, entryId: null };
  }

  return persistParsedSignal(result.signal);
}

export async function ingestPulledEmail(
  dto: WorkerEmailDto
): Promise<IngestOutcome> {
  const now = new Date().toISOString();
  if (dto.isGmailVerification) {
    await insertSignalLog({
      id: uuid(),
      handlerId: "gmail_forwarding",
      channel: "email",
      outcome: "ignored",
      amount: null,
      merchant: null,
      reason: dto.parseError ?? "Verifikasi penerusan Gmail diterima",
      rawSummary: dto.subject ?? "Gmail Forwarding Verification",
      rawPayload: JSON.stringify(
        {
          verificationCode: dto.verificationCode,
          verificationUrl: dto.verificationUrl,
        },
        null,
        2
      ),
      linkedEntryId: null,
      occurredAt: dto.receivedAt,
      createdAt: now,
    });
    return { outcome: "ignored", merged: false, entryId: null };
  }

  if (dto.parsedSignal) {
    const enabled = await isHandlerEnabled(dto.parsedSignal.handlerId);
    if (!enabled) {
      return { outcome: "ignored", merged: false, entryId: null };
    }
    return persistParsedSignal(dto.parsedSignal);
  }

  const rawEmail: RawEmailInput = {
    id: dto.id,
    messageId: dto.messageId,
    fromAddress: dto.fromAddress,
    fromName: dto.fromName,
    toAddress: dto.toAddress,
    subject: dto.subject,
    emailDate: dto.emailDate,
    textBody: dto.textBody,
    htmlBody: dto.htmlBody,
    receivedAt: dto.receivedAt,
  };

  const handler = findHandlerForEmail(rawEmail);
  if (!handler) {
    await insertSignalLog({
      id: uuid(),
      handlerId: "unknown",
      channel: "email",
      outcome: "unparsed",
      amount: null,
      merchant: null,
      reason: dto.parseError ?? `Belum ada handler untuk ${dto.fromAddress}`,
      rawSummary: dto.subject ?? dto.fromAddress,
      rawPayload: JSON.stringify({ from: dto.fromAddress, subject: dto.subject }),
      linkedEntryId: null,
      occurredAt: dto.receivedAt,
      createdAt: now,
    });
    return { outcome: "unparsed", merged: false, entryId: null };
  }

  const enabled = await isHandlerEnabled(handler.id);
  if (!enabled) {
    return { outcome: "ignored", merged: false, entryId: null };
  }

  const parsed = handler.parseEmail(rawEmail);
  if (parsed.status !== "parsed") {
    await insertSignalLog({
      id: uuid(),
      handlerId: handler.id,
      channel: "email",
      outcome: parsed.status,
      amount: null,
      merchant: null,
      reason: parsed.reason,
      rawSummary: dto.subject ?? dto.fromAddress,
      rawPayload: JSON.stringify({ from: dto.fromAddress, subject: dto.subject }),
      linkedEntryId: null,
      occurredAt: dto.receivedAt,
      createdAt: now,
    });
    return { outcome: parsed.status, merged: false, entryId: null };
  }

  return persistParsedSignal(parsed.signal);
}

export async function recordManualSpend(input: {
  amount: number;
  merchant: string;
  note?: string;
  occurredAt?: string;
}): Promise<string | null> {
  const cycle = await getActiveCycle();
  if (!cycle) return null;

  const now = new Date().toISOString();
  const occurredAt = input.occurredAt ?? now;
  const entryId = uuid();
  const merchant = input.merchant.trim() || "Pengeluaran Tunai";

  await insertSpendingEntry({
    id: entryId,
    cycleId: cycle.id,
    handlerId: "manual",
    direction: "out",
    kind: "expense",
    status: "active",
    amount: Math.round(input.amount),
    merchant,
    occurredAt,
    occurredDateKey: getWibDateKey(occurredAt),
    externalTxId: null,
    userEdited: true,
    note: input.note?.trim() || null,
    createdAt: now,
    updatedAt: now,
  });

  await insertEvidence({
    id: uuid(),
    entryId,
    handlerId: "manual",
    channel: "manual",
    externalTxId: null,
    amount: Math.round(input.amount),
    merchant,
    occurredAt,
    rawSummary: `Input manual · ${formatIdr(input.amount)}`,
    rawPayload: JSON.stringify(
      {
        source: "manual",
        amount: Math.round(input.amount),
        merchant,
        note: input.note?.trim() || null,
      },
      null,
      2
    ),
    createdAt: now,
  });

  return entryId;
}
