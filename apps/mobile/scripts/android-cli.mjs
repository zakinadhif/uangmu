import { execFileSync, spawn, spawnSync } from "node:child_process";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { createInterface } from "node:readline/promises";
import { fileURLToPath } from "node:url";

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const MOBILE_ROOT = path.resolve(__dirname, "..");
const ANDROID_DIR = path.join(MOBILE_ROOT, "android");
const APP_ID = "app.uangmu.android";
const MAIN_ACTIVITY = `${APP_ID}/.MainActivity`;

function getDeviceRank(serial) {
  if (/^\d{1,3}(?:\.\d{1,3}){3}:\d+$/.test(serial)) return 0;
  if (!serial.includes("_adb-tls-")) return 1;
  return 2;
}

/**
 * Parse `adb devices` stdout into online `device` serials.
 * Prefers `ip:port` TCP serials ahead of mDNS service serials when the same
 * wireless device appears under both entries.
 */
export function parseAdbDevices(output) {
  const seen = new Set();
  const serials = [];
  for (const line of String(output ?? "").split(/\r?\n/)) {
    const trimmed = line.trim();
    if (!trimmed || trimmed.startsWith("List of devices")) continue;
    const match = trimmed.match(/^(\S+)\s+device(?:\s|$)/);
    if (!match) continue;
    const serial = match[1];
    if (!seen.has(serial)) {
      seen.add(serial);
      serials.push(serial);
    }
  }
  return serials.sort((a, b) => getDeviceRank(a) - getDeviceRank(b));
}

function parseMdnsEndpoints(output, serviceType) {
  const escapedType = serviceType.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
  const pattern = new RegExp(`^\\s*\\S+\\s+${escapedType}\\.?\\s+(\\S+:\\d+)`);
  const seen = new Set();
  const endpoints = [];
  for (const line of String(output ?? "").split(/\r?\n/)) {
    const match = line.match(pattern);
    if (!match) continue;
    const endpoint = match[1];
    if (!seen.has(endpoint)) {
      seen.add(endpoint);
      endpoints.push(endpoint);
    }
  }
  return endpoints;
}

/**
 * Parse `adb mdns services` stdout for `_adb-tls-connect._tcp` `ip:port` endpoints.
 */
export function parseMdnsConnectEndpoints(output) {
  return parseMdnsEndpoints(output, "_adb-tls-connect._tcp");
}

/**
 * Parse `adb mdns services` stdout for `_adb-tls-pairing._tcp` `ip:port` endpoints.
 */
export function parseMdnsPairingEndpoints(output) {
  return parseMdnsEndpoints(output, "_adb-tls-pairing._tcp");
}

function extractEndpointHost(endpoint) {
  const value = String(endpoint ?? "").trim();
  const colonIdx = value.lastIndexOf(":");
  if (colonIdx <= 0) return "";
  return value.slice(0, colonIdx);
}

/**
 * Resolve manual connect input (`<port>` or `<ip:port>`) against a paired endpoint's host.
 */
export function resolveConnectTarget(input, pairedEndpoint) {
  const trimmed = String(input ?? "").trim();
  if (!trimmed) return null;
  const pairedHost = extractEndpointHost(pairedEndpoint);
  if (/^\d+$/.test(trimmed) && pairedHost) {
    return `${pairedHost}:${trimmed}`;
  }
  return trimmed;
}

/**
 * Build Gradle task and architecture arguments for debug or release builds.
 */
export function buildGradleArgs({ variant, arm64Only }) {
  const task = variant === "debug" ? "assembleDebug" : "assembleRelease";
  return arm64Only ? [task, "-PreactNativeArchitectures=arm64-v8a"] : [task];
}

/**
 * Return the relative APK output path inside `apps/mobile`.
 */
export function getApkRelativePath(variant) {
  return variant === "debug"
    ? "android/app/build/outputs/apk/debug/app-debug.apk"
    : "android/app/build/outputs/apk/release/app-release.apk";
}

/**
 * Parse `emulator -list-avds` stdout into deduplicated AVD names.
 */
export function parseAvdList(output) {
  const seen = new Set();
  const avds = [];
  for (const line of String(output ?? "").split(/\r?\n/)) {
    const trimmed = line.trim();
    if (!trimmed) continue;
    if (/^(?:INFO|WARNING|ERROR)\s*\|/.test(trimmed)) continue;
    if (!seen.has(trimmed)) {
      seen.add(trimmed);
      avds.push(trimmed);
    }
  }
  return avds;
}

