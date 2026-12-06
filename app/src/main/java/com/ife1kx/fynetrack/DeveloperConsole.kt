package com.ife1kx.fynetrack

import android.app.ActivityManager
import android.content.Context
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object DeveloperConsole {
    private const val PREFS = "FyneTrack"
    private const val LOG_KEY = "FyneTrack.developerConsole.v1"
    private const val MAX_ENTRIES = 500
    private val mainHandler = Handler(Looper.getMainLooper())
    private val entries = mutableStateListOf<String>()
    private var initialized = false
    private var appContext: Context? = null

    fun initialize(context: Context) {
        if (initialized) return
        appContext = context.applicationContext
        val saved = appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.getString(LOG_KEY, null)
        if (!saved.isNullOrBlank()) {
            runCatching {
                org.json.JSONArray(saved).let { array ->
                    for (index in 0 until array.length()) entries.add(array.getString(index))
                }
            }
        }
        initialized = true
        record("INFO", "Lifecycle", "Developer diagnostics initialized")
    }

    fun record(level: String, area: String, message: String) {
        val timestamp = DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(Instant.now().atZone(ZoneId.systemDefault()))
        val line = "$timestamp [$level] [$area] $message"
        mainHandler.post {
            entries.add(line)
            while (entries.size > MAX_ENTRIES) entries.removeAt(0)
            persist()
        }
    }

    fun clear() {
        mainHandler.post {
            entries.clear()
            persist()
        }
    }

    fun exportText(): String = entries.joinToString("\n")

    fun snapshotForUi(): List<String> = entries.toList()

    private fun persist() {
        val context = appContext ?: return
        val array = org.json.JSONArray().apply { entries.forEach(::put) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(LOG_KEY, array.toString()).apply()
    }
}

@Composable
fun DeveloperModeScreen(store: FyneStore, onBack: () -> Unit) {
    val context = LocalContext.current
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val accent = MaterialTheme.colorScheme.primary
    val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val memory = ActivityManager.MemoryInfo().also(manager::getMemoryInfo)
    val processMemory = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
    val stat = StatFs(context.filesDir.absolutePath)
    val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
    val version = packageInfo.versionName ?: "unknown"
    @Suppress("DEPRECATION") val build = if (Build.VERSION.SDK_INT >= 28) packageInfo.longVersionCode else packageInfo.versionCode.toLong()
    val notificationPermission = if (Build.VERSION.SDK_INT < 33) "not required" else {
        if (context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) "granted" else "denied"
    }
    val modelFile = File(context.filesDir, "models/qwen3-0.6b-q8_0.gguf")
    val qwenDevice = runCatching { LocalQwenEngine.isSupportedDevice() }.getOrDefault(false)
    val qwenRuntime = runCatching { LocalQwenEngine.isAvailable() }.getOrDefault(false)
    val totalDisk = stat.totalBytes
    val freeDisk = stat.availableBytes
    val display = context.resources.displayMetrics
    val snapshot = """
FyneTrack diagnostic snapshot
App: $version ($build)
Flavor: ${BuildConfig.FLAVOR}
Package: ${context.packageName}
Device: ${Build.MANUFACTURER} ${Build.MODEL}
Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})
Min SDK: ${context.applicationInfo.minSdkVersion}
Target SDK: ${context.applicationInfo.targetSdkVersion}
Build fingerprint: ${Build.FINGERPRINT}
Display: ${display.widthPixels}x${display.heightPixels} @ ${display.densityDpi} dpi
ABI: ${Build.SUPPORTED_ABIS.joinToString()}
Locale: ${Locale.getDefault().toLanguageTag()}
Timezone: ${ZoneId.systemDefault().id}
App process RAM: ${processMemory.totalPss / 1024} MB PSS
System RAM: ${memory.availMem / 1024 / 1024} MB free / ${memory.totalMem / 1024 / 1024} MB total
App data storage: ${(totalDisk - freeDisk) / 1024 / 1024} MB used / ${totalDisk / 1024 / 1024} MB total
Expected expenses: ${store.expenses.size}
Actual expenses: ${store.actualExpenses.size}
Categories: ${store.settings.categories.size}
Currency: ${store.settings.currency}
Theme: ${store.settings.theme}
Palette: ${store.settings.gradientPreset}
Notifications setting: ${store.settings.notificationsEnabled}
Notification permission: $notificationPermission
Swipes enabled: ${store.settings.swipesEnabled}
Developer mode: ${store.settings.developerModeEnabled}
Qwen device supported: $qwenDevice
Qwen native runtime available: $qwenRuntime
Qwen model file: ${if (modelFile.exists()) "present (${modelFile.length()} bytes)" else "not downloaded"}
Internet permission: ${if (context.packageManager.checkPermission(android.Manifest.permission.INTERNET, context.packageName) == PackageManager.PERMISSION_GRANTED) "declared" else "missing"}
""".trimIndent()
    val logs = DeveloperConsole.snapshotForUi()

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            androidx.compose.material3.TextButton(onClick = onBack) { Text("Назад") }
            Text("Режим разработчика", style = MaterialTheme.typography.titleMedium)
            Text(" ")
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Техническая информация", style = MaterialTheme.typography.titleMedium)
            Text(snapshot, fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.fillMaxWidth().padding(10.dp))
            Text("Консоль · ${logs.size} записей", style = MaterialTheme.typography.titleMedium)
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                items(logs) { line -> Text(line, fontSize = 10.sp, fontFamily = FontFamily.Monospace) }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val text = snapshot + "\n\nConsole:\n" + DeveloperConsole.exportText()
                clipboard.setPrimaryClip(ClipData.newPlainText("FyneTrack diagnostics", text))
            }, modifier = Modifier.weight(1f)) { Text("Скопировать консоль") }
            OutlinedButton(onClick = { DeveloperConsole.clear() }, shape = RoundedCornerShape(14.dp)) { Text("Очистить") }
        }
    }
}
