package com.example.dompetku

import android.content.Context
import android.util.Log
import com.example.dompetku.helper.BudgetManager
import com.google.firebase.Firebase
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore

class TransactionRepository(context: Context) {

    private val appContext = context.applicationContext
    private val prefManager = SharedPrefManager(context)
    private val db = Firebase.firestore
    private var snapshotListener: ListenerRegistration? = null

    private fun userTransactionsRef(): CollectionReference? {
        val username = prefManager.getLoggedInUsername()
        if (username.isEmpty()) return null
        return db.collection(User.COLLECTION_USERS)
            .document(username)
            .collection(Transaction.COLLECTION_TRANSACTIONS)
    }

    fun addTransaction(transaction: Transaction) {
        val username = prefManager.getLoggedInUsername()
        val localTx = transaction.copy(username = username, synced = false)
        prefManager.addTransaction(localTx)

        val cloudTx = localTx.copy(synced = true)
        userTransactionsRef()
            ?.document(cloudTx.id)
            ?.set(cloudTx)
            ?.addOnSuccessListener {
                prefManager.updateTransaction(cloudTx)
                Log.d("Firebase", "Transaksi ${cloudTx.id} berhasil disimpan ke Firestore")
            }
            ?.addOnFailureListener { e ->
                Log.e("Firebase", "Gagal simpan transaksi ke Firestore: ${e.message}")
            }
    }

    fun updateTransaction(transaction: Transaction) {
        val username = prefManager.getLoggedInUsername()
        val localTx = transaction.copy(username = username, synced = false)
        prefManager.updateTransaction(localTx)

        val cloudTx = localTx.copy(synced = true)
        userTransactionsRef()
            ?.document(cloudTx.id)
            ?.set(cloudTx)
            ?.addOnSuccessListener {
                prefManager.updateTransaction(cloudTx)
                Log.d("Firebase", "Transaksi ${cloudTx.id} berhasil diperbarui di Firestore")
            }
            ?.addOnFailureListener { e ->
                Log.e("Firebase", "Gagal perbarui transaksi di Firestore: ${e.message}")
            }
    }

    fun deleteTransaction(transactionId: String) {
        prefManager.deleteTransaction(transactionId)

        userTransactionsRef()
            ?.document(transactionId)
            ?.delete()
            ?.addOnSuccessListener {
                Log.d("Firebase", "Transaksi $transactionId berhasil dihapus dari Firestore")
            }
            ?.addOnFailureListener { e ->
                Log.e("Firebase", "Gagal hapus transaksi dari Firestore: ${e.message}")
            }
    }

    fun syncSingleTransaction(
        transaction: Transaction,
        onComplete: ((success: Boolean, errorMessage: String?) -> Unit)? = null
    ) {
        val ref = userTransactionsRef()
        if (ref == null) {
            onComplete?.invoke(false, "User belum login")
            return
        }

        val username = prefManager.getLoggedInUsername()
        val cloudTx = transaction.copy(username = username, synced = true)
        ref.document(cloudTx.id)
            .set(cloudTx)
            .addOnSuccessListener {
                prefManager.updateTransaction(cloudTx)
                Log.d("Firebase", "Sync per data ${cloudTx.id} berhasil")
                onComplete?.invoke(true, null)
            }
            .addOnFailureListener { e ->
                Log.e("Firebase", "Gagal sync per data ${cloudTx.id}: ${e.message}")
                onComplete?.invoke(false, e.message)
            }
    }

