import React, { useState } from "react";
import {
  KeyboardAvoidingView,
  Modal,
  Platform,
  Pressable,
  StyleSheet,
  Text,
  TextInput,
  View,
} from "react-native";
import * as Haptics from "expo-haptics";
import { formatIdr } from "@uangmu/shared";
import { UANGMU_COLORS, UANGMU_RADIUS, UANGMU_SPACING } from "../theme/uangmu";

interface ManualSpendSheetProps {
  visible: boolean;
  onClose: () => void;
  onSave: (input: { amount: number; merchant: string; note?: string }) => Promise<void>;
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
      await Haptics.notificationAsync(Haptics.NotificationFeedbackType.Success).catch(() => {});
      setAmountText("");
      setMerchant("");
      setNote("");
      onClose();
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      visible={visible}
      transparent
      animationType="slide"
      onRequestClose={onClose}
    >
      <KeyboardAvoidingView
        behavior={Platform.OS === "ios" ? "padding" : "height"}
        style={styles.backdrop}
      >
        <Pressable style={styles.dismissArea} onPress={onClose} />
        <View style={styles.sheet}>
          <View style={styles.handle} />
          <View style={styles.headerRow}>
            <Text style={styles.title}>Catat Pengeluaran Manual</Text>
            <Pressable onPress={onClose} hitSlop={10}>
              <Text style={styles.closeText}>Tutup</Text>
            </Pressable>
          </View>

          <Text style={styles.label}>Nominal (Rp)</Text>
          <View style={styles.amountBox}>
            <Text style={styles.rpPrefix}>Rp</Text>
            <TextInput
              value={amountValue > 0 ? amountValue.toLocaleString("id-ID") : ""}
              onChangeText={(t) => setAmountText(t.replace(/\D/g, ""))}
              keyboardType="number-pad"
              placeholder="0"
              placeholderTextColor={UANGMU_COLORS.inkSubtle}
              style={styles.amountInput}
              autoFocus
            />
          </View>

          <View style={styles.chipRow}>
            {QUICK_AMOUNTS.map((val) => (
              <Pressable
                key={val}
                style={styles.chip}
                onPress={() => setAmountText(String(amountValue + val))}
              >
                <Text style={styles.chipText}>+{formatIdr(val, { compact: true })}</Text>
              </Pressable>
            ))}
          </View>

          <Text style={styles.label}>Merchant / Keterangan</Text>
          <TextInput
            value={merchant}
            onChangeText={setMerchant}
            placeholder="mis. Warteg, Parkir, Kopi"
            placeholderTextColor={UANGMU_COLORS.inkSubtle}
            style={styles.input}
          />

          <Text style={styles.label}>Catatan (opsional)</Text>
          <TextInput
            value={note}
            onChangeText={setNote}
            placeholder="Catatan singkat"
            placeholderTextColor={UANGMU_COLORS.inkSubtle}
            style={styles.input}
          />

          <Pressable
            onPress={() => void handleSave()}
            disabled={amountValue <= 0 || saving}
            style={[
              styles.saveBtn,
              (amountValue <= 0 || saving) && styles.saveBtnDisabled,
            ]}
          >
            <Text style={styles.saveBtnText}>
              {saving ? "Menyimpan..." : `Catat ${amountValue > 0 ? formatIdr(amountValue) : ""}`}
            </Text>
          </Pressable>
        </View>
      </KeyboardAvoidingView>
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
    marginBottom: UANGMU_SPACING.lg,
  },
  title: {
    fontSize: 18,
    fontWeight: "700",
    color: UANGMU_COLORS.ink,
    letterSpacing: -0.3,
  },
  closeText: {
    fontSize: 14,
    color: UANGMU_COLORS.inkMuted,
  },
  label: {
    fontSize: 12,
    fontWeight: "600",
    color: UANGMU_COLORS.inkMuted,
    marginBottom: 6,
    marginTop: UANGMU_SPACING.md,
  },
  amountBox: {
    flexDirection: "row",
    alignItems: "center",
    borderBottomWidth: 2,
    borderBottomColor: UANGMU_COLORS.ink,
    paddingVertical: 6,
  },
  rpPrefix: {
    fontSize: 22,
    fontWeight: "600",
    color: UANGMU_COLORS.inkMuted,
    marginRight: 8,
  },
  amountInput: {
    flex: 1,
    fontSize: 32,
    fontWeight: "700",
    color: UANGMU_COLORS.ink,
    padding: 0,
  },
  chipRow: {
    flexDirection: "row",
    gap: 8,
    marginTop: UANGMU_SPACING.md,
    flexWrap: "wrap",
  },
  chip: {
    borderWidth: 1,
    borderColor: UANGMU_COLORS.border,
    borderRadius: UANGMU_RADIUS.pill,
    paddingHorizontal: 12,
    paddingVertical: 6,
    backgroundColor: UANGMU_COLORS.surface,
  },
  chipText: {
    fontSize: 12,
    fontWeight: "600",
    color: UANGMU_COLORS.ink,
  },
  input: {
    borderWidth: 1,
    borderColor: UANGMU_COLORS.border,
    borderRadius: UANGMU_RADIUS.md,
    paddingHorizontal: 14,
    paddingVertical: 12,
    fontSize: 15,
    color: UANGMU_COLORS.ink,
    backgroundColor: UANGMU_COLORS.background,
  },
  saveBtn: {
    marginTop: UANGMU_SPACING.xl,
    backgroundColor: UANGMU_COLORS.ink,
    borderRadius: UANGMU_RADIUS.md,
    paddingVertical: 15,
    alignItems: "center",
  },
  saveBtnDisabled: {
    opacity: 0.35,
  },
  saveBtnText: {
    color: "#FFFFFF",
    fontSize: 15,
    fontWeight: "700",
  },
});
