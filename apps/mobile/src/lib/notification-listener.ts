import {
  DeviceEventEmitter,
  NativeModules,
  Platform,
  type EmitterSubscription,
} from "react-native";
import type { RawNotificationInput } from "@uangmu/shared";

const EVENT_NAME = "UangmuNotificationReceived";

interface NativeNotificationListenerModule {
  isNotificationAccessEnabled(): Promise<boolean>;
  openNotificationAccessSettings(): Promise<boolean>;
  drainPendingNotifications(): Promise<string>;
  setAllowedPackages(packages: string[]): Promise<boolean>;
  postRealityCheckNotification(title: string, body: string): Promise<boolean>;
}

function getNativeModule(): NativeNotificationListenerModule | null {
  if (Platform.OS !== "android") return null;
  return (
    (NativeModules.UangmuNotificationListener as
      | NativeNotificationListenerModule
      | undefined) ?? null
  );
}

export function isNativeNotificationModuleAvailable(): boolean {
  return getNativeModule() !== null;
}

export async function isNotificationAccessEnabled(): Promise<boolean> {
  const mod = getNativeModule();
  if (!mod) return false;
  try {
    return await mod.isNotificationAccessEnabled();
  } catch {
    return false;
  }
}

export async function openNotificationAccessSettings(): Promise<boolean> {
  const mod = getNativeModule();
  if (!mod) return false;
  try {
    return await mod.openNotificationAccessSettings();
  } catch {
    return false;
  }
}

export async function drainPendingNotifications(): Promise<
  RawNotificationInput[]
> {
  const mod = getNativeModule();
  if (!mod) return [];
  try {
    const rawJson = await mod.drainPendingNotifications();
    const parsed = JSON.parse(rawJson);
    return Array.isArray(parsed) ? (parsed as RawNotificationInput[]) : [];
  } catch {
    return [];
  }
}

export async function setAllowedNotificationPackages(
  packages: string[]
): Promise<void> {
  const mod = getNativeModule();
  if (!mod) return;
  try {
    await mod.setAllowedPackages(packages);
  } catch {
    // Non-fatal fallback
  }
}

export async function postRealityCheckNotification(
  title: string,
  body: string
): Promise<void> {
  const mod = getNativeModule();
  if (!mod) return;
  try {
    await mod.postRealityCheckNotification(title, body);
  } catch {
    // Non-fatal fallback
  }
}

export function subscribeToNotifications(
  listener: (notif: RawNotificationInput) => void
): EmitterSubscription | null {
  if (!getNativeModule()) return null;
  return DeviceEventEmitter.addListener(EVENT_NAME, (payload) => {
    if (payload && typeof payload === "object") {
      listener(payload as RawNotificationInput);
    }
  });
}