/**
 * Parse CLI arguments for the `emulator` subcommand.
 */
export function parseEmulatorArgs(args) {
  let avdName = null;
  let coldBoot = false;
  let wipeData = false;
  let noWait = false;
  const extraArgs = [];

  for (let i = 0; i < args.length; i++) {
    const arg = args[i];
    if (arg === "--cold") {
      coldBoot = true;
    } else if (arg === "--wipe") {
      wipeData = true;
    } else if (arg === "--no-wait") {
      noWait = true;
    } else if (arg === "--avd") {
      const next = args[i + 1];
      if (!next || next.startsWith("-")) {
        throw new Error("Missing AVD name after --avd.");
      }
      avdName = next;
      i++;
    } else if (arg.startsWith("--avd=")) {
      const val = arg.slice("--avd=".length).trim();
      if (!val) {
        throw new Error("Missing AVD name after --avd=.");
      }
      avdName = val;
    } else if (!arg.startsWith("-") && avdName === null && extraArgs.length === 0) {
      avdName = arg;
    } else {
      extraArgs.push(arg);
    }
  }

  return { avdName, coldBoot, wipeData, noWait, extraArgs };
}

/**
 * Build CLI arguments for the Android SDK `emulator` binary.
 */
export function buildEmulatorArgs(
  avdName,
  { coldBoot = false, wipeData = false, extraArgs = [] } = {}
) {
  const args = ["-avd", avdName];
  if (coldBoot) args.push("-no-snapshot-load");
  if (wipeData) args.push("-wipe-data");
  args.push(...extraArgs);
  return args;
}

/**
 * Parse CLI arguments for the `launch` subcommand.
 */
export function parseLaunchArgs(args) {
  let serial = null;
  let restart = false;
  let reverseMetro = true;

  for (let i = 0; i < args.length; i++) {
    const arg = args[i];
    if (arg === "--restart" || arg === "-r") {
      restart = true;
    } else if (arg === "--no-reverse") {
      reverseMetro = false;
    } else if (arg === "-s" || arg === "--serial") {
      const next = args[i + 1];
      if (!next || next.startsWith("-")) {
        throw new Error(`Missing device serial after ${arg}.`);
      }
      serial = next;
      i++;
    } else if (arg.startsWith("--serial=")) {
      const val = arg.slice("--serial=".length).trim();
      if (!val) {
        throw new Error("Missing device serial after --serial=.");
      }
      serial = val;
    } else if (!arg.startsWith("-") && serial === null) {
      serial = arg;
    } else {
      throw new Error(`Unknown launch flag: ${arg}`);
    }
  }

  return { serial, restart, reverseMetro };
}

/**
 * Build ordered ADB commands to launch the app on a connected device.
 */
export function buildLaunchSteps(
  serial,
  { restart = false, reverseMetro = true } = {}
) {
  const steps = [];
  if (reverseMetro) {
    steps.push(["-s", serial, "reverse", "tcp:8081", "tcp:8081"]);
  }
  if (restart) {
    steps.push(["-s", serial, "shell", "am", "force-stop", APP_ID]);
  }
  steps.push(["-s", serial, "shell", "am", "start", "-n", MAIN_ACTIVITY]);
  return steps;
}