    fun syncFromFirestore(
        forceServer: Boolean = false,
        onComplete: ((success: Boolean, count: Int, errorMessage: String?) -> Unit)? = null
    ) {
        val ref = userTransactionsRef()
        if (ref == null) {
            onComplete?.invoke(false, 0, "User belum login")
            return
        }

        val username = prefManager.getLoggedInUsername()
        val source = if (forceServer) Source.SERVER else Source.DEFAULT
        val unsyncedList = prefManager.getTransactions().filter { !it.synced }

        fun fetchAllFromFirestore() {
            ref.get(source)
                .addOnSuccessListener { snapshot ->
                    val syncedList = extractTransactions(snapshot)
                    prefManager.saveTransactions(syncedList)
                    // Transaksi dari server berubah -> pemakaian budget harus dihitung ulang
                    BudgetManager.launchRecalculateAll(appContext, notifyIfNeeded = true)
                    Log.d("Firebase", "Sinkronisasi keseluruhan data berhasil (${syncedList.size} data)")
                    onComplete?.invoke(true, syncedList.size, null)
                }
                .addOnFailureListener { e ->
                    Log.e("Firebase", "Gagal sinkronisasi transaksi: ${e.message}")
                    onComplete?.invoke(false, 0, e.message)
                }
        }

        if (unsyncedList.isNotEmpty()) {
            val batch = db.batch()
            for (item in unsyncedList) {
                val cloudTx = item.copy(username = username, synced = true)
                batch.set(ref.document(cloudTx.id), cloudTx)
            }
            batch.commit()
                .addOnSuccessListener {
                    fetchAllFromFirestore()
                }
                .addOnFailureListener { e ->
                    Log.e("Firebase", "Gagal upload transaksi lokal saat sync: ${e.message}")
                    onComplete?.invoke(false, 0, e.message)
                }
        } else {
            fetchAllFromFirestore()
        }
    }

    fun startRealtimeSync() {
        stopRealtimeSync()
        val ref = userTransactionsRef() ?: return

        snapshotListener = ref.addSnapshotListener { snapshot, error ->
            if (error != null) {
                Log.e("Firebase", "Realtime sync error: ${error.message}")
                return@addSnapshotListener
            }
            if (snapshot == null) return@addSnapshotListener

            val cloudList = extractTransactions(snapshot)
            val localUnsynced = prefManager.getTransactions().filter { !it.synced }
            val unsyncedIds = localUnsynced.map { it.id }.toSet()
            val mergedList = ArrayList<Transaction>()
            mergedList.addAll(cloudList.filter { it.id !in unsyncedIds })
            mergedList.addAll(localUnsynced)

            prefManager.saveTransactions(mergedList)
            BudgetManager.launchRecalculateAll(appContext, notifyIfNeeded = true)
            Log.d("Firebase", "Realtime sync update: ${mergedList.size} transaksi")
        }
    }

    private fun extractTransactions(snapshot: QuerySnapshot): ArrayList<Transaction> {
        val list = ArrayList<Transaction>()
        for (doc in snapshot.documents) {
            val tx = doc.toObject(Transaction::class.java)
            if (tx != null) {
                list.add(
                    tx.copy(
                        id = if (tx.id.isEmpty()) doc.id else tx.id,
                        synced = true
                    )
                )
            }
        }
        return list
    }

    fun filterFromFirestore(
        type: String? = null,
        categoryName: String? = null,
        onComplete: (success: Boolean, list: ArrayList<Transaction>, errorMessage: String?) -> Unit
    ) {
        val ref = userTransactionsRef()
        if (ref == null) {
            onComplete(false, ArrayList(), "User belum login")
            return
        }

        var query: Query = ref
        if (!type.isNullOrEmpty() && !type.equals("Semua", ignoreCase = true)) {
            query = query.whereEqualTo("type", type)
        }
        if (!categoryName.isNullOrEmpty() && !categoryName.equals("Semua Kategori", ignoreCase = true)) {
            query = query.whereEqualTo("categoryName", categoryName)
        }

        query.get()
            .addOnSuccessListener { snapshot ->
                val filteredList = extractTransactions(snapshot)
                Log.d("Firebase", "Filter Firestore berhasil (${filteredList.size} data)")
                onComplete(true, filteredList, null)
            }
            .addOnFailureListener { e ->
                Log.e("Firebase", "Gagal filter data Firestore: ${e.message}")
                onComplete(false, ArrayList(), e.message)
            }
    }

    fun stopRealtimeSync() {
        snapshotListener?.remove()
        snapshotListener = null
    }
}
