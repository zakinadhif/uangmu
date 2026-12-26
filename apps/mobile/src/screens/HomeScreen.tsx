import React from "react";
import { StyleSheet } from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";
import {
  Box,
  Button,
  Column,
  FloatingActionButton,
  HorizontalDivider,
  LinearProgressIndicator,
  OutlinedButton,
  OutlinedCard,
  PullToRefreshBox,
  Row,
  Spacer,
  Text,
  VerticalDivider,
} from "@expo/ui/jetpack-compose";
import {
  align,
  background,
  clickable,
  clip,
  fillMaxSize,
  fillMaxWidth,
  height,
  padding,
  paddingAll,
  Shapes,
  size,
  verticalScroll,
  weight,
  width,
} from "@expo/ui/jetpack-compose/modifiers";
import {
  computeEntryDailyImpact,
  formatIdr,
  formatWibDateLabel,
  formatWibTime,
  type EntryEvidence,
  type RunwaySnapshot,
  type SpendingEntry,
} from "@uangmu/shared";
import { M3Host } from "../components/M3Host";
import { UANGMU_COLORS, getHealthAccent } from "../theme/uangmu";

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
      dateKey,
      title: formatWibDateLabel(dateKey, snapshot.todayDateKey),
      data,
    }));

  const drainRatio =
    snapshot.todayAllowance > 0
      ? Math.max(0, Math.min(1, snapshot.safeToSpendToday / snapshot.todayAllowance))
      : 0;

  return (
    <SafeAreaView style={styles.container} edges={["top", "left", "right"]}>
      <M3Host style={styles.host}>
        <Box modifiers={[fillMaxSize()]}>
          <Column modifiers={[fillMaxSize()]}>
            <Row
              modifiers={[fillMaxWidth(), padding(20, 12, 20, 12)]}
              horizontalArrangement="spaceBetween"
              verticalAlignment="center"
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
              <OutlinedButton onClick={onOpenSettings}>
                <Text
                  color={UANGMU_COLORS.ink}
                  style={{ typography: "labelLarge", fontWeight: "600" }}
                >
                  Pengaturan
                </Text>
              </OutlinedButton>
            </Row>

            <PullToRefreshBox
              isRefreshing={refreshing}
              onRefresh={onRefresh}
              modifiers={[fillMaxWidth(), weight(1)]}
            >
              <Column
                modifiers={[
                  fillMaxSize(),
                  verticalScroll(),
                  padding(20, 4, 20, 110),
                ]}
              >
                {snapshot.isPaydayReached && (
                  <>
                    <OutlinedCard
                      modifiers={[fillMaxWidth()]}
                      colors={{
                        containerColor: UANGMU_COLORS.paydayBg,
                        contentColor: UANGMU_COLORS.ink,
                      }}
                      border={{ width: 1, color: UANGMU_COLORS.payday }}
                    >
                      <Column modifiers={[fillMaxWidth(), paddingAll(16)]}>
                        <Text
                          color={UANGMU_COLORS.payday}
                          style={{ typography: "titleMedium", fontWeight: "800" }}
                        >
                          Siklus baru dimulai
                        </Text>
                        <Spacer modifiers={[height(4)]} />
                        <Text
                          color={UANGMU_COLORS.ink}
                          style={{ typography: "bodySmall" }}
                        >
                          {`Kamu berhasil menyisakan ${formatIdr(snapshot.actualSaved)} dari target ${formatIdr(snapshot.savingsTarget)}.${
                            snapshot.savingsShortfall > 0
                              ? ` Selisih ${formatIdr(snapshot.savingsShortfall)} dari target.`
                              : " Target tabungan tercapai."
                          }`}
                        </Text>
                        <Spacer modifiers={[height(12)]} />
                        <Button
                          onClick={onStartNewCycle}
                          modifiers={[fillMaxWidth()]}
                          colors={{
                            containerColor: UANGMU_COLORS.ink,
                            contentColor: "#FFFFFF",
                          }}
                        >
                          <Text color="#FFFFFF" style={{ fontWeight: "700" }}>
                            Mulai siklus berikutnya
                          </Text>
                        </Button>
                      </Column>
                    </OutlinedCard>
                    <Spacer modifiers={[height(12)]} />
                  </>
                )}

                <OutlinedCard
                  modifiers={[fillMaxWidth()]}
                  colors={{
                    containerColor: UANGMU_COLORS.background,
                    contentColor: UANGMU_COLORS.ink,
                  }}
                  border={{ width: 1, color: UANGMU_COLORS.border }}
                >
                  <Column modifiers={[fillMaxWidth(), paddingAll(22)]}>
                    <Row
                      modifiers={[fillMaxWidth()]}
                      verticalAlignment="center"
                    >
                      <Box
                        modifiers={[
                          size(8, 8),
                          clip(Shapes.Circle),
                          background(accent.color),
                        ]}
                      />
                      <Spacer modifiers={[width(6)]} />
                      <Text
                        color={accent.color}
                        style={{ typography: "labelMedium", fontWeight: "700" }}
                        modifiers={[weight(1)]}
                      >
                        {accent.label}
                      </Text>
                      <Text
                        color={UANGMU_COLORS.inkMuted}
                        style={{ typography: "labelMedium", fontWeight: "600" }}
                      >
                        {snapshot.isPaydayReached
                          ? "Hari gajian"
                          : `${snapshot.daysRemainingInclToday} hari ke gajian`}
                      </Text>
                    </Row>

                    <Spacer modifiers={[height(16)]} />

                    <Text
                      color={UANGMU_COLORS.inkMuted}
                      style={{ typography: "bodySmall" }}
                    >
                      {snapshot.safeToSpendToday >= 0
                        ? "Aman dibelanjakan hari ini"
                        : "Lewat batas hari ini"}
                    </Text>
                    <Spacer modifiers={[height(2)]} />
                    <Text
                      color={
                        snapshot.safeToSpendToday < 0
                          ? accent.color
                          : UANGMU_COLORS.ink
                      }
                      style={{
                        fontSize: 40,
                        fontWeight: "800",
                        letterSpacing: -1.2,
                      }}
                    >
                      {formatIdr(snapshot.safeToSpendToday)}
                    </Text>

                    <Spacer modifiers={[height(16)]} />

                    <LinearProgressIndicator
                      progress={drainRatio}
                      color={accent.color}
                      trackColor={UANGMU_COLORS.surface}
                      strokeCap="round"
                      modifiers={[fillMaxWidth(), height(8)]}
                    />

                    <Spacer modifiers={[height(18)]} />

                    <Row modifiers={[fillMaxWidth()]} verticalAlignment="top">
                      <Column modifiers={[weight(1)]}>
                        <Text
                          color={UANGMU_COLORS.inkSubtle}
                          style={{ typography: "labelSmall", fontWeight: "600" }}
                        >
                          Besok → gajian
                        </Text>
                        <Spacer modifiers={[height(2)]} />
                        <Text
                          color={UANGMU_COLORS.ink}
                          style={{ typography: "titleMedium", fontWeight: "800" }}
                        >
                          {`${formatIdr(snapshot.futureDailyPace)}/hari`}
                        </Text>
                        {!snapshot.isPaydayReached && snapshot.daysAfterToday > 0 && (
                          <Text
                            color={
                              snapshot.futureDailyDelta < 0
                                ? UANGMU_COLORS.smoothing
                                : snapshot.futureDailyDelta > 0
                                  ? UANGMU_COLORS.healthy
                                  : UANGMU_COLORS.inkSubtle
                            }
                            style={{ typography: "labelSmall", fontWeight: "600" }}
                          >
                            {snapshot.futureDailyDelta === 0
                              ? "Sesuai baseline"
                              : `${formatIdr(snapshot.futureDailyDelta, { signed: true })}/hari`}
                          </Text>
                        )}
                      </Column>

                      <Spacer modifiers={[width(12)]} />
                      <VerticalDivider
                        color={UANGMU_COLORS.border}
                        thickness={1}
                        modifiers={[height(54)]}
                      />
                      <Spacer modifiers={[width(12)]} />

                      <Column modifiers={[weight(1)]}>
                        <Text
                          color={UANGMU_COLORS.inkSubtle}
                          style={{ typography: "labelSmall", fontWeight: "600" }}
                        >
                          {snapshot.eatingIntoSavings > 0
                            ? "Sisa target tabungan"
                            : "Sisa dana belanja"}
                        </Text>
                        <Spacer modifiers={[height(2)]} />
                        <Text
                          color={
                            snapshot.eatingIntoSavings > 0
                              ? UANGMU_COLORS.eatingSavings
                              : UANGMU_COLORS.ink
                          }
                          style={{ typography: "titleMedium", fontWeight: "800" }}
                        >
                          {snapshot.eatingIntoSavings > 0
                            ? formatIdr(snapshot.remainingSavingsTarget)
                            : formatIdr(snapshot.remainingSpendable)}
                        </Text>
                        <Text
                          color={UANGMU_COLORS.inkSubtle}
                          style={{ typography: "labelSmall" }}
                        >
                          {`Target: ${formatIdr(snapshot.savingsTarget)}`}
                        </Text>
                      </Column>
                    </Row>

                    {snapshot.eatingIntoSavings > 0 && (
                      <>
                        <Spacer modifiers={[height(16)]} />
                        <Box
                          modifiers={[
                            fillMaxWidth(),
                            clip(Shapes.RoundedCorner(12)),
                            background(UANGMU_COLORS.eatingSavingsBg),
                            paddingAll(12),
                          ]}
                        >
                          <Text
                            color={UANGMU_COLORS.eatingSavings}
                            style={{ typography: "bodySmall", fontWeight: "600" }}
                          >
                            {`Memakan target tabungan ${formatIdr(snapshot.eatingIntoSavings)}.${
                              snapshot.deficitBeyondTotal > 0
                                ? ` Defisit melebihi total dana sebesar ${formatIdr(snapshot.deficitBeyondTotal)}.`
                                : ""
                            }`}
                          </Text>
                        </Box>
                      </>
                    )}

                    {snapshot.eatingIntoSavings === 0 &&
                      !snapshot.isPaydayReached &&
                      snapshot.safeToSpendToday < 0 &&
                      snapshot.daysAfterToday > 0 && (
                        <>
                          <Spacer modifiers={[height(16)]} />
                          <Box
                            modifiers={[
                              fillMaxWidth(),
                              clip(Shapes.RoundedCorner(12)),
                              background(UANGMU_COLORS.smoothingBg),
                              paddingAll(12),
                            ]}
                          >
                            <Text
                              color={UANGMU_COLORS.smoothing}
                              style={{
                                typography: "bodySmall",
                                fontWeight: "600",
                              }}
                            >
                              {`Kelebihan ${formatIdr(Math.abs(snapshot.safeToSpendToday))} hari ini diratakan ke ${snapshot.daysAfterToday} hari berikutnya (${formatIdr(snapshot.futureDailyDelta, { signed: true })}/hari dari baseline).`}
                            </Text>
                          </Box>
                        </>
                      )}
                  </Column>
                </OutlinedCard>

                <Spacer modifiers={[height(24)]} />

                <Text
                  color={UANGMU_COLORS.inkSubtle}
                  style={{
                    typography: "labelSmall",
                    fontWeight: "700",
                    letterSpacing: 0.7,
                  }}
                >
                  PENGELUARAN
                </Text>

                {sections.length === 0 ? (
                  <Column
                    modifiers={[fillMaxWidth(), padding(16, 36, 16, 36)]}
                    horizontalAlignment="center"
                  >
                    <Text
                      color={UANGMU_COLORS.ink}
                      style={{ typography: "titleSmall", fontWeight: "700" }}
                    >
                      Belum ada pengeluaran tercatat
                    </Text>
                    <Spacer modifiers={[height(6)]} />
                    <Text
                      color={UANGMU_COLORS.inkMuted}
                      style={{
                        typography: "bodySmall",
                        textAlign: "center",
                      }}
                    >
                      Transaksi Bank Jago akan muncul otomatis di sini, atau tekan + untuk mencatat manual.
                    </Text>
                  </Column>
                ) : (
                  sections.map((section) => (
                    <Column key={section.dateKey} modifiers={[fillMaxWidth()]}>
                      <Spacer modifiers={[height(12)]} />
                      <Text
                        color={UANGMU_COLORS.inkMuted}
                        style={{ typography: "labelLarge", fontWeight: "700" }}
                      >
                        {section.title}
                      </Text>
                      <Spacer modifiers={[height(4)]} />
                      {section.data.map((item) => {
                        const isDisputed = item.status === "disputed";
                        const dailyImpact = computeEntryDailyImpact(
                          item.amount,
                          item.occurredDateKey,
                          snapshot.paydayDateKey
                        );
                        return (
                          <Column key={item.id} modifiers={[fillMaxWidth()]}>
                            <Row
                              modifiers={[
                                fillMaxWidth(),
                                clickable(() => onSelectEntry(item)),
                                padding(0, 14, 0, 14),
                              ]}
                              horizontalArrangement="spaceBetween"
                              verticalAlignment="center"
                            >
                              <Column modifiers={[weight(1)]}>
                                <Text
                                  color={
                                    isDisputed
                                      ? UANGMU_COLORS.inkSubtle
                                      : UANGMU_COLORS.ink
                                  }
                                  style={{
                                    typography: "bodyLarge",
                                    fontWeight: "600",
                                  }}
                                  maxLines={1}
                                >
                                  {item.merchant}
                                </Text>
                                <Text
                                  color={UANGMU_COLORS.inkSubtle}
                                  style={{ typography: "bodySmall" }}
                                >
                                  {`${formatWibTime(item.occurredAt)} WIB${isDisputed ? " · Diabaikan" : ""}`}
                                </Text>
                              </Column>
                              <Spacer modifiers={[width(12)]} />
                              <Column horizontalAlignment="end">
                                <Text
                                  color={
                                    isDisputed
                                      ? UANGMU_COLORS.inkSubtle
                                      : UANGMU_COLORS.ink
                                  }
                                  style={{
                                    typography: "bodyLarge",
                                    fontWeight: "700",
                                    textDecoration: isDisputed
                                      ? "lineThrough"
                                      : "none",
                                  }}
                                >
                                  {formatIdr(item.amount)}
                                </Text>
                                {!isDisputed && (
                                  <Text
                                    color={UANGMU_COLORS.inkSubtle}
                                    style={{ typography: "labelSmall" }}
                                  >
                                    {`-${formatIdr(dailyImpact)}/hari`}
                                  </Text>
                                )}
                              </Column>
                            </Row>
                            <HorizontalDivider
                              color={UANGMU_COLORS.border}
                              thickness={1}
                            />
                          </Column>
                        );
                      })}
                    </Column>
                  ))
                )}
              </Column>
            </PullToRefreshBox>
          </Column>

          <FloatingActionButton
            onClick={onOpenManualSpend}
            containerColor={UANGMU_COLORS.ink}
            modifiers={[align("bottomEnd"), padding(0, 0, 20, 24)]}
          >
            <FloatingActionButton.Icon>
              <Text
                color="#FFFFFF"
                style={{ fontSize: 28, fontWeight: "400" }}
              >
                +
              </Text>
            </FloatingActionButton.Icon>
          </FloatingActionButton>
        </Box>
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