function quoteWinArg(arg) {
  if (arg === "") return '""';
  if (!/[\s"&|<>^()]/.test(arg)) return arg;
  return `"${arg.replace(/"/g, '\\"')}"`;
}

function runCommand(command, args, { cwd = MOBILE_ROOT, inherit = true } = {}) {
  const isWin = process.platform === "win32";
  const result = isWin
    ? spawnSync([command, ...args].map(quoteWinArg).join(" "), {
        cwd,
        stdio: inherit ? "inherit" : "pipe",
        encoding: "utf8",
        shell: true,
      })
    : spawnSync(command, args, {
        cwd,
        stdio: inherit ? "inherit" : "pipe",
        encoding: "utf8",
      });

  if (result.error) {
    throw result.error;
  }
  if (typeof result.status === "number" && result.status !== 0) {
    const err = new Error(
      `Command failed (${result.status}): ${command} ${args.join(" ")}`
    );
    err.exitCode = result.status;
    throw err;
  }
  return result;
}

function resolveAdbBinary() {
  const exeName = process.platform === "win32" ? "adb.exe" : "adb";
  try {
    execFileSync(exeName, ["version"], { stdio: "ignore" });
    return exeName;
  } catch {
    // Check ANDROID_HOME / ANDROID_SDK_ROOT
  }

  for (const envKey of ["ANDROID_HOME", "ANDROID_SDK_ROOT"]) {
    const sdkRoot = process.env[envKey];
    if (!sdkRoot) continue;
    const candidate = path.join(sdkRoot, "platform-tools", exeName);
    if (fs.existsSync(candidate)) {
      return candidate;
    }
  }

  throw new Error(
    "Could not find `adb`. Ensure Android SDK platform-tools is on PATH or ANDROID_HOME is set."
  );
}

function resolveEmulatorBinary() {
  const exeName = process.platform === "win32" ? "emulator.exe" : "emulator";
  const sdkCandidates = [];

  for (const envKey of ["ANDROID_HOME", "ANDROID_SDK_ROOT"]) {
    const sdkRoot = process.env[envKey];
    if (sdkRoot) {
      sdkCandidates.push(path.join(sdkRoot, "emulator", exeName));
    }
  }

  if (process.platform === "win32" && process.env.LOCALAPPDATA) {
    sdkCandidates.push(
      path.join(process.env.LOCALAPPDATA, "Android", "Sdk", "emulator", exeName)
    );
  } else if (process.platform === "darwin") {
    sdkCandidates.push(
      path.join(os.homedir(), "Library", "Android", "sdk", "emulator", exeName)
    );
  } else {
    sdkCandidates.push(
      path.join(os.homedir(), "Android", "Sdk", "emulator", exeName)
    );
  }

  for (const candidate of sdkCandidates) {
    if (fs.existsSync(candidate)) {
      return candidate;
    }
  }

  try {
    execFileSync(exeName, ["-version"], { stdio: "ignore" });
    return exeName;
  } catch {
    // Not on PATH
  }

  throw new Error(
    "Could not find Android `emulator`. Ensure Android SDK Emulator is installed and ANDROID_HOME is set."
  );
}

function runAdb(adbBin, args, { inherit = false } = {}) {
  if (inherit) {
    const res = spawnSync(adbBin, args, { stdio: "inherit" });
    if (res.error) throw res.error;
    if (res.status !== 0) {
      const err = new Error(`adb ${args.join(" ")} exited with ${res.status}`);
      err.exitCode = res.status ?? 1;
      throw err;
    }
    return "";
  }
  return execFileSync(adbBin, args, { encoding: "utf8" });
}

function sleepSync(ms) {
  Atomics.wait(new Int32Array(new SharedArrayBuffer(4)), 0, 0, ms);
}

function resolveOnlineDevice(adbBin, { required, maxAttempts = 5 }) {
  runAdb(adbBin, ["start-server"]);

  for (let attempt = 0; attempt < maxAttempts; attempt++) {
    const devicesOut = runAdb(adbBin, ["devices"]);
    const serials = parseAdbDevices(devicesOut);
    if (serials.length > 0) {
      return serials[0];
    }

    const mdnsOut = runAdb(adbBin, ["mdns", "services"]);
    const endpoints = parseMdnsConnectEndpoints(mdnsOut);
    for (const endpoint of endpoints) {
      try {
        console.log(`Connecting to wireless ADB device at ${endpoint}...`);
        runAdb(adbBin, ["connect", endpoint]);
      } catch {
        // Ignore transient connect failure and retry on next iteration
      }
      const afterConnect = parseAdbDevices(runAdb(adbBin, ["devices"]));
      if (afterConnect.length > 0) {
        return afterConnect[0];
      }
    }

    if (attempt < maxAttempts - 1) {
      sleepSync(1500);
    }
  }

  if (required) {
    console.error(
      [
        "No online Android device found via ADB.",
        "Make sure Wireless debugging is enabled on your phone (same Wi-Fi) or connect via USB.",
        "Tip: Try toggling Wireless debugging off and back on to refresh mDNS, or run: adb connect <ip:port>",
        "If not paired yet, run: pnpm mobile:pair",
      ].join("\n")
    );
    process.exit(1);
  }
  return null;
}

function forwardMetroPort(adbBin, serial) {
  runAdb(adbBin, ["-s", serial, "reverse", "tcp:8081", "tcp:8081"]);
  console.log(`Forwarded tcp:8081 -> tcp:8081 on ${serial}`);
}

function runPrebuild() {
  console.log("Running Expo Android prebuild...");
  runCommand("npx", ["expo", "prebuild", "--platform", "android", "--no-install"]);
}

function runBuild({ variant, arm64Only, forcePrebuild }) {
  if (forcePrebuild || !fs.existsSync(ANDROID_DIR)) {
    runPrebuild();
  }
  const gradlew = process.platform === "win32" ? "gradlew.bat" : "./gradlew";
  const gradleArgs = buildGradleArgs({ variant, arm64Only });
  console.log(`Building Android ${variant} APK (${gradleArgs.join(" ")})...`);
  runCommand(gradlew, gradleArgs, { cwd: ANDROID_DIR });

  const apkRel = getApkRelativePath(variant);
  const apkAbs = path.join(MOBILE_ROOT, apkRel);
  if (!fs.existsSync(apkAbs)) {
    throw new Error(`Expected APK not found at ${apkAbs}`);
  }
  const sizeMb = (fs.statSync(apkAbs).size / (1024 * 1024)).toFixed(1);
  console.log(`APK ready: ${apkAbs} (${sizeMb} MB)`);
  return apkAbs;
}

function runInstall({ variant, arm64Only, forcePrebuild, skipBuild }) {
  const apkAbs = skipBuild
    ? path.join(MOBILE_ROOT, getApkRelativePath(variant))
    : runBuild({ variant, arm64Only, forcePrebuild });

  if (!fs.existsSync(apkAbs)) {
    throw new Error(`APK not found at ${apkAbs}. Re-run without --no-build.`);
  }

  const adbBin = resolveAdbBinary();
  const serial = resolveOnlineDevice(adbBin, { required: true });
  console.log(`Installing APK onto ${serial}...`);
  runAdb(adbBin, ["-s", serial, "install", "-r", apkAbs], { inherit: true });

  if (variant === "debug") {
    forwardMetroPort(adbBin, serial);
  }

  console.log(`Launching ${MAIN_ACTIVITY}...`);
  runAdb(adbBin, ["-s", serial, "shell", "am", "start", "-n", MAIN_ACTIVITY], {
    inherit: true,
  });
}

function runMetro(extraArgs) {
  try {
    const adbBin = resolveAdbBinary();
    const serial = resolveOnlineDevice(adbBin, { required: false });
    if (serial) {
      forwardMetroPort(adbBin, serial);
    } else {
      console.log(
        "No ADB device detected right now; starting Expo Metro without tcp:8081 reverse."
      );
    }
  } catch (err) {
    console.warn(
      `Skipping ADB port reverse (${err instanceof Error ? err.message : String(err)}).`
    );
  }

  console.log("Starting Expo Metro bundler...");
  runCommand("npx", ["expo", "start", ...extraArgs]);
}

function runDevices() {
  const adbBin = resolveAdbBinary();
  runAdb(adbBin, ["start-server"]);
  sleepSync(1500);

  const mdnsOut = runAdb(adbBin, ["mdns", "services"]);
  const endpoints = parseMdnsConnectEndpoints(mdnsOut);
  const existing = parseAdbDevices(runAdb(adbBin, ["devices"]));
  if (existing.length === 0 && endpoints.length > 0) {
    for (const endpoint of endpoints) {
      try {
        console.log(`Auto-connecting ${endpoint}...`);
        runAdb(adbBin, ["connect", endpoint]);
      } catch {
        // Ignore transient connect failure
      }
    }
  }

  console.log("--- ADB Devices ---");
  runAdb(adbBin, ["devices", "-l"], { inherit: true });
  console.log("--- mDNS Services ---");
  process.stdout.write(mdnsOut);
  if (existing.length === 0 && endpoints.length === 0) {
    console.log(
      "Tip: If your paired phone isn't listed, try toggling Wireless debugging off and back on to refresh mDNS, or run: adb connect <ip:port>"
    );
  }
}

async function runPair() {
  const adbBin = resolveAdbBinary();
  runAdb(adbBin, ["start-server"]);

  console.log(
    "On your phone: Settings -> Developer options -> Wireless debugging -> Pair device with pairing code."
  );
  console.log("Waiting for mDNS pairing broadcast (_adb-tls-pairing._tcp)...");

  let pairingEndpoints = [];
  const maxWaitAttempts = 30;
  for (let attempt = 0; attempt < maxWaitAttempts; attempt++) {
    const mdnsOut = runAdb(adbBin, ["mdns", "services"]);
    pairingEndpoints = parseMdnsPairingEndpoints(mdnsOut);
    if (pairingEndpoints.length > 0) {
      break;
    }
    if (attempt < maxWaitAttempts - 1) {
      sleepSync(1000);
    }
  }

  const rl = createInterface({
    input: process.stdin,
    output: process.stdout,
  });

  try {
    let targetEndpoint = pairingEndpoints[0];
    if (pairingEndpoints.length === 1) {
      console.log(`Found pairing endpoint: ${targetEndpoint}`);
    } else if (pairingEndpoints.length > 1) {
      console.log("Multiple pairing endpoints found:");
      pairingEndpoints.forEach((ep, idx) => {
        console.log(`  ${idx + 1}. ${ep}`);
      });
      const choice = (
        await rl.question(`Select endpoint [1-${pairingEndpoints.length}] (default 1): `)
      ).trim();
      const index = choice === "" ? 0 : Number.parseInt(choice, 10) - 1;
      if (!Number.isInteger(index) || index < 0 || index >= pairingEndpoints.length) {
        throw new Error("Invalid endpoint selection.");
      }
      targetEndpoint = pairingEndpoints[index];
    } else {
      console.log("No mDNS pairing broadcast detected within 30s.");
      targetEndpoint = (
        await rl.question("Enter pairing IP:port manually (or leave blank to cancel): ")
      ).trim();
      if (!targetEndpoint) {
        console.log("Pairing cancelled.");
        return;
      }
    }

    const code = (await rl.question("Enter 6-digit pairing code: ")).trim();
    if (!code) {
      throw new Error("Pairing code cannot be empty.");
    }

    console.log(`Pairing with ${targetEndpoint}...`);
    runAdb(adbBin, ["pair", targetEndpoint, code], { inherit: true });

    console.log(
      "Waiting for wireless debugging connect service (_adb-tls-connect._tcp)..."
    );
    const connectedSerial = resolveOnlineDevice(adbBin, {
      required: false,
      maxAttempts: 6,
    });
    if (!connectedSerial) {
      console.log("No _adb-tls-connect._tcp mDNS broadcast detected automatically.");
      console.log(
        'Tip: You can toggle Wireless debugging off and back on on your phone to refresh mDNS, or enter the port shown under "IP address & Port" on the Wireless debugging screen.'
      );
      const pairedHost = extractEndpointHost(targetEndpoint);
      const promptText = pairedHost
        ? `Toggle Wireless debugging off/on and press Enter to retry mDNS, or enter connect port for ${pairedHost} (or full IP:port): `
        : "Toggle Wireless debugging off/on and press Enter to retry mDNS, or enter connect IP:port: ";
      const manualConnectInput = await rl.question(promptText);
      const connectTarget = resolveConnectTarget(manualConnectInput, targetEndpoint);
      if (connectTarget) {
        console.log(`Connecting to ${connectTarget}...`);
        runAdb(adbBin, ["connect", connectTarget], { inherit: true });
      } else {
        resolveOnlineDevice(adbBin, { required: false, maxAttempts: 2 });
      }
    }

    console.log("--- ADB Devices ---");
    runAdb(adbBin, ["devices", "-l"], { inherit: true });
  } finally {
    rl.close();
  }
}

function waitForEmulatorBoot(adbBin, { timeoutMs = 90_000 } = {}) {
  const pollIntervalMs = 1500;
  const maxAttempts = Math.max(1, Math.ceil(timeoutMs / pollIntervalMs));

  for (let attempt = 0; attempt < maxAttempts; attempt++) {
    const serials = parseAdbDevices(runAdb(adbBin, ["devices"])).filter((s) =>
      s.startsWith("emulator-")
    );
    for (const serial of serials) {
      try {
        const bootStatus = runAdb(adbBin, [
          "-s",
          serial,
          "shell",
          "getprop",
          "sys.boot_completed",
        ]).trim();
        if (bootStatus === "1") {
          return serial;
        }
      } catch {
        // Ignore transient adb shell errors while adbd is starting
      }
    }
    if (attempt < maxAttempts - 1) {
      sleepSync(pollIntervalMs);
    }
  }

  return null;
}

async function runEmulator(rawArgs) {
  const { avdName, coldBoot, wipeData, noWait, extraArgs } =
    parseEmulatorArgs(rawArgs);
  const adbBin = resolveAdbBinary();
  runAdb(adbBin, ["start-server"]);

  const runningEmulators = parseAdbDevices(runAdb(adbBin, ["devices"])).filter(
    (s) => s.startsWith("emulator-")
  );
  if (
    runningEmulators.length > 0 &&
    !avdName &&
    !coldBoot &&
    !wipeData &&
    extraArgs.length === 0
  ) {
    console.log(
      `Emulator already running: ${runningEmulators[0]} (pass an AVD name or --cold to launch another instance).`
    );
    runAdb(adbBin, ["devices", "-l"], { inherit: true });
    return;
  }

  const emulatorBin = resolveEmulatorBinary();
  const avdOut = execFileSync(emulatorBin, ["-list-avds"], {
    encoding: "utf8",
  });
  const avds = parseAvdList(avdOut);
  if (avds.length === 0) {
    throw new Error(
      "No Android Virtual Devices (AVDs) found. Create one in Android Studio (Tools -> Device Manager)."
    );
  }

  let targetAvd;
  if (avdName) {
    if (!avds.includes(avdName)) {
      throw new Error(
        `AVD "${avdName}" not found. Available AVDs: ${avds.join(", ")}`
      );
    }
    targetAvd = avdName;
  } else if (avds.length === 1) {
    targetAvd = avds[0];
  } else {
    console.log("Available Android Virtual Devices:");
    avds.forEach((name, idx) => {
      console.log(`  ${idx + 1}. ${name}`);
    });
    const rl = createInterface({
      input: process.stdin,
      output: process.stdout,
    });
    try {
      const choice = (
        await rl.question(`Select AVD [1-${avds.length}] (default 1): `)
      ).trim();
      const index = choice === "" ? 0 : Number.parseInt(choice, 10) - 1;
      if (!Number.isInteger(index) || index < 0 || index >= avds.length) {
        throw new Error("Invalid AVD selection.");
      }
      targetAvd = avds[index];
    } finally {
      rl.close();
    }
  }

  const emuArgs = buildEmulatorArgs(targetAvd, {
    coldBoot,
    wipeData,
    extraArgs,
  });
  console.log(`Launching Android emulator "${targetAvd}"...`);
  const child = spawn(emulatorBin, emuArgs, {
    detached: true,
    stdio: "ignore",
    windowsHide: false,
  });
  child.unref();

  if (noWait) {
    console.log("Emulator launched in background (--no-wait).");
    return;
  }

  console.log("Waiting for emulator to finish booting...");
  const bootedSerial = waitForEmulatorBoot(adbBin);
  if (bootedSerial) {
    console.log(`Emulator ready: ${bootedSerial}`);
    console.log(
      "Tip: If installing a debug build on an x86_64 emulator, pass -- --all-abis (e.g. pnpm mobile:dev -- --all-abis)."
    );
  } else {
    console.log(
      "Emulator is still booting in the background. Run pnpm mobile:devices to check status."
    );
  }

  console.log("--- ADB Devices ---");
  runAdb(adbBin, ["devices", "-l"], { inherit: true });
}

function runLaunch(rawArgs) {
  const { serial, restart, reverseMetro } = parseLaunchArgs(rawArgs);
  const adbBin = resolveAdbBinary();

  let targetSerial;
  if (serial) {
    runAdb(adbBin, ["start-server"]);
    targetSerial = serial;
  } else {
    targetSerial = resolveOnlineDevice(adbBin, { required: true });
  }

  for (const step of buildLaunchSteps(targetSerial, {
    restart,
    reverseMetro,
  })) {
    if (step[2] === "reverse") {
      try {
        runAdb(adbBin, step);
        console.log(`Forwarded tcp:8081 -> tcp:8081 on ${targetSerial}`);
      } catch (err) {
        console.warn(
          `Skipping ADB port reverse (${err instanceof Error ? err.message : String(err)}).`
        );
      }
    } else if (step[4] === "force-stop") {
      console.log(`Stopping ${APP_ID} on ${targetSerial}...`);
      runAdb(adbBin, step);
    } else {
      console.log(`Launching ${MAIN_ACTIVITY} on ${targetSerial}...`);
      runAdb(adbBin, step, { inherit: true });
    }
  }
}

function printHelp() {
  console.log(`Kumpulin Mobile Android & Metro CLI

Usage: node ./scripts/android-cli.mjs <command> [flags]

Commands:
  metro             Forward tcp:8081 if a phone is connected, then start Expo Metro
  dev               Build & push debug APK (arm64-v8a), launch app, and start Metro
  prebuild          Sync native Android project via expo prebuild --no-install
  build:debug       Build debug APK (defaults to arm64-v8a; pass --all-abis for all)
  build:release     Build release APK (pass --arm64 for single-ABI fast build)
  install:debug     Build (unless --no-build), install, reverse tcp:8081, and launch debug app
  install:release   Build (unless --no-build), install, and launch release app
  devices           Start ADB server, auto-connect discovered mDNS devices, and list devices
  pair              Interactively pair a wireless ADB device via mDNS and connect
  emulator          Launch an Android emulator AVD (auto-picks if only one exists) and wait for boot
  launch            Launch the installed app on the connected device or emulator (no rebuild)

Flags:
  --prebuild        Run expo prebuild before Gradle build
  --no-build        Skip Gradle build in install:debug / install:release / dev
  --arm64           Restrict release build to arm64-v8a only
  --all-abis        Build all ABIs for debug instead of arm64-v8a only
  --avd <name>      Target AVD name for emulator (or pass as first positional arg)
  --cold            Cold boot the emulator (-no-snapshot-load)
  --wipe            Wipe emulator user data (-wipe-data)
  --no-wait         Return immediately without waiting for emulator boot
  --restart, -r     Force-stop app before launching (for launch)
  --no-reverse      Skip adb reverse tcp:8081 before launching (for launch)
  --serial, -s <id> Target ADB device serial (for launch)
`);
}

async function main() {
  const rawArgs = process.argv.slice(2).filter((arg) => arg !== "--");
  const command = rawArgs[0];
  const flags = rawArgs.slice(1);

  if (!command || command === "--help" || command === "-h" || command === "help") {
    printHelp();
    return;
  }

  const hasFlag = (name) => flags.includes(name);
  const forcePrebuild = hasFlag("--prebuild");
  const skipBuild = hasFlag("--no-build");
  const arm64Flag = hasFlag("--arm64");
  const allAbisFlag = hasFlag("--all-abis");
  const passThrough = flags.filter(
    (f) => !["--prebuild", "--no-build", "--arm64", "--all-abis"].includes(f)
  );

  switch (command) {
    case "metro":
      runMetro(passThrough);
      break;
    case "prebuild":
      runPrebuild();
      break;
    case "build:debug":
      runBuild({ variant: "debug", arm64Only: !allAbisFlag, forcePrebuild });
      break;
    case "build:release":
      runBuild({ variant: "release", arm64Only: arm64Flag, forcePrebuild });
      break;
    case "install:debug":
      runInstall({
        variant: "debug",
        arm64Only: !allAbisFlag,
        forcePrebuild,
        skipBuild,
      });
      break;
    case "install:release":
      runInstall({
        variant: "release",
        arm64Only: arm64Flag,
        forcePrebuild,
        skipBuild,
      });
      break;
    case "dev":
      runInstall({
        variant: "debug",
        arm64Only: !allAbisFlag,
        forcePrebuild,
        skipBuild,
      });
      runMetro(passThrough);
      break;
    case "devices":
      runDevices();
      break;
    case "pair":
      await runPair();
      break;
    case "emulator":
      await runEmulator(passThrough);
      break;
    case "launch":
      runLaunch(passThrough);
      break;
    default:
      console.error(`Unknown command: ${command}\n`);
      printHelp();
      process.exit(1);
  }
}

if (
  process.argv[1] &&
  path.resolve(process.argv[1]) === path.resolve(__filename)
) {
  main().catch((err) => {
    console.error(err instanceof Error ? err.message : String(err));
    process.exit(typeof err?.exitCode === "number" ? err.exitCode : 1);
  });
}
