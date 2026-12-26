import React, { useState } from "react";
import { StyleSheet, TextInput, View } from "react-native";
import * as Haptics from "expo-haptics";
import {
  AssistChip,
  Button,
  Column,
  FlowRow,
  ModalBottomSheet,
  RNHostView,
  Row,
  Spacer,
  Text,
  TextButton,
} from "@expo/ui/jetpack-compose";
import {
  fillMaxWidth,
  height,
  padding,
  verticalScroll,
} from "@expo/ui/jetpack-compose/modifiers";
import { formatIdr } from "@uangmu/shared";
import { UANGMU_COLORS } from "../theme/uangmu";
import { M3Host } from "./M3Host";

interface ManualSpendSheetProps {
  visible: boolean;
  onClose: () => void;
  onSave: (input: {
    amount: number;
    merchant: string;
    note?: string;
  }) => Promise<void>;
}

const QUICK_AMOUNTS = [15000, 25000, 50000, 100000];

export function ManualSpendSheet({
  visible,
  onClose,
  onSave,
}: ManualSpendSheetProps) {
  const [amountText, setAmountText] = useState("");
  const [merchant, setMerchant] = useState("");
  const [note, setNote] = useState("");
  const [saving, setSaving] = useState(false);

  if (!visible) return null;

  const amountValue = Number.parseInt(amountText.replace(/\D/g, ""), 10) || 0;

  const handleSave = async () => {
    if (amountValue <= 0 || saving) return;
    setSaving(true);
    try {
      await onSave({
        amount: amountValue,
        merchant: merchant.trim() || "Pengeluaran Tunai",
        note: note.trim() || undefined,
      });
      await Haptics.notificationAsync(
        Haptics.NotificationFeedbackType.Success
      ).catch(() => {});
      setAmountText("");
      setMerchant("");
      setNote("");
      onClose();
    } finally {
      setSaving(false);
    }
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
            padding(24, 4, 24, 28),
          ]}
        >
          <Row
            modifiers={[fillMaxWidth()]}
            horizontalArrangement="spaceBetween"
            verticalAlignment="center"
          >
            <Text
              color={UANGMU_COLORS.ink}
              style={{ typography: "titleLarge", fontWeight: "700" }}
            >
              Catat Pengeluaran Manual
            </Text>
            <TextButton onClick={onClose}>
              <Text color={UANGMU_COLORS.inkMuted}>Tutup</Text>
            </TextButton>
          </Row>

          <Spacer modifiers={[height(12)]} />

          <Text
            color={UANGMU_COLORS.inkMuted}
            style={{ typography: "labelMedium", fontWeight: "600" }}
          >
            Nominal (Rp)
          </Text>
          <Spacer modifiers={[height(4)]} />
          <RNHostView matchContents={{ vertical: true }}>
            <View style={styles.amountBox}>
              <TextInput
                value={
                  amountValue > 0 ? amountValue.toLocaleString("id-ID") : ""
                }
                onChangeText={(t) => setAmountText(t.replace(/\D/g, ""))}
                keyboardType="number-pad"
                placeholder="Rp 0"
                placeholderTextColor={UANGMU_COLORS.inkSubtle}
                style={styles.amountInput}
                autoFocus
              />
            </View>
          </RNHostView>

          <Spacer modifiers={[height(12)]} />

          <FlowRow horizontalArrangement={{ spacedBy: 8 }}>
            {QUICK_AMOUNTS.map((val) => (
              <AssistChip
                key={val}
                onClick={() => setAmountText(String(amountValue + val))}
              >
                <AssistChip.Label>
                  <Text color={UANGMU_COLORS.ink}>
                    +{formatIdr(val, { compact: true })}
                  </Text>
                </AssistChip.Label>
              </AssistChip>
            ))}
          </FlowRow>

          <Spacer modifiers={[height(16)]} />

          <Text
            color={UANGMU_COLORS.inkMuted}
            style={{ typography: "labelMedium", fontWeight: "600" }}
          >
            Merchant / Keterangan
          </Text>
          <Spacer modifiers={[height(6)]} />
          <RNHostView matchContents={{ vertical: true }}>
            <TextInput
              value={merchant}
              onChangeText={setMerchant}
              placeholder="mis. Warteg, Parkir, Kopi"
              placeholderTextColor={UANGMU_COLORS.inkSubtle}
              style={styles.input}
            />
          </RNHostView>

          <Spacer modifiers={[height(12)]} />

          <Text
            color={UANGMU_COLORS.inkMuted}
            style={{ typography: "labelMedium", fontWeight: "600" }}
          >
            Catatan (opsional)
          </Text>
          <Spacer modifiers={[height(6)]} />
          <RNHostView matchContents={{ vertical: true }}>
            <TextInput
              value={note}
              onChangeText={setNote}
              placeholder="Catatan singkat"
              placeholderTextColor={UANGMU_COLORS.inkSubtle}
              style={styles.input}
            />
          </RNHostView>

          <Spacer modifiers={[height(20)]} />

          <Button
            enabled={amountValue > 0 && !saving}
            onClick={() => void handleSave()}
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
              {saving
                ? "Menyimpan..."
                : `Catat ${amountValue > 0 ? formatIdr(amountValue) : ""}`}
            </Text>
          </Button>
        </Column>
      </ModalBottomSheet>
    </M3Host>
  );
}

const styles = StyleSheet.create({
  amountBox: {
    borderBottomWidth: 2,
    borderBottomColor: UANGMU_COLORS.ink,
    paddingVertical: 6,
  },
  amountInput: {
    fontSize: 32,
    fontWeight: "700",
    color: UANGMU_COLORS.ink,
    padding: 0,
  },
  input: {
    borderWidth: 1,
    borderColor: UANGMU_COLORS.border,
    borderRadius: 12,
    paddingHorizontal: 14,
    paddingVertical: 12,
    fontSize: 15,
    color: UANGMU_COLORS.ink,
    backgroundColor: UANGMU_COLORS.background,
  },
});
