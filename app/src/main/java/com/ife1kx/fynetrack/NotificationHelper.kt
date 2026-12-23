package com.ife1kx.fynetrack

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

object FyneNotifications {
    const val CHANNEL_ID = "fynetrack_payments"
    private const val PREFS = "FyneTrack.notifications"

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Напоминания о расходах", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Напоминания о предстоящих платежах FyneTrack"
            }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    fun refresh(context: Context, expenses: List<Expense>, settings: AppSettings) {
        createChannel(context)
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val oldIds = prefs.getStringSet("scheduled", emptySet()).orEmpty().toSet()
        oldIds.forEach { id ->
            val pi = pendingIntent(context, id.toIntOrNull() ?: id.hashCode(), null, null)
            alarm.cancel(pi)
        }
        val ids = mutableSetOf<String>()
        val permissionGranted = Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (settings.notificationsEnabled && permissionGranted) {
            val today = LocalDate.now()
            expenses
                .filter { it.nextPaymentDate != null && settings.notificationPriority.includes(it.importance) }
                .sortedBy { it.nextPaymentDate }
                .take(60)
                .forEach { expense ->
                val paymentDate = expense.nextPaymentDate ?: return@forEach
                if (!settings.notificationPriority.includes(expense.importance)) return@forEach
                val remindDate = paymentDate.minusDays(settings.notificationDays.toLong())
                if (remindDate.isBefore(today)) return@forEach
                val requestCode = (expense.id.hashCode() * 31 + settings.notificationDays).let { if (it == Int.MIN_VALUE) 1 else kotlin.math.abs(it) }
                val triggerAt = LocalDateTime.of(remindDate, LocalTime.of(9, 0)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                if (triggerAt <= System.currentTimeMillis()) return@forEach
                val pi = pendingIntent(context, requestCode, expense.title, paymentDate.toString(), expense.amountCents, settings.currency, settings.notificationDays)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
                else alarm.set(AlarmManager.RTC_WAKEUP, triggerAt, pi)
                ids += requestCode.toString()
            }
        }
        prefs.edit().putStringSet("scheduled", ids).apply()
    }

    private fun pendingIntent(context: Context, code: Int, title: String?, date: String?, amountCents: Long? = null, currency: String? = null, days: Int? = null): PendingIntent {
        val i = Intent(context, PaymentAlarmReceiver::class.java).apply {
            if (title != null) putExtra("title", title)
            if (date != null) putExtra("date", date)
            if (amountCents != null) putExtra("amountCents", amountCents)
            if (currency != null) putExtra("currency", currency)
            if (days != null) putExtra("days", days)
        }
        return PendingIntent.getBroadcast(context, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}

class PaymentAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        FyneNotifications.createChannel(context)
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            DeveloperConsole.record("WARN", "Notifications", "Notification skipped because permission is not granted")
            return
        }
        val title = intent.getStringExtra("title") ?: "Платёж FyneTrack"
        val date = runCatching { LocalDate.parse(intent.getStringExtra("date")) }.getOrNull()
        val days = intent.getIntExtra("days", 3)
        val amount = MoneyFormatter.format(intent.getLongExtra("amountCents", 0L), intent.getStringExtra("currency") ?: "RUB")
        val body = if (date != null) "Через $days дн. оплата «$title» — $amount." else "Приближается дата платежа"
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, FyneNotifications.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_fyne)
            .setContentTitle("Скоро списание")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        val id = (title + (date?.toString() ?: "")).hashCode()
        runCatching { context.getSystemService(NotificationManager::class.java).notify(id, notification) }
            .onFailure { DeveloperConsole.record("ERROR", "Notifications", "Notification delivery failed (${it::class.java.simpleName})") }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            val store = FyneStore(context)
            FyneNotifications.refresh(context, store.expenses, store.settings)
        }
    }
}
