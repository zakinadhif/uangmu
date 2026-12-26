import React, { useEffect, useState } from "react";
import { StyleSheet, TextInput, View } from "react-native";
import * as Haptics from "expo-haptics";
import {
  AlertDialog,
  Box,
  Button,
  Column,
  HorizontalDivider,
  ModalBottomSheet,
  OutlinedButton,
  OutlinedCard,
  RNHostView,
  Row,
  Spacer,
  Text,
  TextButton,
} from "@expo/ui/jetpack-compose";
import {
  background,
  clickable,
  fillMaxWidth,
  height,
  padding,
  paddingAll,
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
  type SpendingEntry,
} from "@uangmu/shared";
import { UANGMU_COLORS } from "../theme/uangmu";
import { M3Host } from "./M3Host";

interface EntryDetailSheetProps {
  entry: (SpendingEntry & { evidences: EntryEvidence[] }) | null;
  paydayDateKey: string;
  onClose: () => void;
  onToggleDispute: (
    entryId: string,
    nextStatus: "active" | "disputed"
  ) => Promise<void>;
  onSaveEdit: (
    entryId: string,
    updates: { amount: number; merchant: string; note: string | null }
  ) => Promise<void>;
  onUnmergeEvidence: (evidence: EntryEvidence) => Promise<void>;
  onDeleteEntry: (entryId: string) => Promise<void>;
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
  onDeleteEntry,
}: EntryDetailSheetProps) {
  const [editing, setEditing] = useState(false);
  const [merchantText, setMerchantText] = useState("");
  const [amountText, setAmountText] = useState("");
  const [noteText, setNoteText] = useState("");
  const [expandedEvidenceId, setExpandedEvidenceId] = useState<string | null>(
    null
  );
  const [confirmDeleteOpen, setConfirmDeleteOpen] = useState(false);

  const entryId = entry?.id ?? null;

  useEffect(() => {
    if (entry) {
      setMerchantText(entry.merchant);
      setAmountText(String(entry.amount));
      setNoteText(entry.note ?? "");
    }
    setEditing(false);
    setExpandedEvidenceId(null);
    setConfirmDeleteOpen(false);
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
    await Haptics.impactAsync(Haptics.ImpactFeedbackStyle.Medium).catch(
      () => {}
    );
    onClose();
  };

  const handleConfirmDelete = async () => {
    setConfirmDeleteOpen(false);
    await onDeleteEntry(entry.id);
    await Haptics.impactAsync(Haptics.ImpactFeedbackStyle.Medium).catch(
      () => {}
    );
    onClose();
  };

  return (
    <M3Host>
      <ModalBottomSheet
        onDismissRequest={onClose}
        skipPartiallyExpanded
        containerColor={UANGMU_COLORS.background}
        contentColor={UANGMU_COLORS.ink}
      >
        <Column
          modifiers={[
            fillMaxWidth(),
            verticalScroll(),
            padding(24, 4, 24, 32),
          ]}
        >
          <Row
            modifiers={[fillMaxWidth()]}
            horizontalArrangement="spaceBetween"
            verticalAlignment="center"
          >
            <Text
              color={UANGMU_COLORS.ink}
              style={{ typography: "titleMedium", fontWeight: "700" }}
            >
              Detail & Bukti Sumber
            </Text>
            <TextButton onClick={onClose}>
              <Text color={UANGMU_COLORS.inkMuted}>Tutup</Text>
            </TextButton>
          </Row>

          <Spacer modifiers={[height(8)]} />

          <Text
            color={isDisputed ? UANGMU_COLORS.inkSubtle : UANGMU_COLORS.ink}
            style={{
              fontSize: 34,
              fontWeight: "800",
              letterSpacing: -0.8,
              textDecoration: isDisputed ? "lineThrough" : "none",
            }}
          >
            {formatIdr(entry.amount)}
          </Text>
          <Spacer modifiers={[height(4)]} />
          <Text
            color={UANGMU_COLORS.ink}
            style={{ typography: "titleMedium", fontWeight: "600" }}
          >
            {entry.merchant}
          </Text>
          <Spacer modifiers={[height(4)]} />
          <Text
            color={UANGMU_COLORS.inkMuted}
            style={{ typography: "bodySmall" }}
          >
            {formatWibDateLabel(entry.occurredDateKey)} ·{" "}
            {formatWibTime(entry.occurredAt)} WIB
            {isDisputed
              ? " · Diabaikan"
              : ` · Dampak -${formatIdr(dailyImpact)}/hari`}
          </Text>

          <Spacer modifiers={[height(14)]} />
          <HorizontalDivider color={UANGMU_COLORS.border} thickness={1} />
          <Spacer modifiers={[height(14)]} />

          {editing ? (
            <Column
              modifiers={[
                fillMaxWidth(),
                background(UANGMU_COLORS.surface),
                paddingAll(14),
              ]}
            >
              <Text
                color={UANGMU_COLORS.inkMuted}
                style={{ typography: "labelMedium", fontWeight: "600" }}
              >
                Nominal (Rp)
              </Text>
              <Spacer modifiers={[height(4)]} />
              <RNHostView matchContents={{ vertical: true }}>
                <TextInput
                  style={styles.input}
                  keyboardType="number-pad"
                  value={amountText}
                  onChangeText={(t) => setAmountText(t.replace(/\D/g, ""))}
                />
              </RNHostView>

              <Spacer modifiers={[height(10)]} />
              <Text
                color={UANGMU_COLORS.inkMuted}
                style={{ typography: "labelMedium", fontWeight: "600" }}
              >
                Merchant
              </Text>
              <Spacer modifiers={[height(4)]} />
              <RNHostView matchContents={{ vertical: true }}>
                <TextInput
                  style={styles.input}
                  value={merchantText}
                  onChangeText={setMerchantText}
                />
              </RNHostView>

              <Spacer modifiers={[height(10)]} />
              <Text
                color={UANGMU_COLORS.inkMuted}
                style={{ typography: "labelMedium", fontWeight: "600" }}
              >
                Catatan
              </Text>
              <Spacer modifiers={[height(4)]} />
              <RNHostView matchContents={{ vertical: true }}>
                <TextInput
                  style={styles.input}
                  value={noteText}
                  onChangeText={setNoteText}
                  placeholder="Opsional"
                  placeholderTextColor={UANGMU_COLORS.inkSubtle}
                />
              </RNHostView>

              <Spacer modifiers={[height(14)]} />
              <Row modifiers={[fillMaxWidth()]}>
                <OutlinedButton
                  onClick={() => setEditing(false)}
                  modifiers={[weight(1)]}
                >
                  <Text color={UANGMU_COLORS.ink}>Batal</Text>
                </OutlinedButton>
                <Spacer modifiers={[width(10)]} />
                <Button
                  onClick={() => void handleSaveEdit()}
                  modifiers={[weight(1)]}
                  colors={{
                    containerColor: UANGMU_COLORS.ink,
                    contentColor: "#FFFFFF",
                  }}
                >
                  <Text color="#FFFFFF">Simpan</Text>
                </Button>
              </Row>
            </Column>
          ) : (
            <Row modifiers={[fillMaxWidth()]}>
              <OutlinedButton
                onClick={() => {
                  setMerchantText(entry.merchant);
                  setAmountText(String(entry.amount));
                  setNoteText(entry.note ?? "");
                  setEditing(true);
                }}
                modifiers={[weight(1)]}
              >
                <Text color={UANGMU_COLORS.ink}>Edit</Text>
              </OutlinedButton>
              <Spacer modifiers={[width(10)]} />
              <Button
                onClick={() => void handleDispute()}
                modifiers={[weight(1)]}
                colors={{
                  containerColor: isDisputed
                    ? UANGMU_COLORS.healthyBg
                    : UANGMU_COLORS.eatingSavingsBg,
                  contentColor: isDisputed
                    ? UANGMU_COLORS.healthy
                    : UANGMU_COLORS.eatingSavings,
                }}
              >
                <Text
                  color={
                    isDisputed
                      ? UANGMU_COLORS.healthy
                      : UANGMU_COLORS.eatingSavings
                  }
                  style={{ fontWeight: "700" }}
                >
                  {isDisputed ? "Pulihkan" : "Bukan pengeluaran"}
                </Text>
              </Button>
            </Row>
          )}

          <Spacer modifiers={[height(20)]} />
          <Text
            color={UANGMU_COLORS.inkMuted}
            style={{
              typography: "labelSmall",
              fontWeight: "700",
              letterSpacing: 0.6,
            }}
          >
            {`BUKTI TERLAMPIR (${entry.evidences.length})`}
          </Text>
          <Spacer modifiers={[height(8)]} />

          {entry.evidences.map((ev) => {
            const expanded = expandedEvidenceId === ev.id;
            return (
              <Column key={ev.id} modifiers={[fillMaxWidth()]}>
                <OutlinedCard
                  modifiers={[fillMaxWidth()]}
                  colors={{
                    containerColor: UANGMU_COLORS.background,
                    contentColor: UANGMU_COLORS.ink,
                  }}
                  border={{ width: 1, color: UANGMU_COLORS.border }}
                >
                  <Column modifiers={[fillMaxWidth()]}>
                    <Row
                      modifiers={[
                        fillMaxWidth(),
                        clickable(() =>
                          setExpandedEvidenceId(expanded ? null : ev.id)
                        ),
                        paddingAll(14),
                      ]}
                      horizontalArrangement="spaceBetween"
                      verticalAlignment="center"
                    >
                      <Column modifiers={[weight(1)]}>
                        <Text
                          color={UANGMU_COLORS.ink}
                          style={{ typography: "titleSmall", fontWeight: "700" }}
                        >
                          {channelLabel(ev.channel)}
                        </Text>
                        <Text
                          color={UANGMU_COLORS.inkMuted}
                          style={{ typography: "bodySmall" }}
                          maxLines={2}
                        >
                          {ev.rawSummary}
                        </Text>
                      </Column>
                      <Spacer modifiers={[width(10)]} />
                      <Text
                        color={UANGMU_COLORS.inkMuted}
                        style={{ fontSize: 18, fontWeight: "600" }}
                      >
                        {expanded ? "−" : "+"}
                      </Text>
                    </Row>

                    {expanded && (
                      <Box
                        modifiers={[
                          fillMaxWidth(),
                          background(UANGMU_COLORS.surface),
                          paddingAll(12),
                        ]}
                      >
                        <Column modifiers={[fillMaxWidth()]}>
                          <RNHostView matchContents={{ vertical: true }}>
                            <View>
                              <Text
                                color={UANGMU_COLORS.inkMuted}
                                style={{
                                  fontFamily: "monospace",
                                  fontSize: 11,
                                }}
                              >
                                {ev.rawPayload}
                              </Text>
                            </View>
                          </RNHostView>
                          {entry.evidences.length > 1 && (
                            <>
                              <Spacer modifiers={[height(10)]} />
                              <OutlinedButton
                                onClick={() => void onUnmergeEvidence(ev)}
                                modifiers={[fillMaxWidth()]}
                              >
                                <Text color={UANGMU_COLORS.ink}>
                                  Pisahkan menjadi entri tersendiri
                                </Text>
                              </OutlinedButton>
                            </>
                          )}
                        </Column>
                      </Box>
                    )}
                  </Column>
                </OutlinedCard>
                <Spacer modifiers={[height(8)]} />
              </Column>
            );
          })}

          <Spacer modifiers={[height(12)]} />
          <TextButton
            onClick={() => setConfirmDeleteOpen(true)}
            modifiers={[fillMaxWidth()]}
          >
            <Text
              color={UANGMU_COLORS.eatingSavings}
              style={{ fontWeight: "700" }}
            >
              Hapus pengeluaran permanen
            </Text>
          </TextButton>
        </Column>
      </ModalBottomSheet>

      {confirmDeleteOpen && (
        <AlertDialog onDismissRequest={() => setConfirmDeleteOpen(false)}>
          <AlertDialog.Title>
            <Text>Hapus pengeluaran?</Text>
          </AlertDialog.Title>
          <AlertDialog.Text>
            <Text>
              {`${entry.merchant} (${formatIdr(entry.amount)}) akan dihapus permanen beserta bukti terlampirnya.`}
            </Text>
          </AlertDialog.Text>
          <AlertDialog.DismissButton>
            <TextButton onClick={() => setConfirmDeleteOpen(false)}>
              <Text>Batal</Text>
            </TextButton>
          </AlertDialog.DismissButton>
          <AlertDialog.ConfirmButton>
            <TextButton onClick={() => void handleConfirmDelete()}>
              <Text color={UANGMU_COLORS.eatingSavings}>Hapus</Text>
            </TextButton>
          </AlertDialog.ConfirmButton>
        </AlertDialog>
      )}
    </M3Host>
  );
}

const styles = StyleSheet.create({
  input: {
    backgroundColor: UANGMU_COLORS.background,
    borderWidth: 1,
    borderColor: UANGMU_COLORS.border,
    borderRadius: 8,
    paddingHorizontal: 12,
    paddingVertical: 10,
    fontSize: 14,
    color: UANGMU_COLORS.ink,
  },
});
