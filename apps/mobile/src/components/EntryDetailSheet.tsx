import React, { useEffect, useState } from "react";
import {
  Modal,
  Pressable,
  ScrollView,
  StyleSheet,
  Text,
  TextInput,
  View,
} from "react-native";
import * as Haptics from "expo-haptics";
import {
  computeEntryDailyImpact,
  formatIdr,
  formatWibDateLabel,
  formatWibTime,
  type EntryEvidence,
  type SpendingEntry,
} from "@uangmu/shared";
import { UANGMU_COLORS, UANGMU_RADIUS, UANGMU_SPACING } from "../theme/uangmu";

interface EntryDetailSheetProps {
  entry: (SpendingEntry & { evidences: EntryEvidence[] }) | null;
  paydayDateKey: string;
  onClose: () => void;
  onToggleDispute: (entryId: string, nextStatus: "active" | "disputed") => Promise<void>;
  onSaveEdit: (
    entryId: string,
    updates: { amount: number; merchant: string; note: string | null }
  ) => Promise<void>;
  onUnmergeEvidence: (evidence: EntryEvidence) => Promise<void>;
}

function channelLabel(channel: EntryEvidence["channel"]): string {
  switch (channel) {
    case "android_notification":
      return "Notifikasi Android";
    case "email":
      return "Email Struk";
    case "manual":
      return "Input Manual";
  }
}

