import React, { useState } from "react";
import { StyleSheet, TextInput } from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";
import {
  Button,
  Card,
  Column,
  FilterChip,
  FlowRow,
  OutlinedButton,
  OutlinedCard,
  RNHostView,
  Row,
  Spacer,
  Text,
  TextButton,
} from "@expo/ui/jetpack-compose";
import {
  fillMaxSize,
  fillMaxWidth,
  height,
  padding,
  paddingAll,
  verticalScroll,
} from "@expo/ui/jetpack-compose/modifiers";
import { addWibDays, formatIdr, getWibDateKey } from "@uangmu/shared";
import { M3Host } from "../components/M3Host";
import { UANGMU_COLORS } from "../theme/uangmu";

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
  const baselineDaily = Math.round(
    spendablePool / Math.max(1, daysUntilPayday)
  );
  const paydayDateKey = addWibDays(getWibDateKey(), daysUntilPayday);

  const handlePair = async () => {
    setPairing(true);
    setPairError(null);
    try {
      await onPairWorker();
    } catch (err) {
      setPairError(
        err instanceof Error ? err.message : "Gagal terhubung ke worker"
      );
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
      <M3Host style={styles.host}>
        <Column
          modifiers={[
            fillMaxSize(),
            verticalScroll(),
            padding(24, 24, 24, 32),
          ]}
        >
          <Text
            color={UANGMU_COLORS.ink}
            style={{
              fontSize: 20,
              fontWeight: "800",
              letterSpacing: -0.6,
            }}
          >
            uangmu
          </Text>
          <Spacer modifiers={[height(24)]} />
          <Text
            color={UANGMU_COLORS.inkSubtle}
            style={{ typography: "labelMedium", fontWeight: "600" }}
          >
            {`Langkah ${step} dari 2`}
          </Text>
          <Spacer modifiers={[height(6)]} />

          {step === 1 ? (
            <Column modifiers={[fillMaxWidth()]}>
              <Text
                color={UANGMU_COLORS.ink}
                style={{
                  fontSize: 28,
                  fontWeight: "800",
                  letterSpacing: -0.8,
                }}
              >
                Atur siklus keuanganmu
              </Text>
              <Spacer modifiers={[height(8)]} />
              <Text
                color={UANGMU_COLORS.inkMuted}
                style={{ typography: "bodyMedium" }}
              >
                Pisahkan dana yang boleh dibelanjakan dan target tabungan yang ingin kamu jaga sampai gajian.
              </Text>

              <Spacer modifiers={[height(20)]} />
              <Text
                color={UANGMU_COLORS.inkMuted}
                style={{ typography: "labelMedium", fontWeight: "700" }}
              >
                Total dana siklus ini (Rp)
              </Text>
              <Spacer modifiers={[height(6)]} />
              <RNHostView matchContents={{ vertical: true }}>
                <TextInput
                  value={totalFunds > 0 ? totalFunds.toLocaleString("id-ID") : ""}
                  onChangeText={(t) => setTotalFundsText(t.replace(/\D/g, ""))}
                  keyboardType="number-pad"
                  placeholder="2.000.000"
                  placeholderTextColor={UANGMU_COLORS.inkSubtle}
                  style={styles.input}
                />
              </RNHostView>

              <Spacer modifiers={[height(14)]} />
              <Text
                color={UANGMU_COLORS.inkMuted}
                style={{ typography: "labelMedium", fontWeight: "700" }}
              >
                Target tabungan yang dijaga (Rp)
              </Text>
              <Spacer modifiers={[height(6)]} />
              <RNHostView matchContents={{ vertical: true }}>
                <TextInput
                  value={
                    savingsTarget > 0
                      ? savingsTarget.toLocaleString("id-ID")
                      : ""
                  }
                  onChangeText={(t) =>
                    setSavingsTargetText(t.replace(/\D/g, ""))
                  }
                  keyboardType="number-pad"
                  placeholder="500.000"
                  placeholderTextColor={UANGMU_COLORS.inkSubtle}
                  style={styles.input}
                />
              </RNHostView>

              <Spacer modifiers={[height(16)]} />
              <Text
                color={UANGMU_COLORS.inkMuted}
                style={{ typography: "labelMedium", fontWeight: "700" }}
              >
                Berapa hari lagi menuju gajian?
              </Text>
              <Spacer modifiers={[height(8)]} />
              <FlowRow horizontalArrangement={{ spacedBy: 8 }}>
                {DAY_PRESETS.map((d) => {
                  const selected = daysUntilPayday === d;
                  return (
                    <FilterChip
                      key={d}
                      selected={selected}
                      onClick={() => setDaysUntilPayday(d)}
                      colors={{
                        selectedContainerColor: UANGMU_COLORS.ink,
                        selectedLabelColor: "#FFFFFF",
                      }}
                    >
                      <FilterChip.Label>
                        <Text color={selected ? "#FFFFFF" : UANGMU_COLORS.ink}>
                          {`${d} hari`}
                        </Text>
                      </FilterChip.Label>
                    </FilterChip>
                  );
                })}
              </FlowRow>

              <Spacer modifiers={[height(20)]} />
              <Card
                modifiers={[fillMaxWidth()]}
                colors={{
                  containerColor: UANGMU_COLORS.surface,
                  contentColor: UANGMU_COLORS.ink,
                }}
              >
                <Column modifiers={[fillMaxWidth(), paddingAll(16)]}>
                  <Text
                    color={UANGMU_COLORS.inkMuted}
                    style={{ typography: "labelMedium", fontWeight: "600" }}
                  >
                    Dana belanja
                  </Text>
                  <Text
                    color={UANGMU_COLORS.ink}
                    style={{
                      fontSize: 28,
                      fontWeight: "800",
                      letterSpacing: -0.6,
                    }}
                  >
                    {formatIdr(spendablePool)}
                  </Text>
                  <Spacer modifiers={[height(4)]} />
                  <Text
                    color={UANGMU_COLORS.healthy}
                    style={{ typography: "bodySmall", fontWeight: "600" }}
                  >
                    {`Ritme awal: ${formatIdr(baselineDaily)}/hari hingga ${paydayDateKey}`}
                  </Text>
                </Column>
              </Card>

              <Spacer modifiers={[height(24)]} />
              <Button
                enabled={totalFunds > 0}
                onClick={() => setStep(2)}
                modifiers={[fillMaxWidth(), height(52)]}
                colors={{
                  containerColor: UANGMU_COLORS.ink,
                  contentColor: "#FFFFFF",
                }}
              >
                <Text
                  color="#FFFFFF"
                  style={{ typography: "titleSmall", fontWeight: "700" }}
                >
                  Lanjut
                </Text>
              </Button>
            </Column>
          ) : (
            <Column modifiers={[fillMaxWidth()]}>
              <Text
                color={UANGMU_COLORS.ink}
                style={{
                  fontSize: 28,
                  fontWeight: "800",
                  letterSpacing: -0.8,
                }}
              >
                Hubungkan Bank Jago
              </Text>
              <Spacer modifiers={[height(8)]} />
              <Text
                color={UANGMU_COLORS.inkMuted}
                style={{ typography: "bodyMedium" }}
              >
                Opsional & bisa dilewati dulu. Uangmu menggabungkan notifikasi dan email struk tanpa meminta login bank.
              </Text>

              <Spacer modifiers={[height(20)]} />
              <OutlinedCard
                modifiers={[fillMaxWidth()]}
                colors={{
                  containerColor: UANGMU_COLORS.background,
                  contentColor: UANGMU_COLORS.ink,
                }}
                border={{ width: 1, color: UANGMU_COLORS.border }}
              >
                <Column modifiers={[fillMaxWidth(), paddingAll(16)]}>
                  <Row
                    modifiers={[fillMaxWidth()]}
                    horizontalArrangement="spaceBetween"
                    verticalAlignment="center"
                  >
                    <Text
                      color={UANGMU_COLORS.ink}
                      style={{ typography: "titleSmall", fontWeight: "700" }}
                    >
                      Akses Notifikasi Android
                    </Text>
                    <Text
                      color={
                        notificationAccessEnabled
                          ? UANGMU_COLORS.healthy
                          : UANGMU_COLORS.inkSubtle
                      }
                      style={{ typography: "labelMedium", fontWeight: "700" }}
                    >
                      {notificationAccessEnabled ? "Aktif" : "Belum aktif"}
                    </Text>
                  </Row>
                  <Spacer modifiers={[height(6)]} />
                  <Text
                    color={UANGMU_COLORS.inkMuted}
                    style={{ typography: "bodySmall" }}
                  >
                    Menangkap notifikasi transaksi Bank Jago langsung di perangkatmu.
                  </Text>
                  <Spacer modifiers={[height(12)]} />
                  <OutlinedButton
                    onClick={() => void onRequestNotificationAccess()}
                    modifiers={[fillMaxWidth()]}
                  >
                    <Text color={UANGMU_COLORS.ink}>
                      {notificationAccessEnabled
                        ? "Buka Pengaturan Akses"
                        : "Aktifkan Akses Notifikasi"}
                    </Text>
                  </OutlinedButton>
                </Column>
              </OutlinedCard>

              <Spacer modifiers={[height(12)]} />
              <OutlinedCard
                modifiers={[fillMaxWidth()]}
                colors={{
                  containerColor: UANGMU_COLORS.background,
                  contentColor: UANGMU_COLORS.ink,
                }}
                border={{ width: 1, color: UANGMU_COLORS.border }}
              >
                <Column modifiers={[fillMaxWidth(), paddingAll(16)]}>
                  <Row
                    modifiers={[fillMaxWidth()]}
                    horizontalArrangement="spaceBetween"
                    verticalAlignment="center"
                  >
                    <Text
                      color={UANGMU_COLORS.ink}
                      style={{ typography: "titleSmall", fontWeight: "700" }}
                    >
                      Alamat Email Struk
                    </Text>
                    <Text
                      color={
                        aliasEmail
                          ? UANGMU_COLORS.healthy
                          : UANGMU_COLORS.inkSubtle
                      }
                      style={{ typography: "labelMedium", fontWeight: "700" }}
                    >
                      {aliasEmail ? "Terhubung" : "Belum ada"}
                    </Text>
                  </Row>
                  <Spacer modifiers={[height(6)]} />
                  <Text
                    color={UANGMU_COLORS.inkMuted}
                    style={{ typography: "bodySmall" }}
                  >
                    {aliasEmail
                      ? `Teruskan email Bank Jago ke:\n${aliasEmail}`
                      : "Buat alamat penerusan unik dari worker tanpa membuat akun."}
                  </Text>
                  {pairError && (
                    <>
                      <Spacer modifiers={[height(6)]} />
                      <Text
                        color={UANGMU_COLORS.eatingSavings}
                        style={{ typography: "labelSmall" }}
                      >
                        {pairError}
                      </Text>
                    </>
                  )}
                  <Spacer modifiers={[height(12)]} />
                  <OutlinedButton
                    enabled={!pairing}
                    onClick={() => void handlePair()}
                    modifiers={[fillMaxWidth()]}
                  >
                    <Text color={UANGMU_COLORS.ink}>
                      {pairing
                        ? "Menghubungkan..."
                        : aliasEmail
                          ? "Buat Alamat Baru"
                          : "Pasangkan Inbox Email"}
                    </Text>
                  </OutlinedButton>
                </Column>
              </OutlinedCard>

              <Spacer modifiers={[height(24)]} />
              <Button
                enabled={!submitting}
                onClick={() => void handleFinish()}
                modifiers={[fillMaxWidth(), height(52)]}
                colors={{
                  containerColor: UANGMU_COLORS.ink,
                  contentColor: "#FFFFFF",
                }}
              >
                <Text
                  color="#FFFFFF"
                  style={{ typography: "titleSmall", fontWeight: "700" }}
                >
                  {submitting ? "Memulai..." : "Mulai Gunakan Uangmu"}
                </Text>
              </Button>
              <Spacer modifiers={[height(8)]} />
              <TextButton
                onClick={() => setStep(1)}
                modifiers={[fillMaxWidth()]}
              >
                <Text color={UANGMU_COLORS.inkMuted}>Kembali ubah siklus</Text>
              </TextButton>
            </Column>
          )}
        </Column>
      </M3Host>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
    backgroundColor: UANGMU_COLORS.background,
  },
  host: {
    flex: 1,
  },
  input: {
    borderWidth: 1,
    borderColor: UANGMU_COLORS.borderStrong,
    borderRadius: 12,
    paddingHorizontal: 14,
    paddingVertical: 14,
    fontSize: 18,
    fontWeight: "700",
    color: UANGMU_COLORS.ink,
    backgroundColor: UANGMU_COLORS.background,
  },
});
