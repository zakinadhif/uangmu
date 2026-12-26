import * as SQLite from "expo-sqlite";
import type {
  CycleConfig,
  EntryEvidence,
  EntryStatus,
  EvidenceChannel,
  HandlerSignalLog,
  SpendingEntry,
  TransactionDirection,
  TransactionKind,
} from "@uangmu/shared";

const DB_NAME = "uangmu.db";

let dbPromise: Promise<SQLite.SQLiteDatabase> | null = null;

export async function initDb(): Promise<SQLite.SQLiteDatabase> {
  if (!dbPromise) {
    dbPromise = (async () => {
      const db = await SQLite.openDatabaseAsync(DB_NAME);
      await db.execAsync(`
        PRAGMA journal_mode = WAL;
        PRAGMA foreign_keys = ON;

        CREATE TABLE IF NOT EXISTS "kv_settings" (
          "key" TEXT PRIMARY KEY NOT NULL,
          "value" TEXT NOT NULL,
          "updated_at" TEXT NOT NULL
        );

        CREATE TABLE IF NOT EXISTS "cycles" (
          "id" TEXT PRIMARY KEY NOT NULL,
          "start_date_key" TEXT NOT NULL,
          "payday_date_key" TEXT NOT NULL,
          "total_funds" INTEGER NOT NULL,
          "savings_target" INTEGER NOT NULL,
          "is_active" INTEGER NOT NULL DEFAULT 1,
          "created_at" TEXT NOT NULL,
          "updated_at" TEXT NOT NULL
        );

        CREATE TABLE IF NOT EXISTS "handlers" (
          "id" TEXT PRIMARY KEY NOT NULL,
          "enabled" INTEGER NOT NULL DEFAULT 1,
          "updated_at" TEXT NOT NULL
        );

        CREATE TABLE IF NOT EXISTS "spending_entries" (
          "id" TEXT PRIMARY KEY NOT NULL,
          "cycle_id" TEXT NOT NULL,
          "handler_id" TEXT NOT NULL,
          "direction" TEXT NOT NULL,
          "kind" TEXT NOT NULL,
          "status" TEXT NOT NULL DEFAULT 'active',
          "amount" INTEGER NOT NULL,
          "merchant" TEXT NOT NULL,
          "occurred_at" TEXT NOT NULL,
          "occurred_date_key" TEXT NOT NULL,
          "external_tx_id" TEXT,
          "user_edited" INTEGER NOT NULL DEFAULT 0,
          "note" TEXT,
          "created_at" TEXT NOT NULL,
          "updated_at" TEXT NOT NULL
        );

        CREATE INDEX IF NOT EXISTS "idx_entries_cycle_date"
          ON "spending_entries" ("cycle_id", "occurred_date_key" DESC, "occurred_at" DESC);

        CREATE TABLE IF NOT EXISTS "entry_evidences" (
          "id" TEXT PRIMARY KEY NOT NULL,
          "entry_id" TEXT NOT NULL,
          "handler_id" TEXT NOT NULL,
          "channel" TEXT NOT NULL,
          "external_tx_id" TEXT,
          "amount" INTEGER NOT NULL,
          "merchant" TEXT NOT NULL,
          "occurred_at" TEXT NOT NULL,
          "raw_summary" TEXT NOT NULL,
          "raw_payload" TEXT NOT NULL,
          "created_at" TEXT NOT NULL,
          FOREIGN KEY ("entry_id") REFERENCES "spending_entries"("id") ON DELETE CASCADE
        );

        CREATE INDEX IF NOT EXISTS "idx_evidences_entry"
          ON "entry_evidences" ("entry_id");

        CREATE TABLE IF NOT EXISTS "handler_signal_logs" (
          "id" TEXT PRIMARY KEY NOT NULL,
          "handler_id" TEXT NOT NULL,
          "channel" TEXT NOT NULL,
          "outcome" TEXT NOT NULL,
          "amount" INTEGER,
          "merchant" TEXT,
          "reason" TEXT,
          "raw_summary" TEXT NOT NULL,
          "raw_payload" TEXT NOT NULL,
          "linked_entry_id" TEXT,
          "occurred_at" TEXT NOT NULL,
          "created_at" TEXT NOT NULL
        );

        CREATE INDEX IF NOT EXISTS "idx_signal_logs_created"
          ON "handler_signal_logs" ("created_at" DESC);
      `);
      return db;
    })().catch((err) => {
      dbPromise = null;
      throw err;
    });
  }
  return dbPromise;
}

export async function getSetting(key: string): Promise<string | null> {
  const db = await initDb();
  const row = await db.getFirstAsync<{ value: string }>(
    `SELECT "value" FROM "kv_settings" WHERE "key" = ?`,
    key
  );
  return row?.value ?? null;
}

