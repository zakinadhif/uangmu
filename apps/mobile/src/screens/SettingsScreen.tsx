import React, { useState } from "react";
import {
  Alert,
  Pressable,
  ScrollView,
  StyleSheet,
  Switch,
  Text,
  TextInput,
  View,
} from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";
import type { CycleConfig } from "@uangmu/shared";
import type { PairedInboxState } from "../lib/worker-client";
import { UANGMU_COLORS, UANGMU_RADIUS, UANGMU_SPACING } from "../theme/uangmu";

interface SettingsScreenProps {
  cycle: CycleConfig;
  jagoEnabled: boolean;
  realityCheckEnabled: boolean;
  notificationAccessEnabled: boolean;
  pairedInbox: PairedInboxState;
  onBack: () => void;
  onOpenSignalLogs: () => void;
  onSaveCycle: (updates: {
    totalFunds: number;
    savingsTarget: number;
    paydayDateKey: string;
  }) => Promise<void>;
  onStartFreshCycle: () => Promise<void>;
  onToggleJago: (enabled: boolean) => Promise<void>;
  onToggleRealityCheck: (enabled: boolean) => Promise<void>;
  onOpenNotificationSettings: () => Promise<void>;
  onPairWorker: (workerUrl: string) => Promise<void>;
  onSyncEmails: () => Promise<void>;
}

