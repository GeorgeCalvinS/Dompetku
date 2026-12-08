package com.example.dompetku

data class User(
    var username: String = "",
    var nama: String = "",
    var email: String = "",
    var password: String = ""
) {
    companion object {
        const val COLLECTION_USERS = "tbUsers"
    }
}
