import React, { useCallback, useEffect, useMemo, useState } from "react";
import { ActivityIndicator, AppState, StyleSheet, View } from "react-native";
import * as Crypto from "expo-crypto";
import { StatusBar } from "expo-status-bar";
import { SafeAreaProvider } from "react-native-safe-area-context";
import {
  addWibDays,
  computeRunwaySnapshot,
  getAllRegisteredAndroidPackages,
  getWibDateKey,
  type CycleConfig,
  type EntryEvidence,
  type HandlerSignalLog,
  type SpendingEntry,
} from "@uangmu/shared";
import { EntryDetailSheet } from "./src/components/EntryDetailSheet";
import { ManualSpendSheet } from "./src/components/ManualSpendSheet";
import {
  clearAllSignalLogs,
  createActiveCycle,
  deleteSignalLog,
  deleteSpendingEntry,
  getActiveCycle,
  getSetting,
  initDb,
  isHandlerEnabled,
  listCycleEntriesWithEvidences,
  listSignalLogs,
  setEntryStatus,
  setHandlerEnabled,
  setSetting,
  unmergeEvidenceIntoNewEntry,
  updateCycle,
  updateEntryDetails,
} from "./src/lib/db";
import {
  KEY_REALITY_CHECK_ENABLED,
  ingestNotification,
  ingestPulledEmail,
  recordManualSpend,
} from "./src/lib/ingestion";
import {
  drainPendingNotifications,
  isNotificationAccessEnabled,
  openNotificationAccessSettings,
  setAllowedNotificationPackages,
  subscribeToNotifications,
} from "./src/lib/notification-listener";
import {
  loadPairedInboxState,
  pairNewInbox,
  pullInboxEmails,
  type PairedInboxState,
  type WorkerEmailDto,
} from "./src/lib/worker-client";
import { HomeScreen } from "./src/screens/HomeScreen";
import { OnboardingScreen } from "./src/screens/OnboardingScreen";
import { SettingsScreen } from "./src/screens/SettingsScreen";
import { SignalLogsScreen } from "./src/screens/SignalLogsScreen";
import { UANGMU_COLORS } from "./src/theme/uangmu";

type ActiveScreen = "home" | "settings" | "logs";
type FeedEntry = SpendingEntry & { evidences: EntryEvidence[] };

