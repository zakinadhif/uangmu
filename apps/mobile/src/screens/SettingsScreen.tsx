import React, { useState } from "react";
import { Alert, StyleSheet, TextInput } from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";
import {
  Box,
  Button,
  Column,
  HorizontalDivider,
  OutlinedButton,
  OutlinedCard,
  RNHostView,
  Row,
  Spacer,
  Switch,
  Text,
  TextButton,
} from "@expo/ui/jetpack-compose";
import {
  background,
  clickable,
  clip,
  fillMaxSize,
  fillMaxWidth,
  height,
  padding,
  paddingAll,
  Shapes,
  verticalScroll,
  weight,
  width,
} from "@expo/ui/jetpack-compose/modifiers";
import type { CycleConfig } from "@uangmu/shared";
import { M3Host } from "../components/M3Host";
import type { PairedInboxState } from "../lib/worker-client";
import { UANGMU_COLORS } from "../theme/uangmu";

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
      Alert.alert(
        "Data belum valid",
        "Periksa nominal dana dan format tanggal YYYY-MM-DD."
      );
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
    <SafeAreaView style={styles.container} edges={["top", "left", "right"]}>
      <M3Host style={styles.host}>
        <Column modifiers={[fillMaxSize()]}>
          <Row
            modifiers={[fillMaxWidth(), padding(8, 8, 16, 8)]}
            horizontalArrangement="spaceBetween"
            verticalAlignment="center"
          >
            <TextButton onClick={onBack}>
              <Text color={UANGMU_COLORS.ink} style={{ fontWeight: "600" }}>
                ← Kembali
              </Text>
            </TextButton>
            <Text
              color={UANGMU_COLORS.ink}
              style={{ typography: "titleMedium", fontWeight: "700" }}
            >
              Pengaturan
            </Text>
            <Spacer modifiers={[width(64)]} />
          </Row>

          <HorizontalDivider color={UANGMU_COLORS.border} thickness={1} />

          <Column
            modifiers={[
              fillMaxWidth(),
              weight(1),
              verticalScroll(),
              padding(20, 16, 20, 32),
            ]}
          >
            <Text
              color={UANGMU_COLORS.inkSubtle}
              style={{
                typography: "labelSmall",
                fontWeight: "700",
                letterSpacing: 0.7,
              }}
            >
              SIKLUS & TARGET TABUNGAN
            </Text>
            <Spacer modifiers={[height(8)]} />

            <OutlinedCard
              modifiers={[fillMaxWidth()]}
              colors={{
                containerColor: UANGMU_COLORS.background,
                contentColor: UANGMU_COLORS.ink,
              }}
              border={{ width: 1, color: UANGMU_COLORS.border }}
            >
              <Column modifiers={[fillMaxWidth(), paddingAll(16)]}>
                <Text
                  color={UANGMU_COLORS.inkMuted}
                  style={{ typography: "labelMedium", fontWeight: "600" }}
                >
                  Total Dana Siklus (Rp)
                </Text>
                <Spacer modifiers={[height(4)]} />
                <RNHostView matchContents={{ vertical: true }}>
                  <TextInput
                    style={styles.input}
                    keyboardType="number-pad"
                    value={totalFundsText}
                    onChangeText={(t) => setTotalFundsText(t.replace(/\D/g, ""))}
                  />
                </RNHostView>

                <Spacer modifiers={[height(10)]} />
                <Text
                  color={UANGMU_COLORS.inkMuted}
                  style={{ typography: "labelMedium", fontWeight: "600" }}
                >
                  Target Tabungan (Rp)
                </Text>
                <Spacer modifiers={[height(4)]} />
                <RNHostView matchContents={{ vertical: true }}>
                  <TextInput
                    style={styles.input}
                    keyboardType="number-pad"
                    value={savingsTargetText}
                    onChangeText={(t) =>
                      setSavingsTargetText(t.replace(/\D/g, ""))
                    }
                  />
                </RNHostView>

                <Spacer modifiers={[height(10)]} />
                <Text
                  color={UANGMU_COLORS.inkMuted}
                  style={{ typography: "labelMedium", fontWeight: "600" }}
                >
                  Tanggal Gajian (YYYY-MM-DD WIB)
                </Text>
                <Spacer modifiers={[height(4)]} />
                <RNHostView matchContents={{ vertical: true }}>
                  <TextInput
                    style={styles.input}
                    value={paydayDateKey}
                    onChangeText={setPaydayDateKey}
                    placeholder="2026-11-25"
                    placeholderTextColor={UANGMU_COLORS.inkSubtle}
                  />
                </RNHostView>

                <Spacer modifiers={[height(14)]} />
                <Button
                  onClick={() => void handleSaveCycle()}
                  modifiers={[fillMaxWidth()]}
                  colors={{
                    containerColor: UANGMU_COLORS.ink,
                    contentColor: "#FFFFFF",
                  }}
                >
                  <Text color="#FFFFFF" style={{ fontWeight: "700" }}>
                    Simpan siklus
                  </Text>
                </Button>
                <Spacer modifiers={[height(8)]} />
                <OutlinedButton
                  onClick={() => void onStartFreshCycle()}
                  modifiers={[fillMaxWidth()]}
                >
                  <Text color={UANGMU_COLORS.ink}>
                    Mulai siklus baru hari ini
                  </Text>
                </OutlinedButton>
              </Column>
            </OutlinedCard>

            <Spacer modifiers={[height(20)]} />
            <Text
              color={UANGMU_COLORS.inkSubtle}
              style={{
                typography: "labelSmall",
                fontWeight: "700",
                letterSpacing: 0.7,
              }}
            >
              HANDLER TERPASANG
            </Text>
            <Spacer modifiers={[height(8)]} />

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
                  <Column modifiers={[weight(1)]}>
                    <Text
                      color={UANGMU_COLORS.ink}
                      style={{ typography: "titleSmall", fontWeight: "700" }}
                    >
                      Bank Jago
                    </Text>
                    <Text
                      color={UANGMU_COLORS.inkMuted}
                      style={{ typography: "bodySmall" }}
                    >
                      Notifikasi Android & email struk (EN & ID)
                    </Text>
                  </Column>
                  <Spacer modifiers={[width(12)]} />
                  <Switch
                    value={jagoEnabled}
                    onCheckedChange={(v) => void onToggleJago(v)}
                  />
                </Row>

                <Spacer modifiers={[height(14)]} />
                <HorizontalDivider color={UANGMU_COLORS.border} thickness={1} />
                <Spacer modifiers={[height(14)]} />

                <Row
                  modifiers={[fillMaxWidth()]}
                  horizontalArrangement="spaceBetween"
                  verticalAlignment="center"
                >
                  <Text
                    color={UANGMU_COLORS.inkMuted}
                    style={{ typography: "bodySmall" }}
                  >
                    Akses Notifikasi Android
                  </Text>
                  <Text
                    color={
                      notificationAccessEnabled
                        ? UANGMU_COLORS.healthy
                        : UANGMU_COLORS.smoothing
                    }
                    style={{ typography: "labelMedium", fontWeight: "700" }}
                  >
                    {notificationAccessEnabled ? "Aktif" : "Nonaktif"}
                  </Text>
                </Row>
                <Spacer modifiers={[height(10)]} />
                <OutlinedButton
                  onClick={() => void onOpenNotificationSettings()}
                  modifiers={[fillMaxWidth()]}
                >
                  <Text color={UANGMU_COLORS.ink}>
                    Buka akses notifikasi sistem
                  </Text>
                </OutlinedButton>

                <Spacer modifiers={[height(14)]} />
                <HorizontalDivider color={UANGMU_COLORS.border} thickness={1} />
                <Spacer modifiers={[height(14)]} />

                <Text
                  color={UANGMU_COLORS.inkMuted}
                  style={{ typography: "labelMedium", fontWeight: "600" }}
                >
                  URL Cloudflare Worker
                </Text>
                <Spacer modifiers={[height(4)]} />
                <RNHostView matchContents={{ vertical: true }}>
                  <TextInput
                    style={styles.input}
                    value={workerUrl}
                    onChangeText={setWorkerUrl}
                    autoCapitalize="none"
                    placeholder="https://finci.web.id"
                    placeholderTextColor={UANGMU_COLORS.inkSubtle}
                  />
                </RNHostView>

                {pairedInbox.aliasEmail && (
                  <>
                    <Spacer modifiers={[height(12)]} />
                    <Box
                      modifiers={[
                        fillMaxWidth(),
                        clip(Shapes.RoundedCorner(8)),
                        background(UANGMU_COLORS.surface),
                        paddingAll(12),
                      ]}
                    >
                      <Column modifiers={[fillMaxWidth()]}>
                        <Text
                          color={UANGMU_COLORS.inkSubtle}
                          style={{ typography: "labelSmall", fontWeight: "600" }}
                        >
                          Alamat penerusan email
                        </Text>
                        <Text
                          color={UANGMU_COLORS.ink}
                          style={{ typography: "bodySmall", fontWeight: "700" }}
                        >
                          {pairedInbox.aliasEmail}
                        </Text>
                        {pairedInbox.gmailFilterQuery && (
                          <>
                            <Spacer modifiers={[height(4)]} />
                            <Text
                              color={UANGMU_COLORS.inkMuted}
                              style={{ fontFamily: "monospace", fontSize: 11 }}
                            >
                              {`Filter Gmail: ${pairedInbox.gmailFilterQuery}`}
                            </Text>
                          </>
                        )}
                        {pairedInbox.lastVerificationCode && (
                          <>
                            <Spacer modifiers={[height(4)]} />
                            <Text
                              color={UANGMU_COLORS.payday}
                              style={{
                                typography: "labelMedium",
                                fontWeight: "700",
                              }}
                            >
                              {`Kode verifikasi Gmail: ${pairedInbox.lastVerificationCode}`}
                            </Text>
                          </>
                        )}
                      </Column>
                    </Box>
                  </>
                )}

                <Spacer modifiers={[height(12)]} />
                <Row modifiers={[fillMaxWidth()]}>
                  <OutlinedButton
                    onClick={() =>
                      void onPairWorker(workerUrl).catch((err) =>
                        Alert.alert(
                          "Gagal pairing",
                          err instanceof Error
                            ? err.message
                            : "Terjadi kesalahan"
                        )
                      )
                    }
                    modifiers={[weight(1)]}
                  >
                    <Text color={UANGMU_COLORS.ink}>
                      {pairedInbox.aliasEmail ? "Pair ulang" : "Pasangkan"}
                    </Text>
                  </OutlinedButton>
                  <Spacer modifiers={[width(8)]} />
                  <Button
                    enabled={pairedInbox.hasToken && !syncing}
                    onClick={() => void handleSync()}
                    modifiers={[weight(1)]}
                    colors={{
                      containerColor: UANGMU_COLORS.ink,
                      contentColor: "#FFFFFF",
                    }}
                  >
                    <Text color="#FFFFFF" style={{ fontWeight: "700" }}>
                      {syncing ? "Sinkron..." : "Sinkron email"}
                    </Text>
                  </Button>
                </Row>
              </Column>
            </OutlinedCard>

            <Spacer modifiers={[height(20)]} />
            <Text
              color={UANGMU_COLORS.inkSubtle}
              style={{
                typography: "labelSmall",
                fontWeight: "700",
                letterSpacing: 0.7,
              }}
            >
              PERILAKU
            </Text>
            <Spacer modifiers={[height(8)]} />

            <OutlinedCard
              modifiers={[fillMaxWidth()]}
              colors={{
                containerColor: UANGMU_COLORS.background,
                contentColor: UANGMU_COLORS.ink,
              }}
              border={{ width: 1, color: UANGMU_COLORS.border }}
            >
              <Row
                modifiers={[fillMaxWidth(), paddingAll(16)]}
                horizontalArrangement="spaceBetween"
                verticalAlignment="center"
              >
                <Column modifiers={[weight(1)]}>
                  <Text
                    color={UANGMU_COLORS.ink}
                    style={{ typography: "titleSmall", fontWeight: "700" }}
                  >
                    Notifikasi realita (opsional)
                  </Text>
                  <Text
                    color={UANGMU_COLORS.inkMuted}
                    style={{ typography: "bodySmall" }}
                  >
                    Kirim pengingat dampak harian sesaat setelah pengeluaran tercatat.
                  </Text>
                </Column>
                <Spacer modifiers={[width(12)]} />
                <Switch
                  value={realityCheckEnabled}
                  onCheckedChange={(v) => void onToggleRealityCheck(v)}
                />
              </Row>
            </OutlinedCard>

            <Spacer modifiers={[height(16)]} />
            <OutlinedCard
              modifiers={[
                fillMaxWidth(),
                clickable(onOpenSignalLogs),
              ]}
              colors={{
                containerColor: UANGMU_COLORS.background,
                contentColor: UANGMU_COLORS.ink,
              }}
              border={{ width: 1, color: UANGMU_COLORS.borderStrong }}
            >
              <Row
                modifiers={[fillMaxWidth(), paddingAll(16)]}
                horizontalArrangement="spaceBetween"
                verticalAlignment="center"
              >
                <Column modifiers={[weight(1)]}>
                  <Text
                    color={UANGMU_COLORS.ink}
                    style={{ typography: "titleSmall", fontWeight: "700" }}
                  >
                    Log Sinyal & Transfer
                  </Text>
                  <Text
                    color={UANGMU_COLORS.inkMuted}
                    style={{ typography: "bodySmall" }}
                  >
                    Lihat pindah kantong, uang masuk, hapus log uji, dan simulator.
                  </Text>
                </Column>
                <Spacer modifiers={[width(12)]} />
                <Text
                  color={UANGMU_COLORS.ink}
                  style={{ fontSize: 18, fontWeight: "700" }}
                >
                  →
                </Text>
              </Row>
            </OutlinedCard>
          </Column>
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
    borderColor: UANGMU_COLORS.border,
    borderRadius: 8,
    paddingHorizontal: 12,
    paddingVertical: 10,
    fontSize: 14,
    color: UANGMU_COLORS.ink,
    backgroundColor: UANGMU_COLORS.background,
  },
});
