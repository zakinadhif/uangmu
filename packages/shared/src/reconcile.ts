import type {
  EntryEvidence,
  EvidenceChannel,
  ParsedSignal,
  SpendingEntry,
} from "./types";

const IGNORED_MERCHANT_TOKENS = new Set([
  "pt",
  "cv",
  "tbk",
  "ud",
  "toko",
  "warung",
  "payment",
  "pembayaran",
  "qris",
  "to",
  "ke",
  "dari",
  "from",
  "the",
  "and",
  "dan",
  "di",
]);

/**
 * Normalizes a merchant string for non-timing fingerprint matching.
 */
export function normalizeMerchantForMatch(merchant: string): string {
  return merchant
    .toLowerCase()
    .replace(/&/g, " ")
    .replace(/[^a-z0-9\s]/g, " ")
    .replace(/\s+/g, " ")
    .trim();
}

function getMeaningfulTokens(merchant: string): string[] {
  const norm = normalizeMerchantForMatch(merchant);
  if (!norm) return [];
  const raw = norm.split(" ").filter(Boolean);
  const filtered = raw.filter((t) => !IGNORED_MERCHANT_TOKENS.has(t));
  return filtered.length > 0 ? filtered : raw;
}

/**
 * Determines whether two merchant names refer to the same payee using
 * normalized exact, substring (len >= 4), or token Jaccard >= 0.6 overlap.
 */
export function merchantsMatch(a: string, b: string): boolean {
  const normA = normalizeMerchantForMatch(a);
  const normB = normalizeMerchantForMatch(b);
  if (!normA || !normB) return false;
  if (normA === normB) return true;

  const shorter = normA.length <= normB.length ? normA : normB;
  const longer = normA.length <= normB.length ? normB : normA;
  if (shorter.length >= 4 && longer.includes(shorter)) {
    return true;
  }

  const tokensA = new Set(getMeaningfulTokens(a));
  const tokensB = new Set(getMeaningfulTokens(b));
  if (tokensA.size === 0 || tokensB.size === 0) return false;

  let intersection = 0;
  for (const t of tokensA) {
    if (tokensB.has(t)) intersection += 1;
  }
  const union = tokensA.size + tokensB.size - intersection;
  const jaccard = union > 0 ? intersection / union : 0;

  return jaccard >= 0.6 || intersection >= 2;
}

export interface EntryWithEvidences extends SpendingEntry {
  evidences: EntryEvidence[];
}

export interface ReconcileMatchResult {
  entry: EntryWithEvidences;
  reason: "external_tx_id" | "attribute_fingerprint";
}

/**
 * Non-timing-based 1-to-1 attribute fingerprint reconciliation:
 * - Only matches within the same cycle, handler, direction, and kind.
 * - Never merges two evidences from the same channel (prevents double-merging).
 * - Priority 1: exact `externalTxId` (when both present) + exact `amount`.
 * - Priority 2: exact `amount` + normalized merchant similarity.
 * - Picks the earliest unpaired candidate (strict 1-to-1 greedy pairing).
 */
export function findMatchingEntryForEvidence(
  incoming: Pick<
    ParsedSignal,
    "handlerId" | "channel" | "direction" | "kind" | "amount" | "merchant" | "externalTxId"
  > & { cycleId: string },
  existingEntries: readonly EntryWithEvidences[]
): ReconcileMatchResult | null {
  const candidates = existingEntries
    .filter((entry) => {
      if (entry.cycleId !== incoming.cycleId) return false;
      if (entry.handlerId !== incoming.handlerId) return false;
      if (entry.direction !== incoming.direction) return false;
      if (entry.kind !== incoming.kind) return false;
      if (entry.amount !== incoming.amount) return false;
      // Never merge two evidences from the same channel
      const alreadyHasChannel = entry.evidences.some(
        (ev) => ev.channel === incoming.channel
      );
      if (alreadyHasChannel) return false;
      return true;
    })
    .slice()
    .sort((a, b) => a.createdAt.localeCompare(b.createdAt));

  // Priority 1: exact external transaction reference ID
  const incomingRef = incoming.externalTxId?.trim().toLowerCase() ?? "";
  if (incomingRef) {
    for (const candidate of candidates) {
      const candidateRef = candidate.externalTxId?.trim().toLowerCase() ?? "";
      if (candidateRef && candidateRef === incomingRef) {
        return { entry: candidate, reason: "external_tx_id" };
      }
      if (
        candidate.evidences.some(
          (ev) => ev.externalTxId?.trim().toLowerCase() === incomingRef
        )
      ) {
        return { entry: candidate, reason: "external_tx_id" };
      }
    }
  }

  // Priority 2: exact amount + normalized merchant match (non-timing)
  for (const candidate of candidates) {
    if (merchantsMatch(incoming.merchant, candidate.merchant)) {
      return { entry: candidate, reason: "attribute_fingerprint" };
    }
    if (
      candidate.evidences.some((ev) =>
        merchantsMatch(incoming.merchant, ev.merchant)
      )
    ) {
      return { entry: candidate, reason: "attribute_fingerprint" };
    }
  }

  return null;
}

const CHANNEL_PRIORITY: Readonly<Record<EvidenceChannel, number>> = {
  manual: 3,
  email: 2,
  android_notification: 1,
};

/**
 * Picks the canonical merchant label when merging two evidences.
 * Preserves user-edited labels; otherwise prefers email's structured merchant over notifications.
 */
export function resolveMergedMerchant(
  existingMerchant: string,
  existingChannels: readonly EvidenceChannel[],
  incomingMerchant: string,
  incomingChannel: EvidenceChannel,
  userEdited: boolean
): string {
  if (userEdited) return existingMerchant;
  const maxExisting = existingChannels.reduce(
    (best, ch) => Math.max(best, CHANNEL_PRIORITY[ch]),
    0
  );
  const incomingScore = CHANNEL_PRIORITY[incomingChannel];
  if (incomingScore > maxExisting) {
    return incomingMerchant;
  }
  if (
    incomingScore === maxExisting &&
    incomingMerchant.trim().length > existingMerchant.trim().length
  ) {
    return incomingMerchant;
  }
  return existingMerchant;
}
