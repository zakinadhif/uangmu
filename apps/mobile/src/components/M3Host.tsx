import React from "react";
import { Host, type HostProps, type MaterialColors } from "@expo/ui/jetpack-compose";

/**
 * Minimal black-on-white Material 3 color overrides matching Uangmu's aesthetic.
 * Bright functional state accents (healthy/smoothing/eatingSavings/payday) are applied
 * explicitly on progress bars, status dots, and callouts.
 */
export const UANGMU_M3_COLOR_OVERRIDES: Partial<MaterialColors> = {
  primary: "#0A0A0AFF",
  onPrimary: "#FFFFFFFF",
  primaryContainer: "#171717FF",
  onPrimaryContainer: "#FFFFFFFF",
  secondary: "#525252FF",
  onSecondary: "#FFFFFFFF",
  secondaryContainer: "#F0F0F0FF",
  onSecondaryContainer: "#0A0A0AFF",
  background: "#FFFFFFFF",
  onBackground: "#0A0A0AFF",
  surface: "#FFFFFFFF",
  onSurface: "#0A0A0AFF",
  surfaceVariant: "#F7F7F7FF",
  onSurfaceVariant: "#525252FF",
  surfaceContainerLowest: "#FFFFFFFF",
  surfaceContainerLow: "#FFFFFFFF",
  surfaceContainer: "#F7F7F7FF",
  surfaceContainerHigh: "#F0F0F0FF",
  surfaceContainerHighest: "#E5E5E5FF",
  outline: "#171717FF",
  outlineVariant: "#E5E5E5FF",
  error: "#FF2D55FF",
  onError: "#FFFFFFFF",
  errorContainer: "#FFEBF0FF",
  onErrorContainer: "#FF2D55FF",
};

export function M3Host({ children, style, ...rest }: HostProps) {
  return (
    <Host
      colorScheme="light"
      colorOverrides={UANGMU_M3_COLOR_OVERRIDES}
      style={style}
      {...rest}
    >
      {children}
    </Host>
  );
}
