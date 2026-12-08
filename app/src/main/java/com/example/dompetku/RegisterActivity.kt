package com.example.dompetku

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.util.Patterns
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.dompetku.databinding.ActivityRegisterBinding
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore

class RegisterActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRegisterBinding
    private val db = Firebase.firestore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRegisterBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnRegister.setOnClickListener {
            registerUser()
        }

        binding.tvToLogin.setOnClickListener {
            finish()
        }
    }

    private fun registerUser() {
        val nama = binding.etNama.text.toString().trim()
        val username = binding.etUsername.text.toString().trim().lowercase()
        val email = binding.etEmail.text.toString().trim().lowercase()
        val password = binding.etPassword.text.toString()
        val confirmPassword = binding.etConfirmPassword.text.toString()

        binding.tilNama.error = null
        binding.tilUsername.error = null
        binding.tilEmail.error = null
        binding.tilPassword.error = null
        binding.tilConfirmPassword.error = null

        if (nama.isEmpty()) {
            binding.tilNama.error = "Nama lengkap tidak boleh kosong"
            return
        }
        if (username.isEmpty()) {
            binding.tilUsername.error = "Username tidak boleh kosong"
            return
        }
        if (username.contains(" ") || username.contains("/")) {
            binding.tilUsername.error = "Username tidak boleh mengandung spasi atau '/'"
            return
        }
        if (email.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            binding.tilEmail.error = "Format email tidak valid"
            return
        }
        if (password.length < 6) {
            binding.tilPassword.error = "Password minimal 6 karakter"
            return
        }
        if (password != confirmPassword) {
            binding.tilConfirmPassword.error = "Konfirmasi password tidak cocok"
            return
        }

        setLoading(true)

        db.collection(User.COLLECTION_USERS)
            .document(username)
            .get()
            .addOnSuccessListener { doc ->
                if (doc.exists()) {
                    setLoading(false)
                    binding.tilUsername.error = "Username sudah terdaftar"
                    return@addOnSuccessListener
                }

                db.collection(User.COLLECTION_USERS)
                    .whereEqualTo("email", email)
                    .limit(1)
                    .get()
                    .addOnSuccessListener { emailSnapshot ->
                        if (!emailSnapshot.isEmpty) {
                            setLoading(false)
                            binding.tilEmail.error = "Email sudah terdaftar"
                            return@addOnSuccessListener
                        }

                        val userBaru = User(
                            username = username,
                            nama = nama,
                            email = email,
                            password = password
                        )

                        db.collection(User.COLLECTION_USERS)
                            .document(username)
                            .set(userBaru)
                            .addOnSuccessListener {
                                setLoading(false)
                                Log.d("Firebase", "User $username berhasil didaftarkan")
                                Toast.makeText(
                                    this,
                                    "Registrasi berhasil! Silakan login.",
                                    Toast.LENGTH_SHORT
                                ).show()
                                val resultIntent = Intent().apply {
                                    putExtra("registered_username", username)
                                }
                                setResult(RESULT_OK, resultIntent)
                                finish()
                            }
                            .addOnFailureListener { e ->
                                setLoading(false)
                                Log.e("Firebase", "Gagal simpan user: ${e.message}")
                                Toast.makeText(
                                    this,
                                    "Registrasi gagal: ${e.message}",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                    }
                    .addOnFailureListener { e ->
                        setLoading(false)
                        Log.e("Firebase", "Gagal cek email: ${e.message}")
                        Toast.makeText(
                            this,
                            "Terjadi kesalahan: ${e.message}",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
            }
            .addOnFailureListener { e ->
                setLoading(false)
                Log.e("Firebase", "Gagal cek username: ${e.message}")
                Toast.makeText(
                    this,
                    "Terjadi kesalahan: ${e.message}",
                    Toast.LENGTH_SHORT
                ).show()
            }
    }

    private fun setLoading(isLoading: Boolean) {
        binding.btnRegister.isEnabled = !isLoading
        binding.progressBar.visibility = if (isLoading) View.VISIBLE else View.GONE
    }
}
