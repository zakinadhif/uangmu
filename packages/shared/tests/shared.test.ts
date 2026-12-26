import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import { describe, it } from "node:test";
import PostalMime from "postal-mime";
import {
  HANDLER_REGISTRY,
  bankJagoHandler,
  buildGmailFilterSearchQuery,
  buildGmailFilterXml,
  computeEntryDailyImpact,
  computeRunwaySnapshot,
  diffWibDays,
  extractGmailForwardingVerification,
  findHandlerForEmail,
  findHandlerForNotification,
  findMatchingEntryForEvidence,
  formatIdr,
  formatWibDateLabel,
  getWibDateKey,
  merchantsMatch,
  parseIdrAmountString,
  resolveMergedMerchant,
  type CycleConfig,
  type EntryWithEvidences,
  type RawEmailInput,
  type RawNotificationInput,
  type SpendingEntry,
} from "../src/index";

const FIXTURES_DIR = path.resolve(process.cwd(), "tests/fixtures/emails");

async function loadFixtureEmail(fileName: string): Promise<RawEmailInput> {
  const raw = fs.readFileSync(path.join(FIXTURES_DIR, fileName), "utf8");
  const parsed = await PostalMime.parse(raw);
  return {
    id: `fix-${fileName}`,
    messageId: parsed.messageId ?? `<${fileName}@uangmu.test>`,
    fromAddress: parsed.from?.address ?? "",
    fromName: parsed.from?.name ?? null,
    toAddress: "receipts+demo@uangmu.local",
    subject: parsed.subject ?? null,
    emailDate: parsed.date ?? null,
    textBody: parsed.text ?? null,
    htmlBody: parsed.html ?? null,
    receivedAt: "2026-10-30T02:00:00.000Z",
  };
}

describe("Shared IDR & WIB helpers", () => {
  it("parses and formats Rupiah amounts cleanly", () => {
    assert.equal(parseIdrAmountString("22.900"), 22900);
    assert.equal(parseIdrAmountString("1.250.000,00"), 1250000);
    assert.equal(formatIdr(50000), "Rp 50.000");
    assert.equal(formatIdr(-2200), "-Rp 2.200");
    assert.equal(formatIdr(1500, { signed: true }), "+Rp 1.500");
    assert.equal(formatIdr(25000, { compact: true }), "Rp 25rb");
    assert.equal(formatIdr(1500000, { compact: true }), "Rp 1,5jt");
  });

  it("handles WIB calendar dates and labels", () => {
    assert.equal(getWibDateKey("2026-10-29T17:30:00.000Z"), "2026-10-30");
    assert.equal(diffWibDays("2026-10-01", "2026-10-25"), 24);
    assert.equal(formatWibDateLabel("2026-10-30", "2026-10-30"), "Hari ini");
    assert.equal(formatWibDateLabel("2026-10-29", "2026-10-30"), "Kemarin");
    assert.equal(formatWibDateLabel("2026-10-24", "2026-10-30"), "24 Okt");
  });
});

