package com.example.dompetku

import android.content.Context
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore

class TransactionRepository(context: Context) {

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
        val tx = transaction.copy(username = username)
        prefManager.addTransaction(tx)

        userTransactionsRef()
            ?.document(tx.id)
            ?.set(tx)
            ?.addOnSuccessListener {
                Log.d("Firebase", "Transaksi ${tx.id} berhasil disimpan ke Firestore")
            }
            ?.addOnFailureListener { e ->
                Log.e("Firebase", "Gagal simpan transaksi ke Firestore: ${e.message}")
            }
    }

    fun updateTransaction(transaction: Transaction) {
        val username = prefManager.getLoggedInUsername()
        val tx = transaction.copy(username = username)
        prefManager.updateTransaction(tx)

        userTransactionsRef()
            ?.document(tx.id)
            ?.set(tx)
            ?.addOnSuccessListener {
                Log.d("Firebase", "Transaksi ${tx.id} berhasil diperbarui di Firestore")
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

    fun syncFromFirestore(
        forceServer: Boolean = false,
        onComplete: ((success: Boolean, count: Int, errorMessage: String?) -> Unit)? = null
    ) {
        val ref = userTransactionsRef()
        if (ref == null) {
            onComplete?.invoke(false, 0, "User belum login")
            return
        }

        val source = if (forceServer) Source.SERVER else Source.DEFAULT
        ref.get(source)
            .addOnSuccessListener { snapshot ->
                val syncedList = extractTransactions(snapshot)
                prefManager.saveTransactions(syncedList)
                Log.d("Firebase", "Sinkronisasi transaksi berhasil (${syncedList.size} data)")
                onComplete?.invoke(true, syncedList.size, null)
            }
            .addOnFailureListener { e ->
                Log.e("Firebase", "Gagal sinkronisasi transaksi: ${e.message}")
                onComplete?.invoke(false, 0, e.message)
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

            val syncedList = extractTransactions(snapshot)
            prefManager.saveTransactions(syncedList)
            Log.d("Firebase", "Realtime sync update: ${syncedList.size} transaksi")
        }
    }

    private fun extractTransactions(snapshot: QuerySnapshot): ArrayList<Transaction> {
        val list = ArrayList<Transaction>()
        for (doc in snapshot.documents) {
            val tx = doc.toObject(Transaction::class.java)
            if (tx != null) {
                list.add(if (tx.id.isEmpty()) tx.copy(id = doc.id) else tx)
            }
        }
        return list
    }

    fun stopRealtimeSync() {
        snapshotListener?.remove()
        snapshotListener = null
    }
}
