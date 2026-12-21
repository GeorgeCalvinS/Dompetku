package com.example.dompetku

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.AppBarConfiguration
import androidx.navigation.ui.setupActionBarWithNavController
import androidx.navigation.ui.setupWithNavController
import com.example.dompetku.databinding.ActivityMainBinding
import com.example.dompetku.helper.BudgetManager
import com.example.dompetku.helper.BudgetNotificationHelper

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefManager: SharedPrefManager
    private lateinit var transactionRepo: TransactionRepository

    // Izin notifikasi (Android 13+). Diminta di sini (sekali, saat app dibuka), bukan di dalam
    // BudgetFragment - sebelumnya kalau user tidak pernah membuka layar Budget, izin tidak pernah
    // diminta sehingga notifikasi budget tidak pernah muncul.
    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) {
                Toast.makeText(
                    this,
                    "Izin notifikasi ditolak. Peringatan budget tidak akan muncul di status bar.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefManager = SharedPrefManager(this)
        if (!prefManager.isLoggedIn()) {
            navigateToLogin()
            return
        }
        transactionRepo = TransactionRepository(this)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        val loggedInName = prefManager.getLoggedInName()
        if (loggedInName.isNotEmpty()) {
            binding.toolbar.subtitle = "Halo, $loggedInName"
        }

        val navHostFragment = supportFragmentManager
            .findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        val navController = navHostFragment.navController

        val appBarConfiguration = AppBarConfiguration(
            setOf(
                R.id.dashboardFragment,
                R.id.categoryFragment,
                R.id.transactionFragment,
                R.id.reportFragment,
                R.id.balanceFragment
            )
        )

        setupActionBarWithNavController(navController, appBarConfiguration)
        binding.bottomNavigation.setupWithNavController(navController)
        binding.bottomNavigation.itemIconTintList = null

        // Channel notifikasi + izin + cek reset bulanan.
        // Semua dibungkus try/catch: kegagalan di sini TIDAK boleh membuat layar utama gagal tampil.
        try {
            BudgetNotificationHelper.createNotificationChannel(this)
            BudgetManager.launchRecalculateAll(this, notifyIfNeeded = true)
            // Tunggu frame pertama selesai digambar sebelum memunculkan dialog izin notifikasi
            binding.root.post {
                if (!isFinishing && !isDestroyed) {
                    requestNotificationPermissionIfNeeded()
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onStart() {
        super.onStart()
        if (::transactionRepo.isInitialized && prefManager.isLoggedIn()) {
            transactionRepo.startRealtimeSync()
        }
    }

    override fun onStop() {
        super.onStop()
        if (::transactionRepo.isInitialized) {
            transactionRepo.stopRealtimeSync()
        }
    }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_sync -> {
                transactionRepo.syncFromFirestore(forceServer = true) { success, count, errorMessage ->
                    if (success) {
                        Toast.makeText(
                            this,
                            "Sinkronisasi Firestore berhasil ($count transaksi)",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        Toast.makeText(
                            this,
                            "Gagal sinkronisasi: $errorMessage",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                true
            }
            R.id.action_logout -> {
                AlertDialog.Builder(this)
                    .setTitle("Logout")
                    .setMessage("Apakah Anda yakin ingin keluar dari akun ini?")
                    .setPositiveButton("Ya") { _, _ ->
                        transactionRepo.stopRealtimeSync()
                        NotificationManagerCompat.from(this).cancelAll()
                        prefManager.logout()
                        Toast.makeText(this, "Berhasil logout", Toast.LENGTH_SHORT).show()
                        navigateToLogin()
                    }
                    .setNegativeButton("Batal", null)
                    .show()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun navigateToLogin() {
        val intent = Intent(this, LoginActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        finish()
    }

    override fun onSupportNavigateUp(): Boolean {
        val navHostFragment = supportFragmentManager
            .findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        return navHostFragment.navController.navigateUp() || super.onSupportNavigateUp()
    }
}