describe("Bank Jago Handler (Email EN & ID)", () => {
  it("registers bank-jago as the active handler", () => {
    assert.equal(HANDLER_REGISTRY.length, 1);
    assert.equal(HANDLER_REGISTRY[0].id, "bank-jago");
  });

  it("parses Jago QRIS payment fixture", async () => {
    const email = await loadFixtureEmail("jago_qris-payment.eml");
    assert.equal(findHandlerForEmail(email)?.id, "bank-jago");
    const result = bankJagoHandler.parseEmail(email);
    assert.equal(result.status, "parsed");
    if (result.status === "parsed") {
      assert.equal(result.signal.amount, 3000);
      assert.equal(result.signal.direction, "out");
      assert.equal(result.signal.kind, "expense");
      assert.equal(result.signal.merchant, "PRATAMA Photocopy & Print");
      assert.equal(result.signal.externalTxId, "339907724");
      assert.equal(result.signal.sourcePocket, "500000000001");
    }
  });

  it("classifies Jago pocket-to-pocket transfer fixture as transfer", async () => {
    const email = await loadFixtureEmail("jago_pocket-transfer.eml");
    const result = bankJagoHandler.parseEmail(email);
    assert.equal(result.status, "parsed");
    if (result.status === "parsed") {
      assert.equal(result.signal.amount, 100000);
      assert.equal(result.signal.direction, "out");
      assert.equal(result.signal.kind, "transfer");
      assert.equal(result.signal.merchant, "Main Pocket → GoPay Tabungan");
    }
  });

  it("classifies Jago incoming transfer fixture as income", async () => {
    const email = await loadFixtureEmail("jago_incoming-transfer.eml");
    const result = bankJagoHandler.parseEmail(email);
    assert.equal(result.status, "parsed");
    if (result.status === "parsed") {
      assert.equal(result.signal.amount, 250000);
      assert.equal(result.signal.direction, "in");
      assert.equal(result.signal.kind, "income");
      assert.equal(result.signal.merchant, "GoPay");
    }
  });

  it("parses Bahasa Indonesia Jago pocket move and payment emails", () => {
    const moveEmail: RawEmailInput = {
      id: "id-move",
      messageId: "<id-move@jago.com>",
      fromAddress: "noreply@jago.com",
      fromName: "Jago",
      toAddress: "receipts+demo@uangmu.local",
      subject: "Uang berpindah antar Kantong",
      emailDate: "Fri, 30 Oct 2026 02:00:00 GMT",
      textBody:
        "Halo JOHN DOE, Rp75.000 berhasil dipindahkan dari Kantong Utama ke Kantong Jajan.",
      htmlBody: null,
      receivedAt: "2026-10-30T02:00:01.000Z",
    };
    const moveRes = bankJagoHandler.parseEmail(moveEmail);
    assert.equal(moveRes.status, "parsed");
    if (moveRes.status === "parsed") {
      assert.equal(moveRes.signal.kind, "transfer");
      assert.equal(moveRes.signal.amount, 75000);
    }

    const incomeEmail: RawEmailInput = {
      id: "id-income",
      messageId: "<id-income@jago.com>",
      fromAddress: "noreply@jago.com",
      fromName: "Jago",
      toAddress: "receipts+demo@uangmu.local",
      subject: "Kantong Jago kamu menerima sejumlah uang dari BUDI",
      emailDate: "Fri, 30 Oct 2026 03:00:00 GMT",
      textBody:
        "Halo JOHN DOE, Kantong Jago kamu telah menerima Rp500.000 dari BUDI.",
      htmlBody: null,
      receivedAt: "2026-10-30T03:00:01.000Z",
    };
    const incomeRes = bankJagoHandler.parseEmail(incomeEmail);
    assert.equal(incomeRes.status, "parsed");
    if (incomeRes.status === "parsed") {
      assert.equal(incomeRes.signal.kind, "income");
      assert.equal(incomeRes.signal.direction, "in");
      assert.equal(incomeRes.signal.amount, 500000);
    }
  });
});

describe("Bank Jago Handler (Android Notifications EN & ID)", () => {
  const baseNotif = (title: string, text: string): RawNotificationInput => ({
    id: `n-${Math.random()}`,
    packageName: "com.jago.digitalBanking",
    title,
    text,
    postedAt: "2026-10-30T05:00:00.000Z",
  });

  it("matches Bank Jago package names", () => {
    assert.equal(
      findHandlerForNotification(baseNotif("Test", "Body"))?.id,
      "bank-jago"
    );
    assert.equal(
      findHandlerForNotification({
        ...baseNotif("Test", "Body"),
        packageName: "com.whatsapp",
      }),
      null
    );
  });

  it("parses EN & ID QRIS/outgoing notifications as expense", () => {
    const en = bankJagoHandler.parseNotification(
      baseNotif("Payment successful", "You paid Rp 25.000 to KOPI KENANGAN.")
    );
    assert.equal(en.status, "parsed");
    if (en.status === "parsed") {
      assert.equal(en.signal.kind, "expense");
      assert.equal(en.signal.amount, 25000);
      assert.equal(en.signal.merchant, "KOPI KENANGAN");
    }

    const id = bankJagoHandler.parseNotification(
      baseNotif("Pembayaran berhasil", "Pembayaran Rp 18.500 ke WARTEG BAHARI.")
    );
    assert.equal(id.status, "parsed");
    if (id.status === "parsed") {
      assert.equal(id.signal.kind, "expense");
      assert.equal(id.signal.amount, 18500);
      assert.equal(id.signal.merchant, "WARTEG BAHARI");
    }
  });

  it("classifies pocket moves & e-wallet top-ups as transfer", () => {
    const pocket = bankJagoHandler.parseNotification(
      baseNotif(
        "Uang berpindah",
        "Rp 100.000 dipindahkan dari Kantong Utama ke Kantong Harian."
      )
    );
    assert.equal(pocket.status, "parsed");
    if (pocket.status === "parsed") {
      assert.equal(pocket.signal.kind, "transfer");
      assert.equal(pocket.signal.amount, 100000);
    }

    const topup = bankJagoHandler.parseNotification(
      baseNotif("Pembayaran berhasil", "Pembayaran Rp 50.000 ke GoPay.")
    );
    assert.equal(topup.status, "parsed");
    if (topup.status === "parsed") {
      assert.equal(topup.signal.kind, "transfer");
    }
  });

  it("ignores OTP, login, and promo notifications", () => {
    const otp = bankJagoHandler.parseNotification(
      baseNotif("Kode OTP", "Jangan bagikan kode verifikasi 123456.")
    );
    assert.equal(otp.status, "ignored");
  });
});

