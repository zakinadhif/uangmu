import React, { useState } from "react";
import {
  Pressable,
  ScrollView,
  StyleSheet,
  Text,
  TextInput,
  View,
} from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";
import { addWibDays, formatIdr, getWibDateKey } from "@uangmu/shared";
import { UANGMU_COLORS, UANGMU_RADIUS, UANGMU_SPACING } from "../theme/uangmu";

interface OnboardingScreenProps {
  notificationAccessEnabled: boolean;
  aliasEmail: string | null;
  onRequestNotificationAccess: () => Promise<void>;
  onPairWorker: () => Promise<void>;
  onComplete: (cycle: {
    totalFunds: number;
    savingsTarget: number;
    paydayDateKey: string;
  }) => Promise<void>;
}

const DAY_PRESETS = [7, 14, 21, 30];

export function OnboardingScreen({
  notificationAccessEnabled,
  aliasEmail,
  onRequestNotificationAccess,
  onPairWorker,
  onComplete,
}: OnboardingScreenProps) {
  const [step, setStep] = useState<1 | 2>(1);
  const [totalFundsText, setTotalFundsText] = useState("2000000");
  const [savingsTargetText, setSavingsTargetText] = useState("500000");
  const [daysUntilPayday, setDaysUntilPayday] = useState(30);
  const [pairing, setPairing] = useState(false);
  const [pairError, setPairError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  const totalFunds = Number.parseInt(totalFundsText.replace(/\D/g, ""), 10) || 0;
  const savingsTarget =
    Number.parseInt(savingsTargetText.replace(/\D/g, ""), 10) || 0;
  const spendablePool = Math.max(0, totalFunds - savingsTarget);
  const baselineDaily = Math.round(spendablePool / Math.max(1, daysUntilPayday));
  const paydayDateKey = addWibDays(getWibDateKey(), daysUntilPayday);

  const handlePair = async () => {
    setPairing(true);
    setPairError(null);
    try {
      await onPairWorker();
    } catch (err) {
      setPairError(err instanceof Error ? err.message : "Gagal terhubung ke worker");
    } finally {
      setPairing(false);
    }
  };

  const handleFinish = async () => {
    setSubmitting(true);
    try {
      await onComplete({
        totalFunds,
        savingsTarget: Math.min(savingsTarget, totalFunds),
        paydayDateKey,
      });
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <SafeAreaView style={styles.container}>
      <ScrollView contentContainerStyle={styles.content}>
        <Text style={styles.brand}>uangmu</Text>
        <Text style={styles.stepIndicator}>Langkah {step} dari 2</Text>

        {step === 1 ? (
          <View>
            <Text style={styles.title}>Atur siklus keuanganmu</Text>
            <Text style={styles.subtitle}>
              Pisahkan dana yang boleh dibelanjakan dan target tabungan yang ingin kamu jaga sampai gajian.
            </Text>

            <Text style={styles.label}>Total dana siklus ini (Rp)</Text>
            <TextInput
              value={totalFunds > 0 ? totalFunds.toLocaleString("id-ID") : ""}
              onChangeText={(t) => setTotalFundsText(t.replace(/\D/g, ""))}
              keyboardType="number-pad"
              placeholder="2.000.000"
              style={styles.input}
            />

            <Text style={styles.label}>Target tabungan yang dijaga (Rp)</Text>
            <TextInput
              value={savingsTarget > 0 ? savingsTarget.toLocaleString("id-ID") : ""}
              onChangeText={(t) => setSavingsTargetText(t.replace(/\D/g, ""))}
              keyboardType="number-pad"
              placeholder="500.000"
              style={styles.input}
            />

            <Text style={styles.label}>Berapa hari lagi menuju gajian?</Text>
            <View style={styles.presetRow}>
              {DAY_PRESETS.map((d) => {
                const active = daysUntilPayday === d;
                return (
                  <Pressable
                    key={d}
                    onPress={() => setDaysUntilPayday(d)}
                    style={[styles.presetBtn, active && styles.presetBtnActive]}
                  >
                    <Text
                      style={[
                        styles.presetText,
                        active && styles.presetTextActive,
                      ]}
                    >
                      {d} hari
                    </Text>
                  </Pressable>
                );
              })}
            </View>

            <View style={styles.previewCard}>
              <Text style={styles.previewLabel}>Dana belanja</Text>
              <Text style={styles.previewMain}>{formatIdr(spendablePool)}</Text>
              <Text style={styles.previewSub}>
                Ritme awal: {formatIdr(baselineDaily)}/hari hingga {paydayDateKey}
              </Text>
            </View>

            <Pressable
              disabled={totalFunds <= 0}
              onPress={() => setStep(2)}
              style={[
                styles.primaryBtn,
                totalFunds <= 0 && styles.btnDisabled,
              ]}
            >
              <Text style={styles.primaryBtnText}>Lanjut</Text>
            </Pressable>
          </View>
        ) : (
          <View>
            <Text style={styles.title}>Hubungkan Bank Jago</Text>
            <Text style={styles.subtitle}>
              Opsional & bisa dilewati dulu. Uangmu menggabungkan notifikasi dan email struk tanpa meminta login bank.
            </Text>

            <View style={styles.connectCard}>
              <View style={styles.connectHeader}>
                <Text style={styles.connectTitle}>Akses Notifikasi Android</Text>
                <Text
                  style={[
                    styles.statusText,
                    {
                      color: notificationAccessEnabled
                        ? UANGMU_COLORS.healthy
                        : UANGMU_COLORS.inkSubtle,
                    },
                  ]}
                >
                  {notificationAccessEnabled ? "Aktif" : "Belum aktif"}
                </Text>
              </View>
              <Text style={styles.connectDesc}>
                Menangkap notifikasi transaksi Bank Jago langsung di perangkatmu.
              </Text>
              <Pressable
                style={styles.outlineBtn}
                onPress={() => void onRequestNotificationAccess()}
              >
                <Text style={styles.outlineBtnText}>
                  {notificationAccessEnabled
                    ? "Buka Pengaturan Akses"
                    : "Aktifkan Akses Notifikasi"}
                </Text>
              </Pressable>
            </View>

            <View style={styles.connectCard}>
              <View style={styles.connectHeader}>
                <Text style={styles.connectTitle}>Alamat Email Struk</Text>
                <Text
                  style={[
                    styles.statusText,
                    {
                      color: aliasEmail
                        ? UANGMU_COLORS.healthy
                        : UANGMU_COLORS.inkSubtle,
                    },
                  ]}
                >
                  {aliasEmail ? "Terhubung" : "Belum ada"}
                </Text>
              </View>
              <Text style={styles.connectDesc}>
                {aliasEmail
                  ? `Teruskan email Bank Jago ke:\n${aliasEmail}`
                  : "Buat alamat penerusan unik dari worker tanpa membuat akun."}
              </Text>
              {pairError && <Text style={styles.errorText}>{pairError}</Text>}
              <Pressable
                style={styles.outlineBtn}
                disabled={pairing}
                onPress={() => void handlePair()}
              >
                <Text style={styles.outlineBtnText}>
                  {pairing
                    ? "Menghubungkan..."
                    : aliasEmail
                      ? "Buat Alamat Baru"
                      : "Pasangkan Inbox Email"}
                </Text>
              </Pressable>
            </View>

            <Pressable
              style={styles.primaryBtn}
              disabled={submitting}
              onPress={() => void handleFinish()}
            >
              <Text style={styles.primaryBtnText}>
                {submitting ? "Memulai..." : "Mulai Gunakan Uangmu"}
              </Text>
            </Pressable>

            <Pressable style={styles.backLink} onPress={() => setStep(1)}>
              <Text style={styles.backLinkText}>Kembali ubah siklus</Text>
            </Pressable>
          </View>
        )}
      </ScrollView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
    backgroundColor: UANGMU_COLORS.background,
  },
  content: {
    paddingHorizontal: UANGMU_SPACING.xl,
    paddingTop: UANGMU_SPACING.xl,
    paddingBottom: UANGMU_SPACING.xxl,
  },
  brand: {
    fontSize: 20,
    fontWeight: "800",
    color: UANGMU_COLORS.ink,
    letterSpacing: -0.6,
  },
  stepIndicator: {
    fontSize: 12,
    fontWeight: "600",
    color: UANGMU_COLORS.inkSubtle,
    marginTop: UANGMU_SPACING.xl,
    marginBottom: 6,
  },
  title: {
    fontSize: 28,
    fontWeight: "800",
    color: UANGMU_COLORS.ink,
    letterSpacing: -0.8,
  },
  subtitle: {
    fontSize: 14,
    lineHeight: 21,
    color: UANGMU_COLORS.inkMuted,
    marginTop: 8,
    marginBottom: UANGMU_SPACING.xl,
  },
  label: {
    fontSize: 12,
    fontWeight: "700",
    color: UANGMU_COLORS.inkMuted,
    marginBottom: 6,
    marginTop: UANGMU_SPACING.md,
  },
  input: {
    borderWidth: 1,
    borderColor: UANGMU_COLORS.borderStrong,
    borderRadius: UANGMU_RADIUS.md,
    paddingHorizontal: 14,
    paddingVertical: 14,
    fontSize: 18,
    fontWeight: "700",
    color: UANGMU_COLORS.ink,
  },
  presetRow: {
    flexDirection: "row",
    gap: 8,
    marginTop: 4,
  },
  presetBtn: {
    flex: 1,
    borderWidth: 1,
    borderColor: UANGMU_COLORS.border,
    borderRadius: UANGMU_RADIUS.md,
    paddingVertical: 10,
    alignItems: "center",
  },
  presetBtnActive: {
    backgroundColor: UANGMU_COLORS.ink,
    borderColor: UANGMU_COLORS.ink,
  },
  presetText: {
    fontSize: 13,
    fontWeight: "600",
    color: UANGMU_COLORS.ink,
  },
  presetTextActive: {
    color: "#FFFFFF",
  },
  previewCard: {
    marginTop: UANGMU_SPACING.xl,
    padding: UANGMU_SPACING.lg,
    borderRadius: UANGMU_RADIUS.lg,
    backgroundColor: UANGMU_COLORS.surface,
    borderWidth: 1,
    borderColor: UANGMU_COLORS.border,
  },
  previewLabel: {
    fontSize: 12,
    fontWeight: "600",
    color: UANGMU_COLORS.inkMuted,
  },
  previewMain: {
    fontSize: 28,
    fontWeight: "800",
    color: UANGMU_COLORS.ink,
    marginTop: 2,
    letterSpacing: -0.6,
  },
  previewSub: {
    fontSize: 13,
    color: UANGMU_COLORS.healthy,
    fontWeight: "600",
    marginTop: 6,
  },
  connectCard: {
    borderWidth: 1,
    borderColor: UANGMU_COLORS.border,
    borderRadius: UANGMU_RADIUS.lg,
    padding: UANGMU_SPACING.lg,
    marginBottom: UANGMU_SPACING.md,
  },
  connectHeader: {
    flexDirection: "row",
    justifyContent: "space-between",
    alignItems: "center",
  },
  connectTitle: {
    fontSize: 15,
    fontWeight: "700",
    color: UANGMU_COLORS.ink,
  },
  statusText: {
    fontSize: 12,
    fontWeight: "700",
  },
  connectDesc: {
    fontSize: 13,
    lineHeight: 19,
    color: UANGMU_COLORS.inkMuted,
    marginTop: 6,
    marginBottom: UANGMU_SPACING.md,
  },
  errorText: {
    fontSize: 12,
    color: UANGMU_COLORS.eatingSavings,
    marginBottom: 8,
  },
  outlineBtn: {
    borderWidth: 1,
    borderColor: UANGMU_COLORS.borderStrong,
    borderRadius: UANGMU_RADIUS.md,
    paddingVertical: 11,
    alignItems: "center",
  },
  outlineBtnText: {
    fontSize: 13,
    fontWeight: "700",
    color: UANGMU_COLORS.ink,
  },
  primaryBtn: {
    marginTop: UANGMU_SPACING.xl,
    backgroundColor: UANGMU_COLORS.ink,
    borderRadius: UANGMU_RADIUS.md,
    paddingVertical: 16,
    alignItems: "center",
  },
  btnDisabled: {
    opacity: 0.35,
  },
  primaryBtnText: {
    color: "#FFFFFF",
    fontSize: 15,
    fontWeight: "700",
  },
  backLink: {
    marginTop: UANGMU_SPACING.lg,
    alignItems: "center",
  },
  backLinkText: {
    fontSize: 13,
    color: UANGMU_COLORS.inkMuted,
  },
});