export function EntryDetailSheet({
  entry,
  paydayDateKey,
  onClose,
  onToggleDispute,
  onSaveEdit,
  onUnmergeEvidence,
}: EntryDetailSheetProps) {
  const [editing, setEditing] = useState(false);
  const [merchantText, setMerchantText] = useState("");
  const [amountText, setAmountText] = useState("");
  const [noteText, setNoteText] = useState("");
  const [expandedEvidenceId, setExpandedEvidenceId] = useState<string | null>(null);

  const entryId = entry?.id ?? null;

  useEffect(() => {
    if (entry) {
      setMerchantText(entry.merchant);
      setAmountText(String(entry.amount));
      setNoteText(entry.note ?? "");
    }
    setEditing(false);
    setExpandedEvidenceId(null);
    // Reset only when switching to a different transaction ID, not on background refresh
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [entryId]);

  if (!entry) return null;

  const dailyImpact = computeEntryDailyImpact(
    entry.amount,
    entry.occurredDateKey,
    paydayDateKey
  );
  const isDisputed = entry.status === "disputed";

  const handleSaveEdit = async () => {
    const parsedAmount = Number.parseInt(amountText.replace(/\D/g, ""), 10) || 0;
    if (parsedAmount <= 0 || !merchantText.trim()) return;
    await onSaveEdit(entry.id, {
      amount: parsedAmount,
      merchant: merchantText.trim(),
      note: noteText.trim() || null,
    });
    await Haptics.selectionAsync().catch(() => {});
    setEditing(false);
  };

  const handleDispute = async () => {
    await onToggleDispute(entry.id, isDisputed ? "active" : "disputed");
    await Haptics.impactAsync(Haptics.ImpactFeedbackStyle.Medium).catch(() => {});
    onClose();
  };

  return (
    <Modal
      visible={Boolean(entry)}
      transparent
      animationType="slide"
      onRequestClose={onClose}
    >
      <View style={styles.backdrop}>
        <Pressable style={styles.dismissArea} onPress={onClose} />
        <View style={styles.sheet}>
          <View style={styles.handle} />
          <View style={styles.headerRow}>
            <Text style={styles.title}>Detail & Bukti Sumber</Text>
            <Pressable onPress={onClose} hitSlop={10}>
              <Text style={styles.closeText}>Tutup</Text>
            </Pressable>
          </View>

          <ScrollView showsVerticalScrollIndicator={false}>
            <View style={styles.heroBlock}>
              <Text style={[styles.amount, isDisputed && styles.strikethrough]}>
                {formatIdr(entry.amount)}
              </Text>
              <Text style={styles.merchant}>{entry.merchant}</Text>
              <Text style={styles.meta}>
                {formatWibDateLabel(entry.occurredDateKey)} · {formatWibTime(entry.occurredAt)} WIB
                {isDisputed
                  ? " · Diabaikan"
                  : ` · Dampak -${formatIdr(dailyImpact)}/hari`}
              </Text>
            </View>

            {editing ? (
              <View style={styles.editBox}>
                <Text style={styles.fieldLabel}>Nominal (Rp)</Text>
                <TextInput
                  style={styles.input}
                  keyboardType="number-pad"
                  value={amountText}
                  onChangeText={(t) => setAmountText(t.replace(/\D/g, ""))}
                />
                <Text style={styles.fieldLabel}>Merchant</Text>
                <TextInput
                  style={styles.input}
                  value={merchantText}
                  onChangeText={setMerchantText}
                />
                <Text style={styles.fieldLabel}>Catatan</Text>
                <TextInput
                  style={styles.input}
                  value={noteText}
                  onChangeText={setNoteText}
                  placeholder="Opsional"
                />
                <View style={styles.editActions}>
                  <Pressable
                    style={styles.secondaryBtn}
                    onPress={() => setEditing(false)}
                  >
                    <Text style={styles.secondaryBtnText}>Batal</Text>
                  </Pressable>
                  <Pressable
                    style={styles.primaryBtn}
                    onPress={() => void handleSaveEdit()}
                  >
                    <Text style={styles.primaryBtnText}>Simpan</Text>
                  </Pressable>
                </View>
              </View>
            ) : (
              <View style={styles.actionRow}>
                <Pressable
                  style={styles.secondaryBtn}
                  onPress={() => {
                    setMerchantText(entry.merchant);
                    setAmountText(String(entry.amount));
                    setNoteText(entry.note ?? "");
                    setEditing(true);
                  }}
                >
                  <Text style={styles.secondaryBtnText}>Edit nominal / nama</Text>
                </Pressable>
                <Pressable
                  style={[
                    styles.disputeBtn,
                    isDisputed && styles.restoreBtn,
                  ]}
                  onPress={() => void handleDispute()}
                >
                  <Text
                    style={[
                      styles.disputeBtnText,
                      isDisputed && styles.restoreBtnText,
                    ]}
                  >
                    {isDisputed ? "Pulihkan" : "Bukan pengeluaran"}
                  </Text>
                </Pressable>
              </View>
            )}

            <Text style={styles.sectionTitle}>
              Bukti Terlampir ({entry.evidences.length})
            </Text>
            {entry.evidences.map((ev) => {
              const expanded = expandedEvidenceId === ev.id;
              return (
                <View key={ev.id} style={styles.evidenceCard}>
                  <Pressable
                    onPress={() =>
                      setExpandedEvidenceId(expanded ? null : ev.id)
                    }
                    style={styles.evidenceHeader}
                  >
                    <View style={{ flex: 1 }}>
                      <Text style={styles.evidenceChannel}>
                        {channelLabel(ev.channel)}
                      </Text>
                      <Text style={styles.evidenceSummary} numberOfLines={2}>
                        {ev.rawSummary}
                      </Text>
                    </View>
                    <Text style={styles.expandGlyph}>{expanded ? "−" : "+"}</Text>
                  </Pressable>

                  {expanded && (
                    <View style={styles.evidenceBody}>
                      <Text style={styles.evidencePayload}>{ev.rawPayload}</Text>
                      {entry.evidences.length > 1 && (
                        <Pressable
                          style={styles.unmergeBtn}
                          onPress={() => void onUnmergeEvidence(ev)}
                        >
                          <Text style={styles.unmergeText}>
                            Pisahkan menjadi entri tersendiri
                          </Text>
                        </Pressable>
                      )}
                    </View>
                  )}
                </View>
              );
            })}
          </ScrollView>
        </View>
      </View>
    </Modal>
  );
}

const styles = StyleSheet.create({
  backdrop: {
    flex: 1,
    justifyContent: "flex-end",
    backgroundColor: "rgba(0,0,0,0.35)",
  },
  dismissArea: {
    flex: 1,
  },
  sheet: {
    maxHeight: "86%",
    backgroundColor: UANGMU_COLORS.background,
    borderTopLeftRadius: UANGMU_RADIUS.xl,
    borderTopRightRadius: UANGMU_RADIUS.xl,
    paddingHorizontal: UANGMU_SPACING.xl,
    paddingTop: UANGMU_SPACING.sm,
    paddingBottom: UANGMU_SPACING.xxl,
  },
  handle: {
    alignSelf: "center",
    width: 36,
    height: 4,
    borderRadius: 2,
    backgroundColor: UANGMU_COLORS.border,
    marginBottom: UANGMU_SPACING.lg,
  },
  headerRow: {
    flexDirection: "row",
    justifyContent: "space-between",
    alignItems: "center",
    marginBottom: UANGMU_SPACING.md,
  },
  title: {
    fontSize: 16,
    fontWeight: "700",
    color: UANGMU_COLORS.ink,
  },
  closeText: {
    fontSize: 14,
    color: UANGMU_COLORS.inkMuted,
  },
  heroBlock: {
    paddingVertical: UANGMU_SPACING.md,
    borderBottomWidth: 1,
    borderBottomColor: UANGMU_COLORS.border,
    marginBottom: UANGMU_SPACING.lg,
  },
  amount: {
    fontSize: 34,
    fontWeight: "800",
    color: UANGMU_COLORS.ink,
    letterSpacing: -0.8,
  },
  strikethrough: {
    textDecorationLine: "line-through",
    color: UANGMU_COLORS.inkSubtle,
  },
  merchant: {
    fontSize: 17,
    fontWeight: "600",
    color: UANGMU_COLORS.ink,
    marginTop: 4,
  },
  meta: {
    fontSize: 13,
    color: UANGMU_COLORS.inkMuted,
    marginTop: 6,
  },
  actionRow: {
    flexDirection: "row",
    gap: 10,
    marginBottom: UANGMU_SPACING.xl,
  },
  secondaryBtn: {
    flex: 1,
    borderWidth: 1,
    borderColor: UANGMU_COLORS.border,
    borderRadius: UANGMU_RADIUS.md,
    paddingVertical: 12,
    alignItems: "center",
  },
  secondaryBtnText: {
    fontSize: 13,
    fontWeight: "600",
    color: UANGMU_COLORS.ink,
  },
  primaryBtn: {
    flex: 1,
    backgroundColor: UANGMU_COLORS.ink,
    borderRadius: UANGMU_RADIUS.md,
    paddingVertical: 12,
    alignItems: "center",
  },
  primaryBtnText: {
    fontSize: 13,
    fontWeight: "700",
    color: "#FFFFFF",
  },
  disputeBtn: {
    flex: 1,
    borderWidth: 1,
    borderColor: UANGMU_COLORS.eatingSavings,
    backgroundColor: UANGMU_COLORS.eatingSavingsBg,
    borderRadius: UANGMU_RADIUS.md,
    paddingVertical: 12,
    alignItems: "center",
  },
  disputeBtnText: {
    fontSize: 13,
    fontWeight: "700",
    color: UANGMU_COLORS.eatingSavings,
  },
  restoreBtn: {
    borderColor: UANGMU_COLORS.healthy,
    backgroundColor: UANGMU_COLORS.healthyBg,
  },
  restoreBtnText: {
    color: UANGMU_COLORS.healthy,
  },
  editBox: {
    marginBottom: UANGMU_SPACING.xl,
    padding: UANGMU_SPACING.md,
    borderRadius: UANGMU_RADIUS.md,
    backgroundColor: UANGMU_COLORS.surface,
  },
  fieldLabel: {
    fontSize: 12,
    fontWeight: "600",
    color: UANGMU_COLORS.inkMuted,
    marginBottom: 4,
    marginTop: 8,
  },
  input: {
    backgroundColor: UANGMU_COLORS.background,
    borderWidth: 1,
    borderColor: UANGMU_COLORS.border,
    borderRadius: UANGMU_RADIUS.sm,
    paddingHorizontal: 12,
    paddingVertical: 10,
    fontSize: 14,
    color: UANGMU_COLORS.ink,
  },
  editActions: {
    flexDirection: "row",
    gap: 10,
    marginTop: UANGMU_SPACING.md,
  },
  sectionTitle: {
    fontSize: 12,
    fontWeight: "700",
    color: UANGMU_COLORS.inkMuted,
    textTransform: "uppercase",
    letterSpacing: 0.6,
    marginBottom: UANGMU_SPACING.sm,
  },
  evidenceCard: {
    borderWidth: 1,
    borderColor: UANGMU_COLORS.border,
    borderRadius: UANGMU_RADIUS.md,
    marginBottom: UANGMU_SPACING.sm,
    backgroundColor: UANGMU_COLORS.background,
  },
  evidenceHeader: {
    flexDirection: "row",
    alignItems: "center",
    padding: UANGMU_SPACING.md,
    gap: 12,
  },
  evidenceChannel: {
    fontSize: 13,
    fontWeight: "700",
    color: UANGMU_COLORS.ink,
  },
  evidenceSummary: {
    fontSize: 12,
    color: UANGMU_COLORS.inkMuted,
    marginTop: 2,
  },
  expandGlyph: {
    fontSize: 18,
    fontWeight: "600",
    color: UANGMU_COLORS.inkMuted,
  },
  evidenceBody: {
    borderTopWidth: 1,
    borderTopColor: UANGMU_COLORS.border,
    padding: UANGMU_SPACING.md,
    backgroundColor: UANGMU_COLORS.surface,
  },
  evidencePayload: {
    fontSize: 11,
    fontFamily: "monospace",
    color: UANGMU_COLORS.inkMuted,
  },
  unmergeBtn: {
    marginTop: UANGMU_SPACING.md,
    paddingVertical: 8,
    alignItems: "center",
    borderRadius: UANGMU_RADIUS.sm,
    borderWidth: 1,
    borderColor: UANGMU_COLORS.borderStrong,
  },
  unmergeText: {
    fontSize: 12,
    fontWeight: "600",
    color: UANGMU_COLORS.ink,
  },
});
