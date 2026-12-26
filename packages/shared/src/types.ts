export type EvidenceChannel = "android_notification" | "email" | "manual";

export type TransactionDirection = "out" | "in";

export type TransactionKind = "expense" | "transfer" | "income";

export type EntryStatus = "active" | "disputed";

export type RunwayHealthState =
  | "healthy"
  | "smoothing"
  | "eating_savings"
  | "payday";

export interface RawNotificationInput {
  id: string;
  packageName: string;
  title: string;
  text: string;
  bigText?: string | null;
  subText?: string | null;
  postedAt: string;
}

export interface RawEmailInput {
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
}

export interface ParsedSignal {
  handlerId: string;
  channel: EvidenceChannel;
  amount: number;
  currency: "IDR";
  direction: TransactionDirection;
  kind: TransactionKind;
  merchant: string;
  occurredAt: string;
  externalTxId?: string | null;
  sourcePocket?: string | null;
  destinationPocket?: string | null;
  rawSummary: string;
  rawPayload: string;
}

export type HandlerParseResult =
  | { status: "parsed"; signal: ParsedSignal }
  | { status: "ignored"; reason: string }
  | { status: "unparsed"; reason: string };

export interface SpendHandler {
  readonly id: string;
  readonly name: string;
  readonly description: string;
  readonly emailSenderAddresses: readonly string[];
  readonly androidPackageNames: readonly string[];
  matchesEmail(email: RawEmailInput): boolean;
  parseEmail(email: RawEmailInput): HandlerParseResult;
  matchesNotification(notif: RawNotificationInput): boolean;
  parseNotification(notif: RawNotificationInput): HandlerParseResult;
}

export interface CycleConfig {
  id: string;
  startDateKey: string; // YYYY-MM-DD (WIB)
  paydayDateKey: string; // YYYY-MM-DD (WIB)
  totalFunds: number;
  savingsTarget: number;
  createdAt: string;
  updatedAt: string;
  isActive: boolean;
}

export interface EntryEvidence {
  id: string;
  entryId: string;
  handlerId: string;
  channel: EvidenceChannel;
  externalTxId: string | null;
  amount: number;
  merchant: string;
  occurredAt: string;
  rawSummary: string;
  rawPayload: string;
  createdAt: string;
}

export interface SpendingEntry {
  id: string;
  cycleId: string;
  handlerId: string;
  direction: TransactionDirection;
  kind: TransactionKind;
  status: EntryStatus;
  amount: number;
  merchant: string;
  occurredAt: string;
  occurredDateKey: string; // YYYY-MM-DD (WIB)
  externalTxId: string | null;
  userEdited: boolean;
  note: string | null;
  createdAt: string;
  updatedAt: string;
  evidences?: EntryEvidence[];
}

export interface HandlerSignalLog {
  id: string;
  handlerId: string;
  channel: EvidenceChannel;
  outcome: "expense" | "transfer" | "income" | "ignored" | "unparsed";
  amount: number | null;
  merchant: string | null;
  reason: string | null;
  rawSummary: string;
  rawPayload: string;
  linkedEntryId: string | null;
  occurredAt: string;
  createdAt: string;
}

export interface RunwaySnapshot {
  cycleId: string;
  startDateKey: string;
  paydayDateKey: string;
  todayDateKey: string;
  totalFunds: number;
  savingsTarget: number;
  spendablePool: number;
  totalDays: number;
  daysRemainingInclToday: number;
  daysAfterToday: number;
  baselineDaily: number;
  spentBeforeToday: number;
  spentToday: number;
  totalSpent: number;
  todayAllowance: number;
  safeToSpendToday: number;
  remainingSpendable: number;
  eatingIntoSavings: number;
  remainingSavingsTarget: number;
  deficitBeyondTotal: number;
  futureDailyPace: number;
  futureDailyDelta: number;
  isPaydayReached: boolean;
  actualSaved: number;
  savingsShortfall: number;
  health: RunwayHealthState;
}
