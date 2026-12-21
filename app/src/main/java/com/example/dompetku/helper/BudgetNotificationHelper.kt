package com.example.dompetku.helper

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.navigation.NavDeepLinkBuilder
import com.example.dompetku.MainActivity
import com.example.dompetku.R
import com.example.dompetku.database.Budget
import java.text.NumberFormat
import java.util.Locale

object BudgetNotificationHelper {

    private const val TAG = "BudgetNotification"

    const val CHANNEL_ID = "budget_alert_channel"
    private const val CHANNEL_NAME = "Peringatan Budget"
    private const val CHANNEL_DESC = "Notifikasi saat penggunaan budget hampir terlampaui atau melebihi batas"
    private const val NOTIFICATION_ID_BASE = 1000

    const val WARNING_THRESHOLD_PERCENT = 80
    const val EXCEEDED_THRESHOLD_PERCENT = 100

    fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = CHANNEL_DESC
                enableVibration(true)
            }
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    fun getBudgetLevel(budget: Budget): Int {
        if (budget.monthlyLimit <= 0.0) return 0
        val percent = (budget.usedAmount / budget.monthlyLimit) * 100.0
        return when {
            percent >= EXCEEDED_THRESHOLD_PERCENT -> 2
            percent >= WARNING_THRESHOLD_PERCENT -> 1
            else -> 0
        }
    }

    @SuppressLint("MissingPermission")
    fun showBudgetAlert(context: Context, budget: Budget, level: Int) {
        if (level == 0) return
        val appContext = context.applicationContext

        createNotificationChannel(appContext)

        val percent = if (budget.monthlyLimit > 0) {
            ((budget.usedAmount / budget.monthlyLimit) * 100).toInt()
        } else 0

        val title = if (level == 2) {
            "Budget ${budget.categoryName} Terlampaui!"
        } else {
            "Budget ${budget.categoryName} Hampir Terlampaui!"
        }

        // NumberFormat tidak thread-safe -> dibuat per pemanggilan
        val currencyFormat = NumberFormat.getCurrencyInstance(Locale("id", "ID"))
        val message = "Terpakai ${currencyFormat.format(budget.usedAmount)} " +
                "dari ${currencyFormat.format(budget.monthlyLimit)} ($percent%). Ketuk untuk melihat budget."

        // Kalau izin / channel dimatikan, jangan diam saja: tampilkan Toast sebagai cadangan.
        if (!canPostNotifications(appContext)) {
            Log.w(TAG, "Notifikasi tidak bisa tampil (izin/channel dimatikan). Fallback ke Toast.")
            showFallbackToast(appContext, "$title $message")
            return
        }

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_warning)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setColor(ContextCompat.getColor(appContext, if (level == 2) R.color.red else R.color.orange))
            .setAutoCancel(true)
            .setContentIntent(createContentIntent(appContext, budget.id))
            .build()

        try {
            NotificationManagerCompat.from(appContext).notify(NOTIFICATION_ID_BASE + budget.id, notification)
        } catch (e: SecurityException) {
            Log.e(TAG, "Gagal menampilkan notifikasi", e)
            showFallbackToast(appContext, "$title $message")
        }
    }

    private fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return false

        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = manager.getNotificationChannel(CHANNEL_ID)
            if (channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE) return false
        }
        return true
    }

    /**
     * Ketukan notifikasi membuka layar Budget langsung (back stack: Dashboard -> Budget)
     * lewat NavDeepLinkBuilder, bukan sekadar membuka ulang MainActivity.
     */
    private fun createContentIntent(context: Context, requestCode: Int): PendingIntent {
        return try {
            NavDeepLinkBuilder(context)
                .setGraph(R.navigation.nav_graph)
                .setDestination(R.id.budgetFragment)
                .setComponentName(MainActivity::class.java)
                .createPendingIntent()
        } catch (e: Exception) {
            Log.e(TAG, "Deep link gagal dibuat, pakai intent biasa", e)
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }

    private fun showFallbackToast(context: Context, text: String) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        }
    }
}
