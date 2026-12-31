import { execFileSync, spawn, spawnSync } from "node:child_process";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { createInterface } from "node:readline/promises";
import { fileURLToPath } from "node:url";

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const ANDROID_DIR = path.resolve(__dirname, "..");
const APP_ID = "app.uangmu.android";
const MAIN_ACTIVITY = `${APP_ID}/.MainActivity`;

function getDeviceRank(serial) {
  if (/^\d{1,3}(?:\.\d{1,3}){3}:\d+$/.test(serial)) return 0;
  if (!serial.includes("_adb-tls-")) return 1;
  return 2;
}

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

export function getApkRelativePath(variant) {
  return variant === "debug"
    ? "app/build/outputs/apk/debug/app-debug.apk"
    : "app/build/outputs/apk/release/app-release.apk";
}

function quoteWinArg(arg) {
  if (arg === "") return '""';
  if (!/[\s"&|<>^()]/.test(arg)) return arg;
  return `"${arg.replace(/"/g, '\\"')}"`;
}

function runCommand(command, args, { cwd = ANDROID_DIR, inherit = true } = {}) {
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

  if (result.error) throw result.error;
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
    // Check ANDROID_HOME / ANDROID_SDK_ROOT / default Windows path
  }
  const candidates = [];
  for (const envKey of ["ANDROID_HOME", "ANDROID_SDK_ROOT"]) {
    if (process.env[envKey]) {
      candidates.push(path.join(process.env[envKey], "platform-tools", exeName));
    }
  }
  if (process.platform === "win32" && process.env.LOCALAPPDATA) {
    candidates.push(
      path.join(process.env.LOCALAPPDATA, "Android", "Sdk", "platform-tools", exeName)
    );
  }
  for (const candidate of candidates) {
    if (fs.existsSync(candidate)) return candidate;
  }
  throw new Error(
    "Could not find `adb`. Ensure Android SDK platform-tools is on PATH or ANDROID_HOME is set."
  );
}

function resolveEmulatorBinary() {
  const exeName = process.platform === "win32" ? "emulator.exe" : "emulator";
  const candidates = [];
  for (const envKey of ["ANDROID_HOME", "ANDROID_SDK_ROOT"]) {
    if (process.env[envKey]) {
      candidates.push(path.join(process.env[envKey], "emulator", exeName));
    }
  }
  if (process.platform === "win32" && process.env.LOCALAPPDATA) {
    candidates.push(
      path.join(process.env.LOCALAPPDATA, "Android", "Sdk", "emulator", exeName)
    );
  }
  for (const candidate of candidates) {
    if (fs.existsSync(candidate)) return candidate;
  }
  return exeName;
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

function resolveOnlineDevice(adbBin, { required = true, maxAttempts = 5 } = {}) {
  runAdb(adbBin, ["start-server"]);
  for (let attempt = 0; attempt < maxAttempts; attempt++) {
    const serials = parseAdbDevices(runAdb(adbBin, ["devices"]));
    if (serials.length > 0) return serials[0];

    const endpoints = parseMdnsEndpoints(
      runAdb(adbBin, ["mdns", "services"]),
      "_adb-tls-connect._tcp"
    );
    for (const endpoint of endpoints) {
      try {
        console.log(`Connecting to wireless ADB device at ${endpoint}...`);
        runAdb(adbBin, ["connect", endpoint]);
      } catch {
        // Retry next attempt
      }
      const after = parseAdbDevices(runAdb(adbBin, ["devices"]));
      if (after.length > 0) return after[0];
    }
    if (attempt < maxAttempts - 1) sleepSync(1500);
  }
  if (required) {
    console.error("No online Android device found via ADB.");
    process.exit(1);
  }
  return null;
}

function getGradlew() {
  return process.platform === "win32" ? "gradlew.bat" : "./gradlew";
}

function runTest() {
  console.log("Running Android Kotlin JVM unit tests...");
  runCommand(getGradlew(), ["testDebugUnitTest"]);
}

function runBuild(variant) {
  const task = variant === "debug" ? "assembleDebug" : "assembleRelease";
  console.log(`Building native Android ${variant} APK (${task})...`);
  const started = Date.now();
  runCommand(getGradlew(), [task]);
  const apkAbs = path.join(ANDROID_DIR, getApkRelativePath(variant));
  if (!fs.existsSync(apkAbs)) {
    throw new Error(`Expected APK not found at ${apkAbs}`);
  }
  const sizeMb = (fs.statSync(apkAbs).size / (1024 * 1024)).toFixed(2);
  const secs = ((Date.now() - started) / 1000).toFixed(1);
  console.log(`APK ready: ${apkAbs} (${sizeMb} MB, built in ${secs}s)`);
  return apkAbs;
}

function runInstall(variant, { skipBuild = false } = {}) {
  const apkAbs = skipBuild
    ? path.join(ANDROID_DIR, getApkRelativePath(variant))
    : runBuild(variant);
  if (!fs.existsSync(apkAbs)) {
    throw new Error(`APK not found at ${apkAbs}. Re-run without --no-build.`);
  }
  const adbBin = resolveAdbBinary();
  const serial = resolveOnlineDevice(adbBin, { required: true });
  console.log(`Installing APK onto ${serial}...`);
  runAdb(adbBin, ["-s", serial, "install", "-r", apkAbs], { inherit: true });
  console.log(`Launching ${MAIN_ACTIVITY}...`);
  runAdb(adbBin, ["-s", serial, "shell", "am", "start", "-n", MAIN_ACTIVITY], {
    inherit: true,
  });
}

function runDevices() {
  const adbBin = resolveAdbBinary();
  runAdb(adbBin, ["start-server"]);
  sleepSync(1200);
  const mdnsOut = runAdb(adbBin, ["mdns", "services"]);
  const endpoints = parseMdnsEndpoints(mdnsOut, "_adb-tls-connect._tcp");
  const existing = parseAdbDevices(runAdb(adbBin, ["devices"]));
  if (existing.length === 0) {
    for (const endpoint of endpoints) {
      try {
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
}

async function runPair() {
  const adbBin = resolveAdbBinary();
  runAdb(adbBin, ["start-server"]);
  const rl = createInterface({ input: process.stdin, output: process.stdout });
  try {
    console.log("Waiting for _adb-tls-pairing._tcp broadcast...");
    let endpoint = "";
    for (let i = 0; i < 20; i++) {
      const found = parseMdnsEndpoints(
        runAdb(adbBin, ["mdns", "services"]),
        "_adb-tls-pairing._tcp"
      );
      if (found.length > 0) {
        endpoint = found[0];
        break;
      }
      sleepSync(1000);
    }
    if (!endpoint) {
      endpoint = (await rl.question("Enter pairing IP:port: ")).trim();
    } else {
      console.log(`Found pairing endpoint: ${endpoint}`);
    }
    const code = (await rl.question("Enter 6-digit pairing code: ")).trim();
    runAdb(adbBin, ["pair", endpoint, code], { inherit: true });
    resolveOnlineDevice(adbBin, { required: false, maxAttempts: 5 });
    runAdb(adbBin, ["devices", "-l"], { inherit: true });
  } finally {
    rl.close();
  }
}

async function runEmulator(rawArgs) {
  const emulatorBin = resolveEmulatorBinary();
  const avds = execFileSync(emulatorBin, ["-list-avds"], { encoding: "utf8" })
    .split(/\r?\n/)
    .map((l) => l.trim())
    .filter((l) => l && !/^(?:INFO|WARNING|ERROR)\s*\|/.test(l));
  if (avds.length === 0) throw new Error("No AVDs found.");
  const target = rawArgs[0] || avds[0];
  console.log(`Launching Android emulator "${target}"...`);
  const child = spawn(emulatorBin, ["-avd", target], {
    detached: true,
    stdio: "ignore",
  });
  child.unref();
}

function runLaunch() {
  const adbBin = resolveAdbBinary();
  const serial = resolveOnlineDevice(adbBin, { required: true });
  runAdb(adbBin, ["-s", serial, "shell", "am", "start", "-n", MAIN_ACTIVITY], {
    inherit: true,
  });
}

function runLogs(flags) {
  const adbBin = resolveAdbBinary();
  const serial = resolveOnlineDevice(adbBin, { required: true });
  if (flags.includes("--clear")) {
    runAdb(adbBin, ["-s", serial, "logcat", "-c"], { inherit: true });
    console.log(`Cleared logcat buffer on ${serial}.`);
    return;
  }
  if (flags.includes("--live")) {
    runAdb(
      adbBin,
      ["-s", serial, "logcat", "-v", "time", "UangmuListener:I", "AndroidRuntime:E", "System.err:W", "*:S"],
      { inherit: true }
    );
    return;
  }
  console.log("--- Crash Log (logcat -d -b crash) ---");
  runAdb(adbBin, ["-s", serial, "logcat", "-d", "-b", "crash"], { inherit: true });
  console.log("--- Recent AndroidRuntime Errors ---");
  runAdb(adbBin, ["-s", serial, "logcat", "-d", "-t", "50", "-s", "AndroidRuntime:E"], {
    inherit: true,
  });
  console.log("--- Recent UangmuListener Logs ---");
  runAdb(adbBin, ["-s", serial, "logcat", "-d", "-t", "80", "-s", "UangmuListener:I"], {
    inherit: true,
  });
}

async function main() {
  const args = process.argv.slice(2).filter((a) => a !== "--");
  const cmd = args[0];
  const flags = args.slice(1);
  const skipBuild = flags.includes("--no-build");

  switch (cmd) {
    case "test":
      runTest();
      break;
    case "build:debug":
      runBuild("debug");
      break;
    case "build:release":
      runBuild("release");
      break;
    case "install:debug":
      runInstall("debug", { skipBuild });
      break;
    case "install:release":
      runInstall("release", { skipBuild });
      break;
    case "devices":
      runDevices();
      break;
    case "pair":
      await runPair();
      break;
    case "emulator":
      await runEmulator(flags);
      break;
    case "launch":
      runLaunch();
      break;
    case "logs":
      runLogs(flags);
      break;
    default:
      console.log(
        "Usage: node ./scripts/android-cli.mjs <test|build:debug|build:release|install:debug|install:release|devices|pair|emulator|launch|logs> [--no-build|--clear|--live]"
      );
      process.exit(cmd ? 1 : 0);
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
