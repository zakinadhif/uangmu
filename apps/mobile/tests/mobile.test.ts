import assert from "node:assert/strict";
import { createRequire } from "node:module";
import { describe, it } from "node:test";
import { getHealthAccent, UANGMU_COLORS } from "../src/theme/uangmu";

const require = createRequire(import.meta.url);
const withNotificationListener = require("../plugins/withNotificationListener.js");
const { parseAdbDevices, getApkRelativePath } = await import(
  "../scripts/android-cli.mjs"
);

describe("Uangmu mobile theme & functional accents", () => {
  it("uses black-on-white minimal palette with bright functional state accents", () => {
    assert.equal(UANGMU_COLORS.background, "#FFFFFF");
    assert.equal(UANGMU_COLORS.ink, "#0A0A0A");
    assert.equal(getHealthAccent("healthy").color, UANGMU_COLORS.healthy);
    assert.equal(getHealthAccent("smoothing").color, UANGMU_COLORS.smoothing);
    assert.equal(
      getHealthAccent("eating_savings").color,
      UANGMU_COLORS.eatingSavings
    );
    assert.equal(getHealthAccent("payday").color, UANGMU_COLORS.payday);
  });
});

describe("withNotificationListener config plugin helpers", () => {
  it("injects NotificationListenerService into AndroidManifest idempotently", () => {
    const manifest = { manifest: { application: [{}] } };
    withNotificationListener.ensureNotificationServiceInManifest(manifest);
    withNotificationListener.ensureNotificationServiceInManifest(manifest);

    const services = manifest.manifest.application[0].service as Array<{
      $: Record<string, string>;
    }>;
    assert.equal(services.length, 1);
    assert.equal(
      services[0].$["android:name"],
      ".UangmuNotificationListenerService"
    );
    assert.equal(
      services[0].$["android:permission"],
      "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE"
    );
  });

  it("registers UangmuNotificationPackage in MainApplication.kt idempotently", () => {
    const sample = `
      class MainApplication : Application(), ReactApplication {
        override val reactNativeHost = object : DefaultReactNativeHost(this) {
          override fun getPackages(): List<ReactPackage> =
            PackageList(this).packages.apply {
            }
        }
      }
    `;
    const once =
      withNotificationListener.ensurePackageInMainApplication(sample);
    const twice =
      withNotificationListener.ensurePackageInMainApplication(once);
    assert.ok(once.includes("add(UangmuNotificationPackage())"));
    assert.equal(once, twice);
  });
});

describe("android-cli.mjs helpers", () => {
  it("parses online adb devices and APK paths", () => {
    const serials = parseAdbDevices(
      "List of devices attached\n192.168.1.10:5555\tdevice\nemulator-5554\tdevice\n"
    );
    assert.deepEqual(serials, ["192.168.1.10:5555", "emulator-5554"]);
    assert.equal(
      getApkRelativePath("debug"),
      "android/app/build/outputs/apk/debug/app-debug.apk"
    );
  });
});
