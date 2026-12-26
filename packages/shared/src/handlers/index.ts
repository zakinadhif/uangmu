import type {
  RawEmailInput,
  RawNotificationInput,
  SpendHandler,
} from "../types";
import { bankJagoHandler } from "./bank-jago";

export { bankJagoHandler } from "./bank-jago";

export const HANDLER_REGISTRY: readonly SpendHandler[] = [bankJagoHandler];

export function getHandlerById(id: string): SpendHandler | null {
  return HANDLER_REGISTRY.find((handler) => handler.id === id) ?? null;
}

export function findHandlerForEmail(email: RawEmailInput): SpendHandler | null {
  for (const handler of HANDLER_REGISTRY) {
    if (handler.matchesEmail(email)) {
      return handler;
    }
  }
  return null;
}

export function findHandlerForNotification(
  notif: RawNotificationInput
): SpendHandler | null {
  for (const handler of HANDLER_REGISTRY) {
    if (handler.matchesNotification(notif)) {
      return handler;
    }
  }
  return null;
}

export function getAllRegisteredEmailSenders(): string[] {
  return Array.from(
    new Set(HANDLER_REGISTRY.flatMap((handler) => handler.emailSenderAddresses))
  );
}

export function getAllRegisteredAndroidPackages(): string[] {
  return Array.from(
    new Set(HANDLER_REGISTRY.flatMap((handler) => handler.androidPackageNames))
  );
}
