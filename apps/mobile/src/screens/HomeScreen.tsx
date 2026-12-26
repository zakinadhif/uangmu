import React from "react";
import {
  Pressable,
  RefreshControl,
  SectionList,
  StyleSheet,
  Text,
  View,
} from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";
import {
  computeEntryDailyImpact,
  formatIdr,
  formatWibDateLabel,
  formatWibTime,
  type EntryEvidence,
  type RunwaySnapshot,
  type SpendingEntry,
} from "@uangmu/shared";
import {
  UANGMU_COLORS,
  UANGMU_RADIUS,
  UANGMU_SPACING,
  getHealthAccent,
} from "../theme/uangmu";

type FeedEntry = SpendingEntry & { evidences: EntryEvidence[] };

interface HomeScreenProps {
  snapshot: RunwaySnapshot;
  entries: FeedEntry[];
  refreshing: boolean;
  onRefresh: () => void;
  onOpenSettings: () => void;
  onOpenManualSpend: () => void;
  onSelectEntry: (entry: FeedEntry) => void;
  onStartNewCycle: () => void;
}

export function HomeScreen({
  snapshot,
  entries,
  refreshing,
  onRefresh,
  onOpenSettings,
  onOpenManualSpend,
  onSelectEntry,
  onStartNewCycle,
}: HomeScreenProps) {
  const accent = getHealthAccent(snapshot.health);
  const expenseEntries = entries.filter((e) => e.kind === "expense");

  // Group chronologically by WIB date key
  const groupedMap = new Map<string, FeedEntry[]>();
  for (const item of expenseEntries) {
    const list = groupedMap.get(item.occurredDateKey) ?? [];
    list.push(item);
    groupedMap.set(item.occurredDateKey, list);
  }
  const sections = Array.from(groupedMap.entries())
    .sort((a, b) => b[0].localeCompare(a[0]))
    .map(([dateKey, data]) => ({
      title: formatWibDateLabel(dateKey, snapshot.todayDateKey),
      data,
    }));

  const drainRatio =
    snapshot.todayAllowance > 0
      ? Math.max(0, Math.min(1, snapshot.safeToSpendToday / snapshot.todayAllowance))
      : 0;

  return (
    <SafeAreaView style={styles.container} edges={["top", "left", "right"]}>
      <View style={styles.topBar}>
        <Text style={styles.brand}>uangmu</Text>
        <Pressable
          onPress={onOpenSettings}
          hitSlop={10}
          style={styles.settingsBtn}
        >
          <Text style={styles.settingsBtnText}>Pengaturan</Text>
        </Pressable>
      </View>

      <SectionList
        sections={sections}
        keyExtractor={(item) => item.id}
        contentContainerStyle={styles.listContent}
        stickySectionHeadersEnabled={false}
        refreshControl={
          <RefreshControl refreshing={refreshing} onRefresh={onRefresh} />
        }
        ListHeaderComponent={
          <View>
            {snapshot.isPaydayReached && (
              <View style={styles.paydayCard}>
                <Text style={styles.paydayTitle}>Siklus baru dimulai</Text>
                <Text style={styles.paydayBody}>
                  Kamu berhasil menyisakan {formatIdr(snapshot.actualSaved)} dari target{" "}
                  {formatIdr(snapshot.savingsTarget)}.
                  {snapshot.savingsShortfall > 0
                    ? ` Selisih ${formatIdr(snapshot.savingsShortfall)} dari target.`
                    : " Target tabungan tercapai."}
                </Text>
                <Pressable style={styles.paydayBtn} onPress={onStartNewCycle}>
                  <Text style={styles.paydayBtnText}>Mulai siklus berikutnya</Text>
                </Pressable>
              </View>
            )}

            <View style={styles.gaugeCard}>
              <View style={styles.stateRow}>
                <View style={[styles.dot, { backgroundColor: accent.color }]} />
                <Text style={[styles.stateLabel, { color: accent.color }]}>
                  {accent.label}
                </Text>
                <Text style={styles.daysBadge}>
                  {snapshot.isPaydayReached
                    ? "Hari gajian"
                    : `${snapshot.daysRemainingInclToday} hari ke gajian`}
                </Text>
              </View>

              <Text style={styles.gaugeCaption}>
                {snapshot.safeToSpendToday >= 0
                  ? "Aman dibelanjakan hari ini"
                  : "Lewat batas hari ini"}
              </Text>
              <Text
                style={[
                  styles.heroAmount,
                  snapshot.safeToSpendToday < 0 && { color: accent.color },
                ]}
              >
                {formatIdr(snapshot.safeToSpendToday)}
              </Text>

              <View style={styles.track}>
                <View
                  style={[
                    styles.fill,
                    {
                      width: `${Math.round(drainRatio * 100)}%`,
                      backgroundColor: accent.color,
                    },
                  ]}
                />
              </View>

              <View style={styles.metricsRow}>
                <View style={styles.metricCol}>
                  <Text style={styles.metricLabel}>Besok → gajian</Text>
                  <Text style={styles.metricValue}>
                    {formatIdr(snapshot.futureDailyPace)}/hari
                  </Text>
                  {!snapshot.isPaydayReached && snapshot.daysAfterToday > 0 && (
                    <Text
                      style={[
                        styles.metricDelta,
                        {
                          color:
                            snapshot.futureDailyDelta < 0
                              ? UANGMU_COLORS.smoothing
                              : snapshot.futureDailyDelta > 0
                                ? UANGMU_COLORS.healthy
                                : UANGMU_COLORS.inkSubtle,
                        },
                      ]}
                    >
                      {snapshot.futureDailyDelta === 0
                        ? "Sesuai baseline"
                        : `${formatIdr(snapshot.futureDailyDelta, { signed: true })}/hari`}
                    </Text>
                  )}
                </View>

                <View style={styles.metricDivider} />

                <View style={styles.metricCol}>
                  <Text style={styles.metricLabel}>
                    {snapshot.eatingIntoSavings > 0
                      ? "Sisa target tabungan"
                      : "Sisa dana belanja"}
                  </Text>
                  <Text
                    style={[
                      styles.metricValue,
                      snapshot.eatingIntoSavings > 0 && {
                        color: UANGMU_COLORS.eatingSavings,
                      },
                    ]}
                  >
                    {snapshot.eatingIntoSavings > 0
                      ? formatIdr(snapshot.remainingSavingsTarget)
                      : formatIdr(snapshot.remainingSpendable)}
                  </Text>
                  <Text style={styles.metricSub}>
                    Target: {formatIdr(snapshot.savingsTarget)}
                  </Text>
                </View>
              </View>

              {snapshot.eatingIntoSavings > 0 && (
                <View
                  style={[
                    styles.callout,
                    { backgroundColor: UANGMU_COLORS.eatingSavingsBg },
                  ]}
                >
                  <Text
                    style={[
                      styles.calloutText,
                      { color: UANGMU_COLORS.eatingSavings },
                    ]}
                  >
                    Memakan target tabungan {formatIdr(snapshot.eatingIntoSavings)}.
                    {snapshot.deficitBeyondTotal > 0
                      ? ` Defisit melebihi total dana sebesar ${formatIdr(snapshot.deficitBeyondTotal)}.`
                      : ""}
                  </Text>
                </View>
              )}

              {snapshot.eatingIntoSavings === 0 &&
                !snapshot.isPaydayReached &&
                snapshot.safeToSpendToday < 0 &&
                snapshot.daysAfterToday > 0 && (
                  <View
                    style={[
                      styles.callout,
                      { backgroundColor: UANGMU_COLORS.smoothingBg },
                    ]}
                  >
                    <Text
                      style={[
                        styles.calloutText,
                        { color: UANGMU_COLORS.smoothing },
                      ]}
                    >
                      Kelebihan {formatIdr(Math.abs(snapshot.safeToSpendToday))} hari ini diratakan ke{" "}
                      {snapshot.daysAfterToday} hari berikutnya ({formatIdr(snapshot.futureDailyDelta, { signed: true })}/hari dari baseline).
                    </Text>
                  </View>
                )}
            </View>

            <Text style={styles.feedHeading}>Pengeluaran</Text>
          </View>
        }
        renderSectionHeader={({ section }) => (
          <Text style={styles.sectionHeader}>{section.title}</Text>
        )}
        renderItem={({ item }) => {
          const isDisputed = item.status === "disputed";
          const dailyImpact = computeEntryDailyImpact(
            item.amount,
            item.occurredDateKey,
            snapshot.paydayDateKey
          );
          return (
            <Pressable
              onPress={() => onSelectEntry(item)}
              style={({ pressed }) => [
                styles.row,
                pressed && styles.rowPressed,
              ]}
            >
              <View style={styles.rowLeft}>
                <Text
                  style={[
                    styles.rowMerchant,
                    isDisputed && styles.rowMuted,
                  ]}
                  numberOfLines={1}
                >
                  {item.merchant}
                </Text>
                <Text style={styles.rowTime}>
                  {formatWibTime(item.occurredAt)} WIB
                  {isDisputed ? " · Diabaikan" : ""}
                </Text>
              </View>
              <View style={styles.rowRight}>
                <Text
                  style={[
                    styles.rowAmount,
                    isDisputed && styles.rowMutedStrike,
                  ]}
                >
                  {formatIdr(item.amount)}
                </Text>
                {!isDisputed && (
                  <Text style={styles.rowImpact}>
                    -{formatIdr(dailyImpact)}/hari
                  </Text>
                )}
              </View>
            </Pressable>
          );
        }}
        ListEmptyComponent={
          <View style={styles.emptyBox}>
            <Text style={styles.emptyTitle}>Belum ada pengeluaran tercatat</Text>
            <Text style={styles.emptySubtitle}>
              Transaksi Bank Jago akan muncul otomatis di sini, atau tekan + untuk mencatat manual.
            </Text>
          </View>
        }
      />

      <Pressable
        onPress={onOpenManualSpend}
        style={({ pressed }) => [styles.fab, pressed && styles.fabPressed]}
        accessibilityLabel="Catat pengeluaran manual"
      >
        <Text style={styles.fabText}>+</Text>
      </Pressable>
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
  },
  brand: {
    fontSize: 20,
    fontWeight: "800",
    color: UANGMU_COLORS.ink,
    letterSpacing: -0.6,
  },
  settingsBtn: {
    paddingHorizontal: 12,
    paddingVertical: 6,
    borderRadius: UANGMU_RADIUS.pill,
    borderWidth: 1,
    borderColor: UANGMU_COLORS.border,
  },
  settingsBtnText: {
    fontSize: 12,
    fontWeight: "600",
    color: UANGMU_COLORS.ink,
  },
  listContent: {
    paddingHorizontal: UANGMU_SPACING.xl,
    paddingBottom: 110,
  },
  paydayCard: {
    borderWidth: 1,
    borderColor: UANGMU_COLORS.payday,
    backgroundColor: UANGMU_COLORS.paydayBg,
    borderRadius: UANGMU_RADIUS.lg,
    padding: UANGMU_SPACING.lg,
    marginBottom: UANGMU_SPACING.md,
  },
  paydayTitle: {
    fontSize: 16,
    fontWeight: "800",
    color: UANGMU_COLORS.payday,
  },
  paydayBody: {
    fontSize: 13,
    lineHeight: 19,
    color: UANGMU_COLORS.ink,
    marginTop: 4,
  },
  paydayBtn: {
    marginTop: UANGMU_SPACING.md,
    backgroundColor: UANGMU_COLORS.ink,
    borderRadius: UANGMU_RADIUS.md,
    paddingVertical: 11,
    alignItems: "center",
  },
  paydayBtnText: {
    color: "#FFFFFF",
    fontSize: 13,
    fontWeight: "700",
  },
  gaugeCard: {
    borderWidth: 1,
    borderColor: UANGMU_COLORS.border,
    borderRadius: UANGMU_RADIUS.xl,
    padding: UANGMU_SPACING.xl,
    backgroundColor: UANGMU_COLORS.background,
    marginTop: UANGMU_SPACING.xs,
  },
  stateRow: {
    flexDirection: "row",
    alignItems: "center",
    marginBottom: UANGMU_SPACING.lg,
  },
  dot: {
    width: 8,
    height: 8,
    borderRadius: 4,
    marginRight: 6,
  },
  stateLabel: {
    fontSize: 12,
    fontWeight: "700",
    flex: 1,
  },
  daysBadge: {
    fontSize: 12,
    fontWeight: "600",
    color: UANGMU_COLORS.inkMuted,
  },
  gaugeCaption: {
    fontSize: 13,
    color: UANGMU_COLORS.inkMuted,
  },
  heroAmount: {
    fontSize: 40,
    fontWeight: "800",
    color: UANGMU_COLORS.ink,
    letterSpacing: -1.2,
    marginTop: 2,
  },
  track: {
    height: 8,
    borderRadius: 4,
    backgroundColor: UANGMU_COLORS.surface,
    overflow: "hidden",
    marginTop: UANGMU_SPACING.lg,
    marginBottom: UANGMU_SPACING.lg,
  },
  fill: {
    height: "100%",
    borderRadius: 4,
  },
  metricsRow: {
    flexDirection: "row",
    alignItems: "flex-start",
  },
  metricCol: {
    flex: 1,
  },
  metricDivider: {
    width: 1,
    backgroundColor: UANGMU_COLORS.border,
    alignSelf: "stretch",
    marginHorizontal: UANGMU_SPACING.md,
  },
  metricLabel: {
    fontSize: 11,
    fontWeight: "600",
    color: UANGMU_COLORS.inkSubtle,
  },
  metricValue: {
    fontSize: 16,
    fontWeight: "800",
    color: UANGMU_COLORS.ink,
    marginTop: 2,
  },
  metricDelta: {
    fontSize: 12,
    fontWeight: "600",
    marginTop: 2,
  },
  metricSub: {
    fontSize: 11,
    color: UANGMU_COLORS.inkSubtle,
    marginTop: 2,
  },
  callout: {
    marginTop: UANGMU_SPACING.lg,
    padding: UANGMU_SPACING.md,
    borderRadius: UANGMU_RADIUS.md,
  },
  calloutText: {
    fontSize: 12,
    lineHeight: 18,
    fontWeight: "600",
  },
  feedHeading: {
    fontSize: 12,
    fontWeight: "700",
    color: UANGMU_COLORS.inkSubtle,
    textTransform: "uppercase",
    letterSpacing: 0.7,
    marginTop: UANGMU_SPACING.xl,
    marginBottom: UANGMU_SPACING.sm,
  },
  sectionHeader: {
    fontSize: 13,
    fontWeight: "700",
    color: UANGMU_COLORS.inkMuted,
    marginTop: UANGMU_SPACING.md,
    marginBottom: 4,
  },
  row: {
    flexDirection: "row",
    justifyContent: "space-between",
    alignItems: "center",
    paddingVertical: 14,
    borderBottomWidth: 1,
    borderBottomColor: UANGMU_COLORS.border,
  },
  rowPressed: {
    opacity: 0.6,
  },
  rowLeft: {
    flex: 1,
    paddingRight: UANGMU_SPACING.md,
  },
  rowMerchant: {
    fontSize: 15,
    fontWeight: "600",
    color: UANGMU_COLORS.ink,
  },
  rowTime: {
    fontSize: 12,
    color: UANGMU_COLORS.inkSubtle,
    marginTop: 2,
  },
  rowRight: {
    alignItems: "flex-end",
  },
  rowAmount: {
    fontSize: 15,
    fontWeight: "700",
    color: UANGMU_COLORS.ink,
  },
  rowImpact: {
    fontSize: 11,
    color: UANGMU_COLORS.inkSubtle,
    marginTop: 2,
  },
  rowMuted: {
    color: UANGMU_COLORS.inkSubtle,
  },
  rowMutedStrike: {
    color: UANGMU_COLORS.inkSubtle,
    textDecorationLine: "line-through",
  },
  emptyBox: {
    paddingVertical: UANGMU_SPACING.xxl,
    alignItems: "center",
  },
  emptyTitle: {
    fontSize: 15,
    fontWeight: "700",
    color: UANGMU_COLORS.ink,
  },
  emptySubtitle: {
    fontSize: 13,
    color: UANGMU_COLORS.inkMuted,
    textAlign: "center",
    marginTop: 6,
    lineHeight: 19,
  },
  fab: {
    position: "absolute",
    right: UANGMU_SPACING.xl,
    bottom: UANGMU_SPACING.xl,
    width: 56,
    height: 56,
    borderRadius: 28,
    backgroundColor: UANGMU_COLORS.ink,
    justifyContent: "center",
    alignItems: "center",
    elevation: 4,
    shadowColor: "#000",
    shadowOpacity: 0.16,
    shadowRadius: 8,
    shadowOffset: { width: 0, height: 3 },
  },
  fabPressed: {
    opacity: 0.8,
  },
  fabText: {
    color: "#FFFFFF",
    fontSize: 28,
    fontWeight: "400",
    marginTop: -2,
  },
});
