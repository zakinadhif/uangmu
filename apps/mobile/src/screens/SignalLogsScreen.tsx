import React, { useState } from "react";
import { StyleSheet } from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";
import {
  AlertDialog,
  Card,
  Column,
  FlowRow,
  HorizontalDivider,
  OutlinedButton,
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
  weight,
} from "@expo/ui/jetpack-compose/modifiers";
import {
  formatIdr,
  formatWibDateLabel,
  formatWibTime,
  type HandlerSignalLog,
} from "@uangmu/shared";
import { M3Host } from "../components/M3Host";
import { UANGMU_COLORS } from "../theme/uangmu";

interface SignalLogsScreenProps {
  logs: HandlerSignalLog[];
  onBack: () => void;
  onSimulate: (
    kind: "qris_notif" | "qris_email" | "pocket_move" | "incoming"
  ) => Promise<void>;
  onDeleteLog: (logId: string, deleteLinkedEntry: boolean) => Promise<void>;
  onClearAllLogs: () => Promise<void>;
}

function outcomeColor(outcome: HandlerSignalLog["outcome"]): string {
  switch (outcome) {
    case "expense":
      return UANGMU_COLORS.ink;
    case "transfer":
      return UANGMU_COLORS.payday;
    case "income":
      return UANGMU_COLORS.healthy;
    case "ignored":
      return UANGMU_COLORS.inkSubtle;
    case "unparsed":
      return UANGMU_COLORS.smoothing;
  }
}