export async function setSetting(key: string, value: string | null): Promise<void> {
  const db = await initDb();
  if (value === null) {
    await db.runAsync(`DELETE FROM "kv_settings" WHERE "key" = ?`, key);
    return;
  }
  const now = new Date().toISOString();
  await db.runAsync(
    `INSERT INTO "kv_settings" ("key", "value", "updated_at")
     VALUES (?, ?, ?)
     ON CONFLICT("key") DO UPDATE SET
       "value" = excluded."value",
       "updated_at" = excluded."updated_at"`,
    key,
    value,
    now
  );
}

export async function isHandlerEnabled(handlerId: string): Promise<boolean> {
  const db = await initDb();
  const row = await db.getFirstAsync<{ enabled: number }>(
    `SELECT "enabled" FROM "handlers" WHERE "id" = ?`,
    handlerId
  );
  if (!row) return true;
  return row.enabled === 1;
}

export async function setHandlerEnabled(
  handlerId: string,
  enabled: boolean
): Promise<void> {
  const db = await initDb();
  const now = new Date().toISOString();
  await db.runAsync(
    `INSERT INTO "handlers" ("id", "enabled", "updated_at")
     VALUES (?, ?, ?)
     ON CONFLICT("id") DO UPDATE SET
       "enabled" = excluded."enabled",
       "updated_at" = excluded."updated_at"`,
    handlerId,
    enabled ? 1 : 0,
    now
  );
}

interface CycleRow {
  id: string;
  start_date_key: string;
  payday_date_key: string;
  total_funds: number;
  savings_target: number;
  is_active: number;
  created_at: string;
  updated_at: string;
}

function mapCycleRow(row: CycleRow): CycleConfig {
  return {
    id: row.id,
    startDateKey: row.start_date_key,
    paydayDateKey: row.payday_date_key,
    totalFunds: row.total_funds,
    savingsTarget: row.savings_target,
    isActive: row.is_active === 1,
    createdAt: row.created_at,
    updatedAt: row.updated_at,
  };
}

export async function getActiveCycle(): Promise<CycleConfig | null> {
  const db = await initDb();
  const row = await db.getFirstAsync<CycleRow>(
    `SELECT * FROM "cycles" WHERE "is_active" = 1 ORDER BY "created_at" DESC LIMIT 1`
  );
  return row ? mapCycleRow(row) : null;
}

export async function createActiveCycle(input: {
  id: string;
  startDateKey: string;
  paydayDateKey: string;
  totalFunds: number;
  savingsTarget: number;
}): Promise<CycleConfig> {
  const db = await initDb();
  const now = new Date().toISOString();
  await db.runAsync(`UPDATE "cycles" SET "is_active" = 0, "updated_at" = ?`, now);
  await db.runAsync(
    `INSERT INTO "cycles" (
      "id", "start_date_key", "payday_date_key", "total_funds", "savings_target", "is_active", "created_at", "updated_at"
    ) VALUES (?, ?, ?, ?, ?, 1, ?, ?)`,
    input.id,
    input.startDateKey,
    input.paydayDateKey,
    Math.round(input.totalFunds),
    Math.round(input.savingsTarget),
    now,
    now
  );
  return {
    ...input,
    totalFunds: Math.round(input.totalFunds),
    savingsTarget: Math.round(input.savingsTarget),
    isActive: true,
    createdAt: now,
    updatedAt: now,
  };
}

export async function updateCycle(
  cycleId: string,
  updates: {
    paydayDateKey: string;
    totalFunds: number;
    savingsTarget: number;
  }
): Promise<void> {
  const db = await initDb();
  const now = new Date().toISOString();
  await db.runAsync(
    `UPDATE "cycles"
     SET "payday_date_key" = ?, "total_funds" = ?, "savings_target" = ?, "updated_at" = ?
     WHERE "id" = ?`,
    updates.paydayDateKey,
    Math.round(updates.totalFunds),
    Math.round(updates.savingsTarget),
    now,
    cycleId
  );
}

interface EntryRow {
  id: string;
  cycle_id: string;
  handler_id: string;
  direction: string;
  kind: string;
  status: string;
  amount: number;
  merchant: string;
  occurred_at: string;
  occurred_date_key: string;
  external_tx_id: string | null;
  user_edited: number;
  note: string | null;
  created_at: string;
  updated_at: string;
}

interface EvidenceRow {
  id: string;
  entry_id: string;
  handler_id: string;
  channel: string;
  external_tx_id: string | null;
  amount: number;
  merchant: string;
  occurred_at: string;
  raw_summary: string;
  raw_payload: string;
  created_at: string;
}

