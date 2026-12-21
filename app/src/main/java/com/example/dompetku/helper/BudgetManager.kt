package com.example.dompetku.helper

import android.content.Context
import android.util.Log
import com.example.dompetku.SharedPrefManager
import com.example.dompetku.database.Budget
import com.example.dompetku.database.BudgetDAO
import com.example.dompetku.database.DompetKuRoomDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Pusat logika budget:
 *  - pemakaian budget = total pengeluaran kategori pada BULAN BERJALAN (otomatis kembali 0 tiap bulan)
 *  - notifikasi saat naik level (>=80% hampir terlampaui, >=100% terlampaui)
 *
 * Semua operasi diserialkan dengan Mutex supaya dua pemanggilan bersamaan
 * (mis. simpan transaksi + listener realtime Firestore) tidak mengirim notifikasi dobel.
 *
 * Semua fungsi suspend berjalan NonCancellable: begitu dimulai pasti selesai, walaupun
 * Fragment pemanggilnya sudah ditutup (popBackStack) - ini penyebab notifikasi "hilang" sebelumnya.
 */
object BudgetManager {

    private const val TAG = "BudgetManager"
    private const val EPSILON = 0.005

    private val mutex = Mutex()

    // Scope level aplikasi: tidak ikut dibatalkan saat Fragment/Activity ditutup.
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // ---------- Fire-and-forget (aman dipanggil dari Fragment yang segera ditutup) ----------

    fun launchRecalculateForCategory(context: Context, categoryId: String, notifyIfNeeded: Boolean = true) {
        val appContext = context.applicationContext
        appScope.launch {
            try {
                recalculateBudgetForCategory(appContext, categoryId, notifyIfNeeded)
            } catch (e: Exception) {
                Log.e(TAG, "Gagal hitung budget kategori $categoryId", e)
            }
        }
    }

    fun launchRecalculateAll(context: Context, notifyIfNeeded: Boolean = true) {
        val appContext = context.applicationContext
        appScope.launch {
            try {
                recalculateAllBudgetUsage(appContext, notifyIfNeeded)
            } catch (e: Exception) {
                Log.e(TAG, "Gagal hitung ulang semua budget", e)
            }
        }
    }

    // ---------- Suspend API ----------

    /** Reset bulanan: budget yang month_year-nya bukan bulan berjalan di-nol-kan. */
    suspend fun checkAndResetMonthlyBudgets(context: Context): Boolean =
        withContext(Dispatchers.IO + NonCancellable) {
            val appContext = context.applicationContext
            mutex.withLock { resetOutdated(appContext) }
        }

    suspend fun recalculateAllBudgetUsage(
        context: Context,
        notifyIfNeeded: Boolean = false
    ) {
        withContext(Dispatchers.IO + NonCancellable) {
            val appContext = context.applicationContext
            mutex.withLock {
                resetOutdated(appContext)

                val prefManager = SharedPrefManager(appContext)
                val username = prefManager.getLoggedInUsername()
                if (username.isBlank()) return@withLock

                val currentMonth = DateHelper.getCurrentMonthYear()
                val spentByCategory = spentThisMonthByCategory(prefManager, currentMonth)
                val dao = DompetKuRoomDatabase.getDatabase(appContext).budgetDao()

                for (budget in dao.selectAllByUser(username)) {
                    applyUsage(dao, budget, spentByCategory[budget.categoryId] ?: 0.0, currentMonth)
                    evaluateAndNotify(appContext, dao, budget, notifyIfNeeded)
                }
            }
        }
    }

    suspend fun recalculateBudgetForCategory(
        context: Context,
        categoryId: String,
        notifyIfNeeded: Boolean = true
    ) {
        withContext(Dispatchers.IO + NonCancellable) {
            val appContext = context.applicationContext
            mutex.withLock {
                resetOutdated(appContext)

                val prefManager = SharedPrefManager(appContext)
                val username = prefManager.getLoggedInUsername()
                if (username.isBlank()) return@withLock

                val dao = DompetKuRoomDatabase.getDatabase(appContext).budgetDao()
                val budget = dao.getBudgetByCategory(username, categoryId) ?: return@withLock

                val currentMonth = DateHelper.getCurrentMonthYear()
                val spent = spentThisMonthByCategory(prefManager, currentMonth)[categoryId] ?: 0.0

                applyUsage(dao, budget, spent, currentMonth)
                evaluateAndNotify(appContext, dao, budget, notifyIfNeeded)
            }
        }
    }

    // ---------- Internal (dipanggil hanya di dalam mutex) ----------

    private suspend fun resetOutdated(context: Context): Boolean {
        val username = SharedPrefManager(context).getLoggedInUsername()
        if (username.isBlank()) return false
        val dao = DompetKuRoomDatabase.getDatabase(context).budgetDao()
        return dao.resetOutdatedBudgets(
            username,
            DateHelper.getCurrentMonthYear(),
            System.currentTimeMillis()
        ) > 0
    }

    private fun spentThisMonthByCategory(
        prefManager: SharedPrefManager,
        currentMonth: String
    ): Map<String, Double> {
        return prefManager.getTransactionsByType("Pengeluaran")
            .filter { DateHelper.getMonthYearFromDate(it.date) == currentMonth }
            .groupBy { it.categoryId }
            .mapValues { entry -> entry.value.sumOf { it.amount } }
    }

    private suspend fun applyUsage(
        dao: BudgetDAO,
        budget: Budget,
        spent: Double,
        currentMonth: String
    ) {
        if (abs(spent - budget.usedAmount) > EPSILON || budget.monthYear != currentMonth) {
            budget.usedAmount = spent
            budget.monthYear = currentMonth
            budget.updatedAt = System.currentTimeMillis()
            budget.isSynced = false
            dao.update(budget)
        }
    }

    /**
     * - level naik   -> kirim notifikasi (jika diizinkan) lalu simpan level
     * - level turun  -> simpan level baru (supaya bisa memberi notifikasi lagi nanti)
     */
    private suspend fun evaluateAndNotify(
        context: Context,
        dao: BudgetDAO,
        budget: Budget,
        allowNotify: Boolean
    ) {
        val currentLevel = BudgetNotificationHelper.getBudgetLevel(budget)
        when {
            currentLevel > budget.lastNotifiedLevel -> {
                if (allowNotify) {
                    BudgetNotificationHelper.showBudgetAlert(context, budget, currentLevel)
                    dao.updateNotificationLevel(budget.id, currentLevel)
                    budget.lastNotifiedLevel = currentLevel
                }
            }
            currentLevel < budget.lastNotifiedLevel -> {
                dao.updateNotificationLevel(budget.id, currentLevel)
                budget.lastNotifiedLevel = currentLevel
            }
        }
    }
}