export function SignalLogsScreen({
  logs,
  onBack,
  onSimulate,
  onDeleteLog,
  onClearAllLogs,
}: SignalLogsScreenProps) {
  const [pendingDelete, setPendingDelete] = useState<HandlerSignalLog | null>(
    null
  );
  const [confirmClearAll, setConfirmClearAll] = useState(false);

  const handleConfirmDeleteOne = async () => {
    if (!pendingDelete) return;
    const target = pendingDelete;
    setPendingDelete(null);
    await onDeleteLog(target.id, Boolean(target.linkedEntryId));
  };

  const handleConfirmClearAll = async () => {
    setConfirmClearAll(false);
    await onClearAllLogs();
  };

  return (
    <SafeAreaView style={styles.container} edges={["top", "left", "right"]}>
      <M3Host style={styles.host}>
        <Column modifiers={[fillMaxSize()]}>
          <Row
            modifiers={[fillMaxWidth(), padding(8, 8, 8, 8)]}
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
              Log Sinyal & Transfer
            </Text>
            <TextButton
              enabled={logs.length > 0}
              onClick={() => setConfirmClearAll(true)}
            >
              <Text
                color={
                  logs.length > 0
                    ? UANGMU_COLORS.eatingSavings
                    : UANGMU_COLORS.inkSubtle
                }
                style={{ fontWeight: "600" }}
              >
                Bersihkan
              </Text>
            </TextButton>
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
            <Card
              modifiers={[fillMaxWidth()]}
              colors={{
                containerColor: UANGMU_COLORS.surface,
                contentColor: UANGMU_COLORS.ink,
              }}
            >
              <Column modifiers={[fillMaxWidth(), paddingAll(16)]}>
                <Text
                  color={UANGMU_COLORS.ink}
                  style={{ typography: "titleSmall", fontWeight: "700" }}
                >
                  Simulator Bank Jago (Uji Lokal)
                </Text>
                <Spacer modifiers={[height(4)]} />
                <Text
                  color={UANGMU_COLORS.inkMuted}
                  style={{ typography: "bodySmall" }}
                >
                  Uji parser notifikasi, penggabungan email non-timing, dan klasifikasi pindah kantong.
                </Text>
                <Spacer modifiers={[height(12)]} />
                <FlowRow horizontalArrangement={{ spacedBy: 8 }}>
                  <OutlinedButton onClick={() => void onSimulate("qris_notif")}>
                    <Text color={UANGMU_COLORS.ink}>QRIS Notif (25rb)</Text>
                  </OutlinedButton>
                  <OutlinedButton onClick={() => void onSimulate("qris_email")}>
                    <Text color={UANGMU_COLORS.ink}>QRIS Email (25rb)</Text>
                  </OutlinedButton>
                  <OutlinedButton
                    onClick={() => void onSimulate("pocket_move")}
                  >
                    <Text color={UANGMU_COLORS.ink}>Pindah Kantong</Text>
                  </OutlinedButton>
                  <OutlinedButton onClick={() => void onSimulate("incoming")}>
                    <Text color={UANGMU_COLORS.ink}>Uang Masuk</Text>
                  </OutlinedButton>
                </FlowRow>
              </Column>
            </Card>

            <Spacer modifiers={[height(16)]} />

            {logs.length === 0 ? (
              <Text
                color={UANGMU_COLORS.inkMuted}
                style={{
                  typography: "bodyMedium",
                  textAlign: "center",
                }}
              >
                Belum ada sinyal yang masuk.
              </Text>
            ) : (
              logs.map((item) => (
                <Column key={item.id} modifiers={[fillMaxWidth()]}>
                  <Row
                    modifiers={[fillMaxWidth(), padding(0, 12, 0, 12)]}
                    horizontalArrangement="spaceBetween"
                    verticalAlignment="center"
                  >
                    <Column modifiers={[weight(1)]}>
                      <Row
                        modifiers={[fillMaxWidth()]}
                        horizontalArrangement="spaceBetween"
                        verticalAlignment="center"
                      >
                        <Text
                          color={outcomeColor(item.outcome)}
                          style={{
                            typography: "labelSmall",
                            fontWeight: "800",
                            letterSpacing: 0.4,
                          }}
                        >
                          {item.outcome.toUpperCase()}
                        </Text>
                        <Text
                          color={UANGMU_COLORS.inkSubtle}
                          style={{ typography: "labelSmall" }}
                        >
                          {`${item.channel === "android_notification" ? "notif" : item.channel} · ${formatWibDateLabel(item.occurredAt.slice(0, 10))} ${formatWibTime(item.occurredAt)}`}
                        </Text>
                      </Row>
                      <Spacer modifiers={[height(3)]} />
                      <Text
                        color={UANGMU_COLORS.ink}
                        style={{ typography: "bodyMedium", fontWeight: "600" }}
                      >
                        {item.rawSummary}
                      </Text>
                      {item.amount !== null && (
                        <Text
                          color={UANGMU_COLORS.inkMuted}
                          style={{ typography: "bodySmall" }}
                        >
                          {`${formatIdr(item.amount)}${item.merchant ? ` · ${item.merchant}` : ""}`}
                        </Text>
                      )}
                      {item.reason && (
                        <Text
                          color={UANGMU_COLORS.inkSubtle}
                          style={{ typography: "labelSmall" }}
                        >
                          {item.reason}
                        </Text>
                      )}
                    </Column>

                    <TextButton onClick={() => setPendingDelete(item)}>
                      <Text
                        color={UANGMU_COLORS.eatingSavings}
                        style={{ fontWeight: "600" }}
                      >
                        Hapus
                      </Text>
                    </TextButton>
                  </Row>
                  <HorizontalDivider color={UANGMU_COLORS.border} thickness={1} />
                </Column>
              ))
            )}
          </Column>
        </Column>

        {pendingDelete && (
          <AlertDialog onDismissRequest={() => setPendingDelete(null)}>
            <AlertDialog.Title>
              <Text>Hapus log sinyal?</Text>
            </AlertDialog.Title>
            <AlertDialog.Text>
              <Text>
                {pendingDelete.linkedEntryId
                  ? "Log ini terhubung ke sebuah pengeluaran. Pengeluaran terkait juga akan dihapus dari daftar belanja dan hitungan harian."
                  : `Log "${pendingDelete.rawSummary}" akan dihapus dari riwayat handler.`}
              </Text>
            </AlertDialog.Text>
            <AlertDialog.DismissButton>
              <TextButton onClick={() => setPendingDelete(null)}>
                <Text>Batal</Text>
              </TextButton>
            </AlertDialog.DismissButton>
            <AlertDialog.ConfirmButton>
              <TextButton onClick={() => void handleConfirmDeleteOne()}>
                <Text color={UANGMU_COLORS.eatingSavings}>Hapus</Text>
              </TextButton>
            </AlertDialog.ConfirmButton>
          </AlertDialog>
        )}

        {confirmClearAll && (
          <AlertDialog onDismissRequest={() => setConfirmClearAll(false)}>
            <AlertDialog.Title>
              <Text>Bersihkan semua log?</Text>
            </AlertDialog.Title>
            <AlertDialog.Text>
              <Text>
                Semua riwayat log sinyal akan dihapus. Entri pengeluaran aktif di halaman utama tidak akan terhapus.
              </Text>
            </AlertDialog.Text>
            <AlertDialog.DismissButton>
              <TextButton onClick={() => setConfirmClearAll(false)}>
                <Text>Batal</Text>
              </TextButton>
            </AlertDialog.DismissButton>
            <AlertDialog.ConfirmButton>
              <TextButton onClick={() => void handleConfirmClearAll()}>
                <Text color={UANGMU_COLORS.eatingSavings}>Bersihkan</Text>
              </TextButton>
            </AlertDialog.ConfirmButton>
          </AlertDialog>
        )}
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
});