function mapEvidenceRow(row: EvidenceRow): EntryEvidence {
  return {
    id: row.id,
    entryId: row.entry_id,
    handlerId: row.handler_id,
    channel: row.channel as EvidenceChannel,
    externalTxId: row.external_tx_id,
    amount: row.amount,
    merchant: row.merchant,
    occurredAt: row.occurred_at,
    rawSummary: row.raw_summary,
    rawPayload: row.raw_payload,
    createdAt: row.created_at,
  };
}

function mapEntryRow(row: EntryRow, evidences: EntryEvidence[]): SpendingEntry {
  return {
    id: row.id,
    cycleId: row.cycle_id,
    handlerId: row.handler_id,
    direction: row.direction as TransactionDirection,
    kind: row.kind as TransactionKind,
    status: row.status as EntryStatus,
    amount: row.amount,
    merchant: row.merchant,
    occurredAt: row.occurred_at,
    occurredDateKey: row.occurred_date_key,
    externalTxId: row.external_tx_id,
    userEdited: row.user_edited === 1,
    note: row.note,
    createdAt: row.created_at,
    updatedAt: row.updated_at,
    evidences,
  };
}

export async function listCycleEntriesWithEvidences(
  cycleId: string
): Promise<Array<SpendingEntry & { evidences: EntryEvidence[] }>> {
  const db = await initDb();
  const entryRows = await db.getAllAsync<EntryRow>(
    `SELECT * FROM "spending_entries"
     WHERE "cycle_id" = ?
     ORDER BY "occurred_at" DESC`,
    cycleId
  );
  if (entryRows.length === 0) return [];

  const evidenceRows = await db.getAllAsync<EvidenceRow>(
    `SELECT ev.* FROM "entry_evidences" ev
     INNER JOIN "spending_entries" e ON e."id" = ev."entry_id"
     WHERE e."cycle_id" = ?
     ORDER BY ev."created_at" ASC`,
    cycleId
  );

  const byEntry = new Map<string, EntryEvidence[]>();
  for (const row of evidenceRows) {
    const list = byEntry.get(row.entry_id) ?? [];
    list.push(mapEvidenceRow(row));
    byEntry.set(row.entry_id, list);
  }

  return entryRows.map((row) =>
    ({
      ...mapEntryRow(row, byEntry.get(row.id) ?? []),
      evidences: byEntry.get(row.id) ?? [],
    })
  );
}

