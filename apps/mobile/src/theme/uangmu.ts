/**
 * Black-on-white minimal palette with bright colors reserved strictly
 * for functional runway / behavioral states.
 */
export const UANGMU_COLORS = {
  background: "#FFFFFF",
  surface: "#F7F7F7",
  surfaceElevated: "#FFFFFF",
  ink: "#0A0A0A",
  inkMuted: "#525252",
  inkSubtle: "#737373",
  border: "#E5E5E5",
  borderStrong: "#171717",

  // Bright functional state accents
  healthy: "#00B86B",
  healthyBg: "#E8F9F0",
  smoothing: "#FF7A00",
  smoothingBg: "#FFF3E8",
  eatingSavings: "#FF2D55",
  eatingSavingsBg: "#FFEBF0",
  payday: "#0066FF",
  paydayBg: "#EBF2FF",
} as const;

export const UANGMU_RADIUS = {
  sm: 8,
  md: 12,
  lg: 16,
  xl: 20,
  pill: 999,
} as const;

export const UANGMU_SPACING = {
  xs: 4,
  sm: 8,
  md: 12,
  lg: 16,
  xl: 24,
  xxl: 32,
} as const;

export function getHealthAccent(
  health: "healthy" | "smoothing" | "eating_savings" | "payday"
): { color: string; bg: string; label: string } {
  switch (health) {
    case "healthy":
      return {
        color: UANGMU_COLORS.healthy,
        bg: UANGMU_COLORS.healthyBg,
        label: "Sesuai ritme",
      };
    case "smoothing":
      return {
        color: UANGMU_COLORS.smoothing,
        bg: UANGMU_COLORS.smoothingBg,
        label: "Menyesuaikan ritme",
      };
    case "eating_savings":
      return {
        color: UANGMU_COLORS.eatingSavings,
        bg: UANGMU_COLORS.eatingSavingsBg,
        label: "Memakan tabungan",
      };
    case "payday":
      return {
        color: UANGMU_COLORS.payday,
        bg: UANGMU_COLORS.paydayBg,
        label: "Siklus baru dimulai",
      };
  }
}
