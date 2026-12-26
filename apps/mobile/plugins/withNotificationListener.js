const fs = require("node:fs");
const path = require("node:path");
const {
  withAndroidManifest,
  withDangerousMod,
  withMainApplication,
} = require("expo/config-plugins");

const SERVICE_NAME = ".UangmuNotificationListenerService";
const PACKAGE_DIR_PARTS = ["java", "app", "uangmu", "android"];

function ensureNotificationServiceInManifest(androidManifest) {
  const application = androidManifest?.manifest?.application?.[0];
  if (!application) {
    return androidManifest;
  }

  if (!Array.isArray(application.service)) {
    application.service = [];
  }

  const alreadyExists = application.service.some(
    (svc) => svc?.$?.["android:name"] === SERVICE_NAME
  );

  if (!alreadyExists) {
    application.service.push({
      $: {
        "android:name": SERVICE_NAME,
        "android:label": "Uangmu",
        "android:permission": "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE",
        "android:exported": "true",
      },
      "intent-filter": [
        {
          action: [
            {
              $: {
                "android:name": "android.service.notification.NotificationListenerService",
              },
            },
          ],
        },
      ],
    });
  }

  return androidManifest;
}

const LISTENER_SERVICE_KT = `package app.uangmu.android

import android.app.Notification
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.modules.core.DeviceEventManagerModule
import org.json.JSONArray
import org.json.JSONObject
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

class UangmuNotificationListenerService : NotificationListenerService() {

  companion object {
    const val PREFS_NAME = "uangmu_notification_listener"
    const val KEY_PENDING = "pending_notifications"
    const val KEY_ALLOWED_PACKAGES = "allowed_packages"
    const val EVENT_NAME = "UangmuNotificationReceived"
    private const val MAX_PENDING = 200

    val DEFAULT_PACKAGES = setOf(
      "com.jago.digitalBanking",
      "com.jago.digitalBanking.syariah"
    )

    @Volatile
    var reactContextRef: WeakReference<ReactApplicationContext>? = null

    fun getAllowedPackages(context: Context): Set<String> {
      val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      val saved = prefs.getStringSet(KEY_ALLOWED_PACKAGES, null)
      return if (saved.isNullOrEmpty()) DEFAULT_PACKAGES else saved
    }

    fun setAllowedPackages(context: Context, packages: Set<String>) {
      val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      prefs.edit().putStringSet(KEY_ALLOWED_PACKAGES, packages).apply()
    }

    fun drainPending(context: Context): String {
      val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      val raw = prefs.getString(KEY_PENDING, "[]") ?: "[]"
      prefs.edit().putString(KEY_PENDING, "[]").apply()
      return raw
    }

    private fun toIsoUtc(millis: Long): String {
      val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
      fmt.timeZone = TimeZone.getTimeZone("UTC")
      return fmt.format(Date(millis))
    }
  }

  override fun onNotificationPosted(sbn: StatusBarNotification?) {
    if (sbn == null) return
    val pkg = sbn.packageName ?: return
    val allowed = getAllowedPackages(applicationContext)
    if (!allowed.contains(pkg)) return

    val extras = sbn.notification?.extras ?: return
    val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: ""
    val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim() ?: ""
    val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim() ?: ""
    val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim() ?: ""

    if (title.isEmpty() && text.isEmpty() && bigText.isEmpty()) return

    val id = "\${sbn.key ?: UUID.randomUUID().toString()}-\${sbn.postTime}"
    val postedAt = toIsoUtc(sbn.postTime)

    val json = JSONObject().apply {
      put("id", id)
      put("packageName", pkg)
      put("title", title)
      put("text", text)
      put("bigText", if (bigText.isNotEmpty()) bigText else JSONObject.NULL)
      put("subText", if (subText.isNotEmpty()) subText else JSONObject.NULL)
      put("postedAt", postedAt)
    }

    val prefs = applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val currentRaw = prefs.getString(KEY_PENDING, "[]") ?: "[]"
    val arr = try { JSONArray(currentRaw) } catch (_: Exception) { JSONArray() }
    arr.put(json)

    val trimmed = JSONArray()
    val startIdx = (arr.length() - MAX_PENDING).coerceAtLeast(0)
    for (i in startIdx until arr.length()) {
      trimmed.put(arr.get(i))
    }
    prefs.edit().putString(KEY_PENDING, trimmed.toString()).apply()

    val ctx = reactContextRef?.get()
    if (ctx != null && ctx.hasActiveReactInstance()) {
      val map = Arguments.createMap().apply {
        putString("id", id)
        putString("packageName", pkg)
        putString("title", title)
        putString("text", text)
        putString("bigText", if (bigText.isNotEmpty()) bigText else null)
        putString("subText", if (subText.isNotEmpty()) subText else null)
        putString("postedAt", postedAt)
      }
      ctx
        .getJSModule(DeviceEventManagerModule.RCTDeviceEventEmitter::class.java)
        .emit(EVENT_NAME, map)
    }
  }
}
`;