export async function insertSpendingEntry(
  entry: Omit<SpendingEntry, "evidences">
): Promise<void> {
  const db = await initDb();
  await db.runAsync(
    `INSERT INTO "spending_entries" (
      "id", "cycle_id", "handler_id", "direction", "kind", "status",
      "amount", "merchant", "occurred_at", "occurred_date_key",
      "external_tx_id", "user_edited", "note", "created_at", "updated_at"
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
    entry.id,
    entry.cycleId,
    entry.handlerId,
    entry.direction,
    entry.kind,
    entry.status,
    Math.round(entry.amount),
    entry.merchant,
    entry.occurredAt,
    entry.occurredDateKey,
    entry.externalTxId,
    entry.userEdited ? 1 : 0,
    entry.note,
    entry.createdAt,
    entry.updatedAt
  );
}

export async function insertEvidence(evidence: EntryEvidence): Promise<void> {
  const db = await initDb();
  await db.runAsync(
    `INSERT INTO "entry_evidences" (
      "id", "entry_id", "handler_id", "channel", "external_tx_id",
      "amount", "merchant", "occurred_at", "raw_summary", "raw_payload", "created_at"
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
    evidence.id,
    evidence.entryId,
    evidence.handlerId,
    evidence.channel,
    evidence.externalTxId,
    Math.round(evidence.amount),
    evidence.merchant,
    evidence.occurredAt,
    evidence.rawSummary,
    evidence.rawPayload,
    evidence.createdAt
  );
}

export async function updateEntryOnMerge(input: {
  entryId: string;
  merchant: string;
  externalTxId: string | null;
}): Promise<void> {
  const db = await initDb();
  const now = new Date().toISOString();
  await db.runAsync(
    `UPDATE "spending_entries"
     SET "merchant" = ?, "external_tx_id" = COALESCE("external_tx_id", ?), "updated_at" = ?
     WHERE "id" = ?`,
    input.merchant,
    input.externalTxId,
    now,
    input.entryId
  );
}

export async function updateEntryDetails(
  entryId: string,
  updates: { amount: number; merchant: string; note: string | null }
): Promise<void> {
  const db = await initDb();
  const now = new Date().toISOString();
  await db.runAsync(
    `UPDATE "spending_entries"
     SET "amount" = ?, "merchant" = ?, "note" = ?, "user_edited" = 1, "updated_at" = ?
     WHERE "id" = ?`,
    Math.round(updates.amount),
    updates.merchant.trim(),
    updates.note?.trim() || null,
    now,
    entryId
  );
}

export async function setEntryStatus(
  entryId: string,
  status: EntryStatus
): Promise<void> {
  const db = await initDb();
  const now = new Date().toISOString();
  await db.runAsync(
    `UPDATE "spending_entries"
     SET "status" = ?, "updated_at" = ?
     WHERE "id" = ?`,
    status,
    now,
    entryId
  );
}

export async function unmergeEvidenceIntoNewEntry(input: {
  evidenceId: string;
  newEntryId: string;
  occurredDateKey: string;
}): Promise<boolean> {
  const db = await initDb();
  const ev = await db.getFirstAsync<EvidenceRow>(
    `SELECT * FROM "entry_evidences" WHERE "id" = ? LIMIT 1`,
    input.evidenceId
  );
  if (!ev) return false;

  const parent = await db.getFirstAsync<EntryRow>(
    `SELECT * FROM "spending_entries" WHERE "id" = ? LIMIT 1`,
    ev.entry_id
  );
  if (!parent) return false;

  const now = new Date().toISOString();
  await db.runAsync(
    `INSERT INTO "spending_entries" (
      "id", "cycle_id", "handler_id", "direction", "kind", "status",
      "amount", "merchant", "occurred_at", "occurred_date_key",
      "external_tx_id", "user_edited", "note", "created_at", "updated_at"
    ) VALUES (?, ?, ?, ?, ?, 'active', ?, ?, ?, ?, ?, 0, NULL, ?, ?)`,
    input.newEntryId,
    parent.cycle_id,
    ev.handler_id,
    parent.direction,
    parent.kind,
    ev.amount,
    ev.merchant,
    ev.occurred_at,
    input.occurredDateKey,
    ev.external_tx_id,
    now,
    now
  );

  await db.runAsync(
    `UPDATE "entry_evidences" SET "entry_id" = ? WHERE "id" = ?`,
    input.newEntryId,
    input.evidenceId
  );

  return true;
}

export async function insertSignalLog(log: HandlerSignalLog): Promise<void> {
  const db = await initDb();
  await db.runAsync(
    `INSERT INTO "handler_signal_logs" (
      "id", "handler_id", "channel", "outcome", "amount", "merchant",
      "reason", "raw_summary", "raw_payload", "linked_entry_id", "occurred_at", "created_at"
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
    log.id,
    log.handlerId,
    log.channel,
    log.outcome,
    log.amount !== null ? Math.round(log.amount) : null,
    log.merchant,
    log.reason,
    log.rawSummary,
    log.rawPayload,
    log.linkedEntryId,
    log.occurredAt,
    log.createdAt
  );
}

interface SignalLogRow {
  id: string;
  handler_id: string;
  channel: string;
  outcome: string;
  amount: number | null;
  merchant: string | null;
  reason: string | null;
  raw_summary: string;
  raw_payload: string;
  linked_entry_id: string | null;
  occurred_at: string;
  created_at: string;
}

export async function listSignalLogs(limit = 150): Promise<HandlerSignalLog[]> {
  const db = await initDb();
  const rows = await db.getAllAsync<SignalLogRow>(
    `SELECT * FROM "handler_signal_logs" ORDER BY "created_at" DESC LIMIT ?`,
    limit
  );
  return rows.map((row) => ({
    id: row.id,
    handlerId: row.handler_id,
    channel: row.channel as EvidenceChannel,
    outcome: row.outcome as HandlerSignalLog["outcome"],
    amount: row.amount,
    merchant: row.merchant,
    reason: row.reason,
    rawSummary: row.raw_summary,
    rawPayload: row.raw_payload,
    linkedEntryId: row.linked_entry_id,
    occurredAt: row.occurred_at,
    createdAt: row.created_at,
  }));
}

export async function deleteSpendingEntry(entryId: string): Promise<void> {
  const db = await initDb();
  await db.runAsync(
    `UPDATE "handler_signal_logs" SET "linked_entry_id" = NULL WHERE "linked_entry_id" = ?`,
    entryId
  );
  await db.runAsync(`DELETE FROM "spending_entries" WHERE "id" = ?`, entryId);
}

export async function deleteSignalLog(
  logId: string,
  deleteLinkedEntry = true
): Promise<void> {
  const db = await initDb();
  const row = await db.getFirstAsync<{ linked_entry_id: string | null }>(
    `SELECT "linked_entry_id" FROM "handler_signal_logs" WHERE "id" = ? LIMIT 1`,
    logId
  );
  await db.runAsync(`DELETE FROM "handler_signal_logs" WHERE "id" = ?`, logId);
  if (deleteLinkedEntry && row?.linked_entry_id) {
    await deleteSpendingEntry(row.linked_entry_id);
  }
}

export async function clearAllSignalLogs(): Promise<void> {
  const db = await initDb();
  await db.runAsync(`DELETE FROM "handler_signal_logs"`);
}