describe("Non-timing 1-to-1 Attribute Fingerprint Reconciliation", () => {
  const existingNotifEntry: EntryWithEvidences = {
    id: "entry-1",
    cycleId: "cycle-1",
    handlerId: "bank-jago",
    direction: "out",
    kind: "expense",
    status: "active",
    amount: 25000,
    merchant: "Kopi Kenangan",
    occurredAt: "2026-10-30T05:00:00.000Z",
    occurredDateKey: "2026-10-30",
    externalTxId: null,
    userEdited: false,
    note: null,
    createdAt: "2026-10-30T05:00:00.000Z",
    updatedAt: "2026-10-30T05:00:00.000Z",
    evidences: [
      {
        id: "ev-1",
        entryId: "entry-1",
        handlerId: "bank-jago",
        channel: "android_notification",
        externalTxId: null,
        amount: 25000,
        merchant: "Kopi Kenangan",
        occurredAt: "2026-10-30T05:00:00.000Z",
        rawSummary: "Notif",
        rawPayload: "{}",
        createdAt: "2026-10-30T05:00:00.000Z",
      },
    ],
  };

  it("matches delayed email to notification regardless of arrival time", () => {
    assert.equal(merchantsMatch("Kopi Kenangan", "KOPI KENANGAN RUKO"), true);
    const match = findMatchingEntryForEvidence(
      {
        cycleId: "cycle-1",
        handlerId: "bank-jago",
        channel: "email",
        direction: "out",
        kind: "expense",
        amount: 25000,
        merchant: "KOPI KENANGAN RUKO",
      },
      [existingNotifEntry]
    );
    assert.equal(match?.entry.id, "entry-1");
    assert.equal(match?.reason, "attribute_fingerprint");

    assert.equal(
      resolveMergedMerchant(
        "Kopi Kenangan",
        ["android_notification"],
        "KOPI KENANGAN RUKO",
        "email",
        false
      ),
      "KOPI KENANGAN RUKO"
    );
  });

  it("never merges two evidences from the same channel", () => {
    const match = findMatchingEntryForEvidence(
      {
        cycleId: "cycle-1",
        handlerId: "bank-jago",
        channel: "android_notification",
        direction: "out",
        kind: "expense",
        amount: 25000,
        merchant: "Kopi Kenangan",
      },
      [existingNotifEntry]
    );
    assert.equal(match, null);
  });

  it("matches by externalTxId with priority 1", () => {
    const entryWithRef: EntryWithEvidences = {
      ...existingNotifEntry,
      id: "entry-ref",
      externalTxId: "TX-9988",
      merchant: "Merchant Singkat",
      evidences: [
        {
          ...existingNotifEntry.evidences[0],
          entryId: "entry-ref",
          externalTxId: "TX-9988",
        },
      ],
    };
    const match = findMatchingEntryForEvidence(
      {
        cycleId: "cycle-1",
        handlerId: "bank-jago",
        channel: "email",
        direction: "out",
        kind: "expense",
        amount: 25000,
        merchant: "PT. Nama Berbeda Total",
        externalTxId: "TX-9988",
      },
      [entryWithRef]
    );
    assert.equal(match?.entry.id, "entry-ref");
    assert.equal(match?.reason, "external_tx_id");
  });
});