export default function App() {
  const [initializing, setInitializing] = useState(true);
  const [screen, setScreen] = useState<ActiveScreen>("home");
  const [cycle, setCycle] = useState<CycleConfig | null>(null);
  const [entries, setEntries] = useState<FeedEntry[]>([]);
  const [logs, setLogs] = useState<HandlerSignalLog[]>([]);
  const [selectedEntryId, setSelectedEntryId] = useState<string | null>(null);
  const selectedEntry = useMemo(
    () =>
      selectedEntryId
        ? entries.find((e) => e.id === selectedEntryId) ?? null
        : null,
    [entries, selectedEntryId]
  );
  const [manualSheetOpen, setManualSheetOpen] = useState(false);
  const [refreshing, setRefreshing] = useState(false);
  const [jagoEnabled, setJagoEnabled] = useState(true);
  const [realityCheckEnabled, setRealityCheckEnabled] = useState(false);
  const [notifAccessEnabled, setNotifAccessEnabled] = useState(false);
  const [pairedInbox, setPairedInbox] = useState<PairedInboxState>({
    workerBaseUrl: "https://finci.web.id",
    inboxId: null,
    aliasEmail: null,
    lastSyncIso: null,
    gmailFilterQuery: null,
    gmailFilterXml: null,
    lastVerificationCode: null,
    hasToken: false,
  });

  const reloadData = useCallback(async () => {
    const [activeCycle, jagoFlag, rcFlag, inbox, access] = await Promise.all([
      getActiveCycle(),
      isHandlerEnabled("bank-jago"),
      getSetting(KEY_REALITY_CHECK_ENABLED),
      loadPairedInboxState(),
      isNotificationAccessEnabled(),
    ]);
    setCycle(activeCycle);
    setJagoEnabled(jagoFlag);
    setRealityCheckEnabled(rcFlag === "1");
    setPairedInbox(inbox);
    setNotifAccessEnabled(access);

    if (activeCycle) {
      const cycleEntries = await listCycleEntriesWithEvidences(activeCycle.id);
      setEntries(cycleEntries);
    } else {
      setEntries([]);
    }
    const signalLogs = await listSignalLogs(150);
    setLogs(signalLogs);
  }, []);

  const drainAndSync = useCallback(async () => {
    const pending = await drainPendingNotifications();
    for (const notif of pending) {
      await ingestNotification(notif);
    }
    try {
      const pulled = await pullInboxEmails();
      if (pulled) {
        for (const email of pulled.emails) {
          await ingestPulledEmail(email);
        }
      }
    } catch {
      // Offline or worker unreachable — non-fatal
    }
    await reloadData();
  }, [reloadData]);

  useEffect(() => {
    let mounted = true;
    (async () => {
      await initDb();
      await setAllowedNotificationPackages(getAllRegisteredAndroidPackages());
      if (!mounted) return;
      await drainAndSync();
      if (mounted) setInitializing(false);
    })();
    return () => {
      mounted = false;
    };
  }, [drainAndSync]);

  useEffect(() => {
    const sub = subscribeToNotifications((notif) => {
      void ingestNotification(notif).then(() => reloadData());
    });
    const appStateSub = AppState.addEventListener("change", (state) => {
      if (state === "active") {
        void drainAndSync();
      }
    });
    return () => {
      sub?.remove();
      appStateSub.remove();
    };
  }, [drainAndSync, reloadData]);

  const handleRefresh = useCallback(async () => {
    setRefreshing(true);
    try {
      await drainAndSync();
    } finally {
      setRefreshing(false);
    }
  }, [drainAndSync]);

  const handleCompleteOnboarding = async (input: {
    totalFunds: number;
    savingsTarget: number;
    paydayDateKey: string;
  }) => {
    await createActiveCycle({
      id: Crypto.randomUUID(),
      startDateKey: getWibDateKey(),
      paydayDateKey: input.paydayDateKey,
      totalFunds: input.totalFunds,
      savingsTarget: input.savingsTarget,
    });
    await reloadData();
  };

  const handleStartFreshCycle = async () => {
    if (!cycle) return;
    await createActiveCycle({
      id: Crypto.randomUUID(),
      startDateKey: getWibDateKey(),
      paydayDateKey: addWibDays(getWibDateKey(), 30),
      totalFunds: cycle.totalFunds,
      savingsTarget: cycle.savingsTarget,
    });
    setScreen("home");
    await reloadData();
  };

  const handleSimulate = async (
    kind: "qris_notif" | "qris_email" | "pocket_move" | "incoming"
  ) => {
    const now = new Date().toISOString();
    if (kind === "qris_notif") {
      await ingestNotification({
        id: Crypto.randomUUID(),
        packageName: "com.jago.digitalBanking",
        title: "Pembayaran berhasil",
        text: "Pembayaran Rp 25.000 ke KOPI KENANGAN.",
        postedAt: now,
      });
    } else if (kind === "qris_email") {
      const dto: WorkerEmailDto = {
        id: Crypto.randomUUID(),
        messageId: `<sim-${Crypto.randomUUID()}@jago.com>`,
        fromAddress: "noreply@jago.com",
        fromName: "Jago",
        toAddress: pairedInbox.aliasEmail ?? "receipts+sim@uangmu.local",
        subject: "You have made a payment to KOPI KENANGAN RUKO",
        emailDate: now,
        textBody:
          "Assalamu'alaikum JOHN DOE, Amount Rp 25.000 To KOPI KENANGAN RUKO",
        htmlBody: null,
        receivedAt: now,
        isGmailVerification: false,
        verificationCode: null,
        verificationUrl: null,
        parsedHandlerId: "bank-jago",
        parseStatus: "parsed",
        parseError: null,
        parsedSignal: {
          handlerId: "bank-jago",
          channel: "email",
          amount: 25000,
          currency: "IDR",
          direction: "out",
          kind: "expense",
          merchant: "KOPI KENANGAN RUKO",
          occurredAt: now,
          rawSummary: "Email struk · KOPI KENANGAN RUKO",
          rawPayload: JSON.stringify(
            { from: "noreply@jago.com", amount: 25000, to: "KOPI KENANGAN RUKO" },
            null,
            2
          ),
        },
      };
      await ingestPulledEmail(dto);
    } else if (kind === "pocket_move") {
      await ingestNotification({
        id: Crypto.randomUUID(),
        packageName: "com.jago.digitalBanking",
        title: "Uang berpindah",
        text: "Rp 100.000 dipindahkan dari Kantong Utama ke Kantong Harian.",
        postedAt: now,
      });
    } else {
      await ingestNotification({
        id: Crypto.randomUUID(),
        packageName: "com.jago.digitalBanking",
        title: "Uang masuk",
        text: "Kamu menerima Rp 250.000 dari GoPay.",
        postedAt: now,
      });
    }
    await reloadData();
  };

  if (initializing) {
    return (
      <SafeAreaProvider>
        <View style={styles.loading}>
          <ActivityIndicator size="small" color={UANGMU_COLORS.ink} />
        </View>
      </SafeAreaProvider>
    );
  }

  return (
    <SafeAreaProvider>
      <StatusBar style="dark" />
      {!cycle ? (
        <OnboardingScreen
          notificationAccessEnabled={notifAccessEnabled}
          aliasEmail={pairedInbox.aliasEmail}
          onRequestNotificationAccess={async () => {
            await openNotificationAccessSettings();
          }}
          onPairWorker={async () => {
            await pairNewInbox();
            await reloadData();
          }}
          onComplete={handleCompleteOnboarding}
        />
      ) : screen === "settings" ? (
        <SettingsScreen
          cycle={cycle}
          jagoEnabled={jagoEnabled}
          realityCheckEnabled={realityCheckEnabled}
          notificationAccessEnabled={notifAccessEnabled}
          pairedInbox={pairedInbox}
          onBack={() => setScreen("home")}
          onOpenSignalLogs={() => setScreen("logs")}
          onSaveCycle={async (updates) => {
            await updateCycle(cycle.id, updates);
            await reloadData();
          }}
          onStartFreshCycle={handleStartFreshCycle}
          onToggleJago={async (enabled) => {
            await setHandlerEnabled("bank-jago", enabled);
            await reloadData();
          }}
          onToggleRealityCheck={async (enabled) => {
            await setSetting(KEY_REALITY_CHECK_ENABLED, enabled ? "1" : "0");
            await reloadData();
          }}
          onOpenNotificationSettings={async () => {
            await openNotificationAccessSettings();
          }}
          onPairWorker={async (url) => {
            await pairNewInbox(url);
            await reloadData();
          }}
          onSyncEmails={async () => {
            const pulled = await pullInboxEmails();
            if (pulled) {
              for (const email of pulled.emails) {
                await ingestPulledEmail(email);
              }
            }
            await reloadData();
          }}
        />
      ) : screen === "logs" ? (
        <SignalLogsScreen
          logs={logs}
          onBack={() => setScreen("settings")}
          onSimulate={handleSimulate}
          onDeleteLog={async (logId, deleteLinkedEntry) => {
            await deleteSignalLog(logId, deleteLinkedEntry);
            await reloadData();
          }}
          onClearAllLogs={async () => {
            await clearAllSignalLogs();
            await reloadData();
          }}
        />
      ) : (
        <HomeScreen
          snapshot={computeRunwaySnapshot(cycle, entries, getWibDateKey())}
          entries={entries}
          refreshing={refreshing}
          onRefresh={() => void handleRefresh()}
          onOpenSettings={() => setScreen("settings")}
          onOpenManualSpend={() => setManualSheetOpen(true)}
          onSelectEntry={(entry) => setSelectedEntryId(entry.id)}
          onStartNewCycle={() => void handleStartFreshCycle()}
        />
      )}

      {cycle && (
        <>
          <ManualSpendSheet
            visible={manualSheetOpen}
            onClose={() => setManualSheetOpen(false)}
            onSave={async (input) => {
              await recordManualSpend(input);
              await reloadData();
            }}
          />
          <EntryDetailSheet
            entry={selectedEntry}
            paydayDateKey={cycle.paydayDateKey}
            onClose={() => setSelectedEntryId(null)}
            onToggleDispute={async (entryId, nextStatus) => {
              await setEntryStatus(entryId, nextStatus);
              await reloadData();
            }}
            onSaveEdit={async (entryId, updates) => {
              await updateEntryDetails(entryId, updates);
              await reloadData();
            }}
            onUnmergeEvidence={async (ev) => {
              await unmergeEvidenceIntoNewEntry({
                evidenceId: ev.id,
                newEntryId: Crypto.randomUUID(),
                occurredDateKey: getWibDateKey(ev.occurredAt),
              });
              await reloadData();
            }}
            onDeleteEntry={async (entryId) => {
              await deleteSpendingEntry(entryId);
              setSelectedEntryId(null);
              await reloadData();
            }}
          />
        </>
      )}
    </SafeAreaProvider>
  );
}

const styles = StyleSheet.create({
  loading: {
    flex: 1,
    backgroundColor: UANGMU_COLORS.background,
    justifyContent: "center",
    alignItems: "center",
  },
});
