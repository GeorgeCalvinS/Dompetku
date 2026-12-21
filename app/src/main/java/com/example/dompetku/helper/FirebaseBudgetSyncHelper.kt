package com.example.dompetku.helper

import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.dompetku.User
import com.example.dompetku.database.Budget
import com.example.dompetku.database.BudgetDAO
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Firebase
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Sync budget Room -> Firestore: users/{username}/tbBudget/{categoryId}
 *
 * Perbaikan dibanding versi lama:
 *  - Ada TIMEOUT. Task Firestore.set() baru selesai kalau server membalas, jadi saat offline
 *    versi lama menggantung selamanya (tombol "Menyinkronkan..." tidak pernah kembali).
 *  - Berjalan di scope aplikasi -> tetap selesai walau layar Budget ditutup.
 *  - Status "synced" hanya ditandai jika data tidak berubah selama proses sync.
 *  - Callback selalu dipanggil di main thread.
 */
object FirebaseBudgetSyncHelper {

    private const val TAG = "FirebaseBudgetSync"
    private const val COLLECTION_BUDGETS = "tbBudget"
    private const val TIMEOUT_SECONDS = 15L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    private fun userBudgetsRef(username: String): CollectionReference? {
        if (username.isEmpty()) return null
        return Firebase.firestore
            .collection(User.COLLECTION_USERS)
            .document(username)
            .collection(COLLECTION_BUDGETS)
    }

    private fun docIdFor(budget: Budget): String =
        budget.categoryId.ifEmpty { "budget_${budget.id}" }

    private fun budgetToMap(budget: Budget): HashMap<String, Any> {
        return hashMapOf(
            "id" to budget.id,
            "username" to budget.username,
            "categoryId" to budget.categoryId,
            "categoryName" to budget.categoryName,
            "monthlyLimit" to budget.monthlyLimit,
            "usedAmount" to budget.usedAmount,
            "monthYear" to budget.monthYear,
            "updatedAt" to budget.updatedAt,
            "syncedAt" to DateHelper.getCurrentDate()
        )
    }

    private fun friendlyError(e: Throwable): String = when (e) {
        is TimeoutException -> "waktu habis (cek koneksi internet)"
        is ExecutionException -> e.cause?.message ?: e.message ?: "kesalahan tidak diketahui"
        else -> e.message ?: "kesalahan tidak diketahui"
    }

    // ===================== SYNC SATU BUDGET =====================
    fun syncSingleBudget(
        budget: Budget,
        dao: BudgetDAO,
        onResult: (success: Boolean, message: String) -> Unit
    ) {
        scope.launch {
            val ref = userBudgetsRef(budget.username)
            if (ref == null) {
                mainHandler.post { onResult(false, "User belum login") }
                return@launch
            }

            val docId = docIdFor(budget)
            try {
                Tasks.await(
                    ref.document(docId).set(budgetToMap(budget)),
                    TIMEOUT_SECONDS, TimeUnit.SECONDS
                )
                dao.markAsSynced(budget.id, docId, budget.updatedAt)
                Log.d(TAG, "Sync budget ${budget.categoryName} berhasil")
                mainHandler.post {
                    onResult(true, "Budget \"${budget.categoryName}\" berhasil di-sync ke Firebase")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Gagal sync budget ${budget.categoryName}", e)
                mainHandler.post {
                    onResult(false, "Gagal sync \"${budget.categoryName}\": ${friendlyError(e)}")
                }
            }
        }
    }

    // ===================== SYNC SEMUA BUDGET =====================
    fun syncAllBudgets(
        username: String,
        dao: BudgetDAO,
        onResult: (successCount: Int, failCount: Int, message: String) -> Unit
    ) {
        scope.launch {
            val ref = userBudgetsRef(username)
            if (ref == null) {
                mainHandler.post { onResult(0, 0, "User belum login") }
                return@launch
            }

            val budgets = dao.selectAllByUser(username)
            if (budgets.isEmpty()) {
                mainHandler.post { onResult(0, 0, "Belum ada data budget untuk di-sync") }
                return@launch
            }

            // Kirim semua sekaligus (paralel), lalu tunggu semuanya selesai / timeout.
            val tasks = budgets.map { budget ->
                budget to ref.document(docIdFor(budget)).set(budgetToMap(budget))
            }
            try {
                Tasks.await(
                    Tasks.whenAllComplete(tasks.map { it.second }),
                    TIMEOUT_SECONDS, TimeUnit.SECONDS
                )
            } catch (e: Exception) {
                Log.w(TAG, "Sync semua: ${friendlyError(e)}")
            }

            var successCount = 0
            var failCount = 0
            for ((budget, task) in tasks) {
                if (task.isComplete && task.isSuccessful) {
                    dao.markAsSynced(budget.id, docIdFor(budget), budget.updatedAt)
                    successCount++
                } else {
                    Log.e(TAG, "Gagal sync ${budget.categoryName}: ${task.exception?.message ?: "timeout"}")
                    failCount++
                }
            }

            val message = when {
                failCount == 0 -> "Berhasil sync semua ($successCount) budget ke Firebase"
                successCount == 0 -> "Sync gagal untuk semua budget. Periksa koneksi internet."
                else -> "Sync selesai: $successCount berhasil, $failCount gagal"
            }
            mainHandler.post { onResult(successCount, failCount, message) }
        }
    }

    // ===================== HAPUS DI FIRESTORE =====================
    // Dulu: budget yang dihapus di aplikasi tetap tertinggal di Firestore.
    fun deleteRemoteBudget(budget: Budget) {
        scope.launch {
            val ref = userBudgetsRef(budget.username) ?: return@launch
            try {
                Tasks.await(ref.document(docIdFor(budget)).delete(), TIMEOUT_SECONDS, TimeUnit.SECONDS)
                Log.d(TAG, "Budget ${budget.categoryName} dihapus dari Firestore")
            } catch (e: Exception) {
                // Kalau offline, perintah hapus tetap diantrekan oleh Firestore SDK.
                Log.w(TAG, "Hapus remote budget ${budget.categoryName}: ${friendlyError(e)}")
            }
        }
    }
}
