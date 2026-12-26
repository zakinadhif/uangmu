import React from "react";
import {
  FlatList,
  Pressable,
  StyleSheet,
  Text,
  View,
} from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";
import {
  formatIdr,
  formatWibDateLabel,
  formatWibTime,
  type HandlerSignalLog,
} from "@uangmu/shared";
import { UANGMU_COLORS, UANGMU_RADIUS, UANGMU_SPACING } from "../theme/uangmu";

interface SignalLogsScreenProps {
  logs: HandlerSignalLog[];
  onBack: () => void;
  onSimulate: (kind: "qris_notif" | "qris_email" | "pocket_move" | "incoming") => Promise<void>;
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
}: SignalLogsScreenProps) {
  return (
    <SafeAreaView style={styles.container}>
      <View style={styles.topBar}>
        <Pressable onPress={onBack} hitSlop={10}>
          <Text style={styles.backText}>← Kembali</Text>
        </Pressable>
        <Text style={styles.title}>Log Sinyal & Transfer</Text>
        <View style={{ width: 64 }} />
      </View>

      <FlatList
        data={logs}
        keyExtractor={(item) => item.id}
        contentContainerStyle={styles.content}
        ListHeaderComponent={
          <View style={styles.simCard}>
            <Text style={styles.simTitle}>Simulator Bank Jago (Uji Lokal)</Text>
            <Text style={styles.simDesc}>
              Uji parser notifikasi, penggabungan email non-timing, dan klasifikasi pindah kantong.
            </Text>
            <View style={styles.simGrid}>
              <Pressable
                style={styles.simBtn}
                onPress={() => void onSimulate("qris_notif")}
              >
                <Text style={styles.simBtnText}>QRIS Notif (25rb)</Text>
              </Pressable>
              <Pressable
                style={styles.simBtn}
                onPress={() => void onSimulate("qris_email")}
              >
                <Text style={styles.simBtnText}>QRIS Email (25rb)</Text>
              </Pressable>
              <Pressable
                style={styles.simBtn}
                onPress={() => void onSimulate("pocket_move")}
              >
                <Text style={styles.simBtnText}>Pindah Kantong</Text>
              </Pressable>
              <Pressable
                style={styles.simBtn}
                onPress={() => void onSimulate("incoming")}
              >
                <Text style={styles.simBtnText}>Uang Masuk</Text>
              </Pressable>
            </View>
          </View>
        }
        renderItem={({ item }) => (
          <View style={styles.logRow}>
            <View style={styles.logHeader}>
              <Text
                style={[styles.outcome, { color: outcomeColor(item.outcome) }]}
              >
                {item.outcome.toUpperCase()}
              </Text>
              <Text style={styles.channel}>
                {item.channel === "android_notification"
                  ? "notif"
                  : item.channel}{" "}
                · {formatWibDateLabel(item.occurredAt.slice(0, 10))}{" "}
                {formatWibTime(item.occurredAt)}
              </Text>
            </View>
            <Text style={styles.summary}>{item.rawSummary}</Text>
            {item.amount !== null && (
              <Text style={styles.amount}>
                {formatIdr(item.amount)}
                {item.merchant ? ` · ${item.merchant}` : ""}
              </Text>
            )}
            {item.reason && <Text style={styles.reason}>{item.reason}</Text>}
          </View>
        )}
        ListEmptyComponent={
          <Text style={styles.emptyText}>Belum ada sinyal yang masuk.</Text>
        }
      />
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
  simCard: {
    backgroundColor: UANGMU_COLORS.surface,
    borderRadius: UANGMU_RADIUS.lg,
    padding: UANGMU_SPACING.lg,
    marginBottom: UANGMU_SPACING.lg,
  },
  simTitle: {
    fontSize: 14,
    fontWeight: "700",
    color: UANGMU_COLORS.ink,
  },
  simDesc: {
    fontSize: 12,
    color: UANGMU_COLORS.inkMuted,
    marginTop: 4,
    marginBottom: UANGMU_SPACING.md,
  },
  simGrid: {
    flexDirection: "row",
    flexWrap: "wrap",
    gap: 8,
  },
  simBtn: {
    borderWidth: 1,
    borderColor: UANGMU_COLORS.borderStrong,
    borderRadius: UANGMU_RADIUS.sm,
    paddingHorizontal: 12,
    paddingVertical: 8,
    backgroundColor: UANGMU_COLORS.background,
  },
  simBtnText: {
    fontSize: 12,
    fontWeight: "600",
    color: UANGMU_COLORS.ink,
  },
  logRow: {
    paddingVertical: UANGMU_SPACING.md,
    borderBottomWidth: 1,
    borderBottomColor: UANGMU_COLORS.border,
  },
  logHeader: {
    flexDirection: "row",
    justifyContent: "space-between",
    alignItems: "center",
  },
  outcome: {
    fontSize: 11,
    fontWeight: "800",
    letterSpacing: 0.4,
  },
  channel: {
    fontSize: 11,
    color: UANGMU_COLORS.inkSubtle,
  },
  summary: {
    fontSize: 13,
    fontWeight: "600",
    color: UANGMU_COLORS.ink,
    marginTop: 4,
  },
  amount: {
    fontSize: 12,
    color: UANGMU_COLORS.inkMuted,
    marginTop: 2,
  },
  reason: {
    fontSize: 11,
    color: UANGMU_COLORS.inkSubtle,
    marginTop: 3,
  },
  emptyText: {
    fontSize: 13,
    color: UANGMU_COLORS.inkMuted,
    textAlign: "center",
    marginTop: UANGMU_SPACING.xl,
  },
});