const MODULE_KT = `package app.uangmu.android

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import com.facebook.react.bridge.ReactMethod
import com.facebook.react.bridge.ReadableArray
import java.lang.ref.WeakReference

class UangmuNotificationModule(
  private val reactContext: ReactApplicationContext
) : ReactContextBaseJavaModule(reactContext) {

  init {
    UangmuNotificationListenerService.reactContextRef = WeakReference(reactContext)
  }

  override fun getName(): String = "UangmuNotificationListener"

  private fun ensureChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = reactContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      val channelId = "uangmu_reality_check"
      if (manager.getNotificationChannel(channelId) == null) {
        val channel = NotificationChannel(
          channelId,
          "Pengingat Realita Pengeluaran",
          NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
          description = "Notifikasi opsional setelah pengeluaran Bank Jago tercatat."
        }
        manager.createNotificationChannel(channel)
      }
    }
  }

  @ReactMethod
  fun isNotificationAccessEnabled(promise: Promise) {
    try {
      val enabledPackages = NotificationManagerCompat.getEnabledListenerPackages(reactContext)
      promise.resolve(enabledPackages.contains(reactContext.packageName))
    } catch (e: Exception) {
      promise.resolve(false)
    }
  }

  @ReactMethod
  fun openNotificationAccessSettings(promise: Promise) {
    try {
      val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      reactContext.startActivity(intent)
      promise.resolve(true)
    } catch (e: Exception) {
      promise.reject("OPEN_SETTINGS_FAILED", e.message, e)
    }
  }

  @ReactMethod
  fun drainPendingNotifications(promise: Promise) {
    try {
      val json = UangmuNotificationListenerService.drainPending(reactContext)
      promise.resolve(json)
    } catch (e: Exception) {
      promise.reject("DRAIN_FAILED", e.message, e)
    }
  }

  @ReactMethod
  fun setAllowedPackages(packages: ReadableArray, promise: Promise) {
    try {
      val set = mutableSetOf<String>()
      for (i in 0 until packages.size()) {
        val pkg = packages.getString(i)
        if (!pkg.isNullOrBlank()) {
          set.add(pkg.trim())
        }
      }
      UangmuNotificationListenerService.setAllowedPackages(reactContext, set)
      promise.resolve(true)
    } catch (e: Exception) {
      promise.reject("SET_PACKAGES_FAILED", e.message, e)
    }
  }

  @ReactMethod
  fun postRealityCheckNotification(title: String, body: String, promise: Promise) {
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
          ContextCompat.checkSelfPermission(reactContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
      ) {
        promise.resolve(false)
        return
      }
      ensureChannel()
      val builder = NotificationCompat.Builder(reactContext, "uangmu_reality_check")
        .setSmallIcon(android.R.drawable.ic_dialog_info)
        .setContentTitle(title)
        .setContentText(body)
        .setStyle(NotificationCompat.BigTextStyle().bigText(body))
        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        .setAutoCancel(true)

      val notifId = (System.currentTimeMillis() and 0x7FFFFFFF).toInt()
      NotificationManagerCompat.from(reactContext).notify(notifId, builder.build())
      promise.resolve(true)
    } catch (e: Exception) {
      promise.resolve(false)
    }
  }
}
`;

const PACKAGE_KT = `package app.uangmu.android

import com.facebook.react.ReactPackage
import com.facebook.react.bridge.NativeModule
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.uimanager.ViewManager

class UangmuNotificationPackage : ReactPackage {
  override fun createNativeModules(reactContext: ReactApplicationContext): List<NativeModule> =
    listOf(UangmuNotificationModule(reactContext))

  override fun createViewManagers(reactContext: ReactApplicationContext): List<ViewManager<*, *>> =
    emptyList()
}
`;

function ensurePackageInMainApplication(contents) {
  if (contents.includes("UangmuNotificationPackage()")) {
    return contents;
  }
  const kotlinAnchor = "PackageList(this).packages.apply {";
  if (contents.includes(kotlinAnchor)) {
    return contents.replace(
      kotlinAnchor,
      `${kotlinAnchor}\n              add(UangmuNotificationPackage())`
    );
  }
  const javaAnchor = "new PackageList(this).getPackages();";
  if (contents.includes(javaAnchor)) {
    return contents.replace(
      javaAnchor,
      `${javaAnchor}\n      packages.add(new UangmuNotificationPackage());`
    );
  }
  return contents;
}

function withNotificationListener(config) {
  config = withAndroidManifest(config, (modConfig) => {
    modConfig.modResults = ensureNotificationServiceInManifest(
      modConfig.modResults
    );
    return modConfig;
  });

  config = withMainApplication(config, (modConfig) => {
    modConfig.modResults.contents = ensurePackageInMainApplication(
      modConfig.modResults.contents
    );
    return modConfig;
  });

  config = withDangerousMod(config, [
    "android",
    async (modConfig) => {
      const targetDir = path.join(
        modConfig.modRequest.platformProjectRoot,
        "app",
        "src",
        "main",
        ...PACKAGE_DIR_PARTS
      );
      await fs.promises.mkdir(targetDir, { recursive: true });
      await Promise.all([
        fs.promises.writeFile(
          path.join(targetDir, "UangmuNotificationListenerService.kt"),
          LISTENER_SERVICE_KT,
          "utf8"
        ),
        fs.promises.writeFile(
          path.join(targetDir, "UangmuNotificationModule.kt"),
          MODULE_KT,
          "utf8"
        ),
        fs.promises.writeFile(
          path.join(targetDir, "UangmuNotificationPackage.kt"),
          PACKAGE_KT,
          "utf8"
        ),
      ]);
      return modConfig;
    },
  ]);

  return config;
}

withNotificationListener.ensureNotificationServiceInManifest =
  ensureNotificationServiceInManifest;
withNotificationListener.ensurePackageInMainApplication =
  ensurePackageInMainApplication;

module.exports = withNotificationListener;