export function SettingsScreen({
  cycle,
  jagoEnabled,
  realityCheckEnabled,
  notificationAccessEnabled,
  pairedInbox,
  onBack,
  onOpenSignalLogs,
  onSaveCycle,
  onStartFreshCycle,
  onToggleJago,
  onToggleRealityCheck,
  onOpenNotificationSettings,
  onPairWorker,
  onSyncEmails,
}: SettingsScreenProps) {
  const [totalFundsText, setTotalFundsText] = useState(String(cycle.totalFunds));
  const [savingsTargetText, setSavingsTargetText] = useState(
    String(cycle.savingsTarget)
  );
  const [paydayDateKey, setPaydayDateKey] = useState(cycle.paydayDateKey);
  const [workerUrl, setWorkerUrl] = useState(pairedInbox.workerBaseUrl);
  const [syncing, setSyncing] = useState(false);

  const handleSaveCycle = async () => {
    const totalFunds = Number.parseInt(totalFundsText.replace(/\D/g, ""), 10) || 0;
    const savingsTarget =
      Number.parseInt(savingsTargetText.replace(/\D/g, ""), 10) || 0;
    if (totalFunds <= 0 || !/^\d{4}-\d{2}-\d{2}$/.test(paydayDateKey.trim())) {
      Alert.alert("Data belum valid", "Periksa nominal dana dan format tanggal YYYY-MM-DD.");
      return;
    }
    await onSaveCycle({
      totalFunds,
      savingsTarget: Math.min(savingsTarget, totalFunds),
      paydayDateKey: paydayDateKey.trim(),
    });
    Alert.alert("Tersimpan", "Pengaturan siklus diperbarui.");
  };

  const handleSync = async () => {
    setSyncing(true);
    try {
      await onSyncEmails();
      Alert.alert("Selesai", "Sinkronisasi email selesai.");
    } catch (err) {
      Alert.alert(
        "Gagal sinkron",
        err instanceof Error ? err.message : "Periksa alamat worker."
      );
    } finally {
      setSyncing(false);
    }
  };

  return (
    <SafeAreaView style={styles.container}>
      <View style={styles.topBar}>
        <Pressable onPress={onBack} hitSlop={10}>
          <Text style={styles.backText}>← Kembali</Text>
        </Pressable>
        <Text style={styles.title}>Pengaturan</Text>
        <View style={{ width: 64 }} />
      </View>

      <ScrollView contentContainerStyle={styles.content}>
        <Text style={styles.sectionTitle}>Siklus & Target Tabungan</Text>
        <View style={styles.card}>
          <Text style={styles.label}>Total Dana Siklus (Rp)</Text>
          <TextInput
            style={styles.input}
            keyboardType="number-pad"
            value={totalFundsText}
            onChangeText={(t) => setTotalFundsText(t.replace(/\D/g, ""))}
          />
          <Text style={styles.label}>Target Tabungan (Rp)</Text>
          <TextInput
            style={styles.input}
            keyboardType="number-pad"
            value={savingsTargetText}
            onChangeText={(t) => setSavingsTargetText(t.replace(/\D/g, ""))}
          />
          <Text style={styles.label}>Tanggal Gajian (YYYY-MM-DD WIB)</Text>
          <TextInput
            style={styles.input}
            value={paydayDateKey}
            onChangeText={setPaydayDateKey}
            placeholder="2026-11-25"
          />
          <Pressable
            style={styles.primaryBtn}
            onPress={() => void handleSaveCycle()}
          >
            <Text style={styles.primaryBtnText}>Simpan siklus</Text>
          </Pressable>
          <Pressable
            style={styles.outlineBtn}
            onPress={() => void onStartFreshCycle()}
          >
            <Text style={styles.outlineBtnText}>Mulai siklus baru hari ini</Text>
          </Pressable>
        </View>

        <Text style={styles.sectionTitle}>Handler Terpasang</Text>
        <View style={styles.card}>
          <View style={styles.switchRow}>
            <View style={{ flex: 1, paddingRight: 12 }}>
              <Text style={styles.itemTitle}>Bank Jago</Text>
              <Text style={styles.itemDesc}>
                Notifikasi Android & email struk (EN & ID)
              </Text>
            </View>
            <Switch
              value={jagoEnabled}
              onValueChange={(v) => void onToggleJago(v)}
              trackColor={{ false: UANGMU_COLORS.border, true: UANGMU_COLORS.ink }}
            />
          </View>

          <View style={styles.divider} />

          <View style={styles.rowBetween}>
            <Text style={styles.itemDesc}>Akses Notifikasi Android</Text>
            <Text
              style={[
                styles.statusBadge,
                {
                  color: notificationAccessEnabled
                    ? UANGMU_COLORS.healthy
                    : UANGMU_COLORS.smoothing,
                },
              ]}
            >
              {notificationAccessEnabled ? "Aktif" : "Nonaktif"}
            </Text>
          </View>
          <Pressable
            style={styles.outlineBtn}
            onPress={() => void onOpenNotificationSettings()}
          >
            <Text style={styles.outlineBtnText}>Buka akses notifikasi sistem</Text>
          </Pressable>

          <View style={styles.divider} />

          <Text style={styles.label}>URL Cloudflare Worker</Text>
          <TextInput
            style={styles.input}
            value={workerUrl}
            onChangeText={setWorkerUrl}
            autoCapitalize="none"
            placeholder="http://10.0.2.2:8787"
          />

          {pairedInbox.aliasEmail ? (
            <View style={styles.aliasBox}>
              <Text style={styles.aliasLabel}>Alamat penerusan email</Text>
              <Text style={styles.aliasValue} selectable>
                {pairedInbox.aliasEmail}
              </Text>
              {pairedInbox.gmailFilterQuery && (
                <Text style={styles.filterQuery} selectable>
                  Filter Gmail: {pairedInbox.gmailFilterQuery}
                </Text>
              )}
              {pairedInbox.lastVerificationCode && (
                <Text style={styles.verifCode}>
                  Kode verifikasi Gmail: {pairedInbox.lastVerificationCode}
                </Text>
              )}
            </View>
          ) : null}

          <View style={styles.btnRow}>
            <Pressable
              style={[styles.outlineBtn, { flex: 1 }]}
              onPress={() =>
                void onPairWorker(workerUrl).catch((err) =>
                  Alert.alert(
                    "Gagal pairing",
                    err instanceof Error ? err.message : "Terjadi kesalahan"
                  )
                )
              }
            >
              <Text style={styles.outlineBtnText}>
                {pairedInbox.aliasEmail ? "Pair ulang" : "Pasangkan inbox"}
              </Text>
            </Pressable>
            <Pressable
              style={[styles.primaryBtn, { flex: 1, marginTop: 10 }]}
              disabled={!pairedInbox.hasToken || syncing}
              onPress={() => void handleSync()}
            >
              <Text style={styles.primaryBtnText}>
                {syncing ? "Sinkron..." : "Sinkron email"}
              </Text>
            </Pressable>
          </View>
        </View>

        <Text style={styles.sectionTitle}>Perilaku</Text>
        <View style={styles.card}>
          <View style={styles.switchRow}>
            <View style={{ flex: 1, paddingRight: 12 }}>
              <Text style={styles.itemTitle}>Notifikasi realita (opsional)</Text>
              <Text style={styles.itemDesc}>
                Kirim pengingat dampak harian sesaat setelah pengeluaran tercatat.
              </Text>
            </View>
            <Switch
              value={realityCheckEnabled}
              onValueChange={(v) => void onToggleRealityCheck(v)}
              trackColor={{ false: UANGMU_COLORS.border, true: UANGMU_COLORS.ink }}
            />
          </View>
        </View>

        <Pressable style={styles.logLinkCard} onPress={onOpenSignalLogs}>
          <View>
            <Text style={styles.itemTitle}>Log Sinyal & Transfer</Text>
            <Text style={styles.itemDesc}>
              Lihat pindah kantong, uang masuk, log diabaikan, dan simulator uji.
            </Text>
          </View>
          <Text style={styles.chevron}>→</Text>
        </Pressable>
      </ScrollView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
    backgroundColor: UANGMU_COLORS.background,
  },
  topBar: {
    flexDirection: "row",
    justifyContent: "space-between",
    alignItems: "center",
    paddingHorizontal: UANGMU_SPACING.xl,
    paddingVertical: UANGMU_SPACING.md,
    borderBottomWidth: 1,
    borderBottomColor: UANGMU_COLORS.border,
  },
  backText: {
    fontSize: 14,
    fontWeight: "600",
    color: UANGMU_COLORS.ink,
  },
  title: {
    fontSize: 16,
    fontWeight: "700",
    color: UANGMU_COLORS.ink,
  },
  content: {
    paddingHorizontal: UANGMU_SPACING.xl,
    paddingVertical: UANGMU_SPACING.lg,
    paddingBottom: UANGMU_SPACING.xxl,
  },
  sectionTitle: {
    fontSize: 12,
    fontWeight: "700",
    color: UANGMU_COLORS.inkSubtle,
    textTransform: "uppercase",
    letterSpacing: 0.7,
    marginTop: UANGMU_SPACING.md,
    marginBottom: UANGMU_SPACING.sm,
  },
  card: {
    borderWidth: 1,
    borderColor: UANGMU_COLORS.border,
    borderRadius: UANGMU_RADIUS.lg,
    padding: UANGMU_SPACING.lg,
    marginBottom: UANGMU_SPACING.md,
  },
  label: {
    fontSize: 12,
    fontWeight: "600",
    color: UANGMU_COLORS.inkMuted,
    marginTop: 8,
    marginBottom: 4,
  },
  input: {
    borderWidth: 1,
    borderColor: UANGMU_COLORS.border,
    borderRadius: UANGMU_RADIUS.sm,
    paddingHorizontal: 12,
    paddingVertical: 10,
    fontSize: 14,
    color: UANGMU_COLORS.ink,
  },
  switchRow: {
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "space-between",
  },
  rowBetween: {
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "space-between",
  },
  itemTitle: {
    fontSize: 15,
    fontWeight: "700",
    color: UANGMU_COLORS.ink,
  },
  itemDesc: {
    fontSize: 12,
    color: UANGMU_COLORS.inkMuted,
    marginTop: 2,
    lineHeight: 17,
  },
  statusBadge: {
    fontSize: 12,
    fontWeight: "700",
  },
  divider: {
    height: 1,
    backgroundColor: UANGMU_COLORS.border,
    marginVertical: UANGMU_SPACING.md,
  },
  aliasBox: {
    marginTop: UANGMU_SPACING.md,
    padding: UANGMU_SPACING.md,
    backgroundColor: UANGMU_COLORS.surface,
    borderRadius: UANGMU_RADIUS.sm,
  },
  aliasLabel: {
    fontSize: 11,
    color: UANGMU_COLORS.inkSubtle,
    fontWeight: "600",
  },
  aliasValue: {
    fontSize: 13,
    fontWeight: "700",
    color: UANGMU_COLORS.ink,
    marginTop: 2,
  },
  filterQuery: {
    fontSize: 11,
    color: UANGMU_COLORS.inkMuted,
    marginTop: 6,
    fontFamily: "monospace",
  },
  verifCode: {
    fontSize: 12,
    fontWeight: "700",
    color: UANGMU_COLORS.payday,
    marginTop: 6,
  },
  btnRow: {
    flexDirection: "row",
    gap: 8,
  },
  primaryBtn: {
    marginTop: UANGMU_SPACING.md,
    backgroundColor: UANGMU_COLORS.ink,
    borderRadius: UANGMU_RADIUS.md,
    paddingVertical: 12,
    alignItems: "center",
  },
  primaryBtnText: {
    color: "#FFFFFF",
    fontSize: 13,
    fontWeight: "700",
  },
  outlineBtn: {
    marginTop: 10,
    borderWidth: 1,
    borderColor: UANGMU_COLORS.borderStrong,
    borderRadius: UANGMU_RADIUS.md,
    paddingVertical: 11,
    alignItems: "center",
  },
  outlineBtnText: {
    color: UANGMU_COLORS.ink,
    fontSize: 13,
    fontWeight: "600",
  },
  logLinkCard: {
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "space-between",
    borderWidth: 1,
    borderColor: UANGMU_COLORS.borderStrong,
    borderRadius: UANGMU_RADIUS.lg,
    padding: UANGMU_SPACING.lg,
    marginTop: UANGMU_SPACING.sm,
  },
  chevron: {
    fontSize: 18,
    fontWeight: "700",
    color: UANGMU_COLORS.ink,
  },
});
