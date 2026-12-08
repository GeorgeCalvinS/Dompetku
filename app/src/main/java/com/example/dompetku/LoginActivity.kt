package com.example.dompetku

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.example.dompetku.databinding.ActivityLoginBinding
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore

class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding
    private lateinit var prefManager: SharedPrefManager
    private val db = Firebase.firestore

    private val registerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val username = result.data?.getStringExtra("registered_username").orEmpty()
            if (username.isNotEmpty()) {
                binding.etIdentifier.setText(username)
                binding.etPassword.setText("")
                binding.etPassword.requestFocus()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefManager = SharedPrefManager(this)

        if (prefManager.isLoggedIn()) {
            navigateToMain()
            return
        }

        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnLogin.setOnClickListener {
            loginUser()
        }

        binding.tvToRegister.setOnClickListener {
            registerLauncher.launch(Intent(this, RegisterActivity::class.java))
        }
    }

    private fun loginUser() {
        val identifier = binding.etIdentifier.text.toString().trim().lowercase()
        val password = binding.etPassword.text.toString()

        binding.tilIdentifier.error = null
        binding.tilPassword.error = null

        if (identifier.isEmpty()) {
            binding.tilIdentifier.error = "Username atau email tidak boleh kosong"
            return
        }
        if (password.isEmpty()) {
            binding.tilPassword.error = "Password tidak boleh kosong"
            return
        }

        setLoading(true)

        if (!identifier.contains("/")) {
            db.collection(User.COLLECTION_USERS)
                .document(identifier)
                .get()
                .addOnSuccessListener { doc ->
                    if (doc.exists()) {
                        handleUserMatch(doc.toObject(User::class.java), password)
                    } else {
                        findUserByEmail(identifier, password)
                    }
                }
                .addOnFailureListener { e ->
                    setLoading(false)
                    Log.e("Firebase", "Gagal login: ${e.message}")
                    Toast.makeText(
                        this,
                        "Gagal menghubungi server: ${e.message}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
        } else {
            findUserByEmail(identifier, password)
        }
    }

    private fun findUserByEmail(email: String, password: String) {
        db.collection(User.COLLECTION_USERS)
            .whereEqualTo("email", email)
            .limit(1)
            .get()
            .addOnSuccessListener { snapshot ->
                val user = if (!snapshot.isEmpty) {
                    snapshot.documents[0].toObject(User::class.java)
                } else {
                    null
                }
                handleUserMatch(user, password)
            }
            .addOnFailureListener { e ->
                setLoading(false)
                Log.e("Firebase", "Gagal cari email: ${e.message}")
                Toast.makeText(
                    this,
                    "Gagal menghubungi server: ${e.message}",
                    Toast.LENGTH_SHORT
                ).show()
            }
    }

    private fun handleUserMatch(user: User?, inputPassword: String) {
        setLoading(false)
        if (user == null) {
            binding.tilIdentifier.error = "Akun tidak ditemukan"
            Toast.makeText(
                this,
                "Akun belum terdaftar. Silakan daftar terlebih dahulu.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        if (user.password != inputPassword) {
            binding.tilPassword.error = "Password salah"
            return
        }

        prefManager.saveUserSession(user.username, user.nama, user.email)
        Log.d("Firebase", "User ${user.username} berhasil login")
        Toast.makeText(this, "Selamat datang, ${user.nama}", Toast.LENGTH_SHORT).show()
        navigateToMain()
    }

    private fun navigateToMain() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        finish()
    }

    private fun setLoading(isLoading: Boolean) {
        binding.btnLogin.isEnabled = !isLoading
        binding.progressBar.visibility = if (isLoading) View.VISIBLE else View.GONE
    }
}