describe("Runway & Target Tabungan Math", () => {
  const cycle: CycleConfig = {
    id: "c1",
    startDateKey: "2026-10-01",
    paydayDateKey: "2026-10-11", // 10 days
    totalFunds: 1_000_000,
    savingsTarget: 200_000, // spendable pool = 800_000, baseline = 80_000/day
    createdAt: "2026-10-01T00:00:00.000Z",
    updatedAt: "2026-10-01T00:00:00.000Z",
    isActive: true,
  };

  const makeEntry = (
    id: string,
    amount: number,
    dateKey: string,
    kind: SpendingEntry["kind"] = "expense",
    status: SpendingEntry["status"] = "active"
  ): SpendingEntry => ({
    id,
    cycleId: "c1",
    handlerId: "bank-jago",
    direction: kind === "income" ? "in" : "out",
    kind,
    status,
    amount,
    merchant: `Merchant ${id}`,
    occurredAt: `${dateKey}T05:00:00.000Z`,
    occurredDateKey: dateKey,
    externalTxId: null,
    userEdited: false,
    note: null,
    createdAt: `${dateKey}T05:00:00.000Z`,
    updatedAt: `${dateKey}T05:00:00.000Z`,
  });

  it("ignores transfers, income, and disputed entries while smoothing overspend", () => {
    const entries = [
      makeEntry("1", 180_000, "2026-10-01", "expense", "active"),
      makeEntry("2", 500_000, "2026-10-01", "transfer", "active"),
      makeEntry("3", 300_000, "2026-10-01", "income", "active"),
      makeEntry("4", 999_000, "2026-10-01", "expense", "disputed"),
    ];
    const snap = computeRunwaySnapshot(cycle, entries, "2026-10-01");
    assert.equal(snap.spendablePool, 800_000);
    assert.equal(snap.baselineDaily, 80_000);
    assert.equal(snap.todayAllowance, 80_000);
    assert.equal(snap.safeToSpendToday, -100_000);
    assert.equal(snap.remainingSpendable, 620_000);
    assert.equal(snap.daysAfterToday, 9);
    assert.equal(snap.futureDailyPace, Math.round(620_000 / 9));
    assert.equal(snap.health, "smoothing");
    assert.equal(computeEntryDailyImpact(100_000, "2026-10-01", "2026-10-11"), 10_000);
  });

  it("visibly eats into Target Tabungan when spendable pool is exhausted", () => {
    const entries = [makeEntry("1", 850_000, "2026-10-05")];
    const snap = computeRunwaySnapshot(cycle, entries, "2026-10-05");
    assert.equal(snap.remainingSpendable, -50_000);
    assert.equal(snap.eatingIntoSavings, 50_000);
    assert.equal(snap.remainingSavingsTarget, 150_000);
    assert.equal(snap.futureDailyPace, 0);
    assert.equal(snap.health, "eating_savings");
  });

  it("summarizes actual saved vs target on payday", () => {
    const entries = [makeEntry("1", 720_000, "2026-10-04")];
    const snap = computeRunwaySnapshot(cycle, entries, "2026-10-11");
    assert.equal(snap.isPaydayReached, true);
    assert.equal(snap.actualSaved, 280_000);
    assert.equal(snap.savingsShortfall, 0);
    assert.equal(snap.health, "payday");
  });
});

describe("Gmail Filter Helpers", () => {
  it("builds Gmail query and XML with Uangmu title", () => {
    const query = buildGmailFilterSearchQuery(["noreply@jago.com"]);
    assert.equal(query, "from:(noreply@jago.com)");
    const xml = buildGmailFilterXml({
      senderAddresses: ["noreply@jago.com"],
      forwardTo: "receipts+abc@uangmu.local",
      updatedAt: "2026-10-30T00:00:00.000Z",
    });
    assert.ok(xml.includes("Uangmu Receipt Auto-Forwarding"));
    assert.ok(xml.includes("receipts+abc@uangmu.local"));
  });

  it("extracts Gmail forwarding verification code", () => {
    const info = extractGmailForwardingVerification({
      fromAddress: "forwarding-noreply@google.com",
      toAddress: "receipts+abc@uangmu.local",
      subject: "Gmail Forwarding Confirmation (#123456789)",
      textBody:
        "alice@example.com has requested to automatically forward mail to receipts+abc@uangmu.local. Confirmation code: 123456789",
    });
    assert.equal(info?.confirmationCode, "123456789");
    assert.equal(info?.requestingEmail, "alice@example.com");
  });
});
