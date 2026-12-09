package com.example.dompetku

data class Transaction(
    val id: String = System.currentTimeMillis().toString(),
    val categoryId: String = "",
    val categoryName: String = "",
    val amount: Double = 0.0,
    val description: String = "",
    val date: String = "",
    val type: String = "",
    val username: String = "",
    val synced: Boolean = false
) {
    companion object {
        const val COLLECTION_TRANSACTIONS = "tbTransaksi"
    }
}
