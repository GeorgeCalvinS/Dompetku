package com.example.dompetku

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.Spinner
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.dompetku.database.Budget
import com.example.dompetku.database.DompetKuRoomDatabase
import com.example.dompetku.databinding.FragmentBudgetBinding
import com.example.dompetku.helper.BudgetManager
import com.example.dompetku.helper.DateHelper
import com.example.dompetku.helper.FirebaseBudgetSyncHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.util.Locale

class BudgetFragment : Fragment() {

    private var _binding: FragmentBudgetBinding? = null
    private val binding get() = _binding!!

    private lateinit var db: DompetKuRoomDatabase
    private lateinit var prefManager: SharedPrefManager
    private lateinit var budgetAdapter: BudgetAdapter
    private val budgetList: MutableList<Budget> = mutableListOf()
    private val currencyFormat = NumberFormat.getCurrencyInstance(Locale("id", "ID"))

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentBudgetBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        db = DompetKuRoomDatabase.getDatabase(requireContext())
        prefManager = SharedPrefManager(requireContext())

        setupRecyclerView()
        setupButtons()
        // Data dimuat di onResume() (selalu dipanggil setelah onViewCreated)
    }

    override fun onResume() {
        super.onResume()
        if (::db.isInitialized) {
            refreshBudgets(notifyAlerts = false)
        }
    }

    private fun setupRecyclerView() {
        budgetAdapter = BudgetAdapter(
            budgetList,
            onSync = { budget -> syncOneBudget(budget) },
            onEdit = { budget -> showBudgetDialog(budget) },
            onDelete = { budget -> confirmDeleteBudget(budget) }
        )
        binding.rvBudgets.layoutManager = LinearLayoutManager(requireContext())
        binding.rvBudgets.adapter = budgetAdapter
    }

    private fun setupButtons() {
        binding.fabAddBudget.setOnClickListener {
            showBudgetDialog(null)
        }

        // ---- Sync SEMUA budget ----
        binding.btnSyncAllBudgets.setOnClickListener {
            val username = prefManager.getLoggedInUsername()
            if (username.isBlank()) {
                Toast.makeText(requireContext(), "Silakan login terlebih dahulu", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            binding.btnSyncAllBudgets.isEnabled = false
            binding.btnSyncAllBudgets.text = "Menyinkronkan..."

            FirebaseBudgetSyncHelper.syncAllBudgets(username, db.budgetDao()) { _, _, message ->
                val b = _binding ?: return@syncAllBudgets
                b.btnSyncAllBudgets.isEnabled = true
                b.btnSyncAllBudgets.text = "Sync Semua"
                context?.let { Toast.makeText(it, message, Toast.LENGTH_LONG).show() }
                loadBudgetList()
            }
        }

        // ---- Hitung ulang ----
        // Pemakaian budget SELALU diturunkan dari transaksi bulan berjalan, jadi "reset manual ke 0"
        // akan langsung tertimpa lagi. Tombol ini sekarang menghitung ulang (dan memicu notifikasi
        // bila ada budget yang sudah melewati ambang).
        binding.btnResetMonthNow.setOnClickListener {
            refreshBudgets(notifyAlerts = true)
            Toast.makeText(requireContext(), "Penggunaan budget dihitung ulang", Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshBudgets(notifyAlerts: Boolean) {
        val appContext = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            BudgetManager.recalculateAllBudgetUsage(appContext, notifyIfNeeded = notifyAlerts)
            loadBudgetList()
        }
    }

    private fun loadBudgetList() {
        val username = prefManager.getLoggedInUsername()
        viewLifecycleOwner.lifecycleScope.launch {
            val items = withContext(Dispatchers.IO) {
                db.budgetDao().selectAllByUser(username)
            }
            val b = _binding ?: return@launch

            val currentMonth = DateHelper.getCurrentMonthYear()
            b.tvBudgetMonth.text =
                "Budget Bulan ${DateHelper.formatMonthYearDisplay(currentMonth)}"

            val totalUsed = items.sumOf { it.usedAmount }
            val totalLimit = items.sumOf { it.monthlyLimit }
            b.tvTotalBudgetSummary.text =
                "${currencyFormat.format(totalUsed)} / ${currencyFormat.format(totalLimit)}"

            val syncedCount = items.count { it.isSynced }
            val unsyncedCount = items.size - syncedCount
            b.tvSyncStatusSummary.text = if (items.isEmpty()) {
                "Status sync: belum ada data"
            } else {
                "Status sync: $syncedCount tersinkron, $unsyncedCount belum sync"
            }

            budgetAdapter.isiData(items)

            if (items.isEmpty()) {
                b.tvEmptyBudget.visibility = View.VISIBLE
                b.rvBudgets.visibility = View.GONE
            } else {
                b.tvEmptyBudget.visibility = View.GONE
                b.rvBudgets.visibility = View.VISIBLE
            }
        }
    }

    // ---- Sync SATU budget ----
    private fun syncOneBudget(budget: Budget) {
        Toast.makeText(requireContext(), "Menyinkronkan \"${budget.categoryName}\"...", Toast.LENGTH_SHORT).show()
        FirebaseBudgetSyncHelper.syncSingleBudget(budget.copy(), db.budgetDao()) { _, message ->
            if (_binding == null) return@syncSingleBudget
            context?.let { Toast.makeText(it, message, Toast.LENGTH_SHORT).show() }
            loadBudgetList()
        }
    }

    private fun showBudgetDialog(editBudget: Budget?) {
        val expenseCategories = prefManager.getCategoriesByType("Pengeluaran")
        if (expenseCategories.isEmpty()) {
            Toast.makeText(
                requireContext(),
                "Tambahkan kategori pengeluaran terlebih dahulu di menu Kategori.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val dialogView = LayoutInflater.from(requireContext())
            .inflate(R.layout.dialog_budget, null)
        val spinnerCategory = dialogView.findViewById<Spinner>(R.id.spinnerBudgetCategory)
        val etLimit = dialogView.findViewById<EditText>(R.id.etBudgetLimit)

        val categoryNames = expenseCategories.map { it.name }
        val adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_item,
            categoryNames
        )
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinnerCategory.adapter = adapter

        if (editBudget != null) {
            val selectedIndex = expenseCategories.indexOfFirst { it.id == editBudget.categoryId }
            if (selectedIndex >= 0) {
                spinnerCategory.setSelection(selectedIndex)
            }
            spinnerCategory.isEnabled = false
            etLimit.setText(editBudget.monthlyLimit.toLong().toString())
        }

        val title = if (editBudget == null) "Tambah Budget Kategori" else "Edit Budget Kategori"

        val dialog = AlertDialog.Builder(requireContext())
            .setTitle(title)
            .setView(dialogView)
            .setPositiveButton("Simpan", null)   // listener dipasang di bawah agar dialog tidak menutup saat input salah
            .setNegativeButton("Batal", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val limitValue = etLimit.text.toString().trim().toDoubleOrNull()
                if (limitValue == null || limitValue <= 0) {
                    etLimit.error = "Masukkan batas budget yang valid"
                    return@setOnClickListener
                }

                if (editBudget != null) {
                    // Saat edit, kategori TIDAK boleh berubah (spinner dikunci). Pakai data budget itu sendiri,
                    // jangan item spinner (bisa salah jika kategori aslinya sudah dihapus).
                    val name = expenseCategories.firstOrNull { it.id == editBudget.categoryId }?.name
                        ?: editBudget.categoryName
                    saveBudget(editBudget, editBudget.categoryId, name, limitValue)
                } else {
                    val selected = expenseCategories[spinnerCategory.selectedItemPosition]
                    saveBudget(null, selected.id, selected.name, limitValue)
                }
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun saveBudget(
        editBudget: Budget?,
        categoryId: String,
        categoryName: String,
        limitValue: Double
    ) {
        val username = prefManager.getLoggedInUsername()
        val appContext = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val currentMonth = DateHelper.getCurrentMonthYear()
            withContext(Dispatchers.IO) {
                val dao = db.budgetDao()
                if (editBudget != null) {
                    editBudget.monthlyLimit = limitValue
                    editBudget.categoryName = categoryName
                    editBudget.isSynced = false
                    editBudget.updatedAt = System.currentTimeMillis()
                    dao.update(editBudget)
                } else {
                    val existing = dao.getBudgetByCategory(username, categoryId)
                    if (existing != null) {
                        existing.monthlyLimit = limitValue
                        existing.categoryName = categoryName
                        existing.monthYear = currentMonth
                        existing.isSynced = false
                        existing.updatedAt = System.currentTimeMillis()
                        dao.update(existing)
                    } else {
                        dao.insert(
                            Budget(
                                username = username,
                                categoryId = categoryId,
                                categoryName = categoryName,
                                monthlyLimit = limitValue,
                                usedAmount = 0.0,
                                monthYear = currentMonth,
                                lastNotifiedLevel = 0,
                                isSynced = false,
                                firebaseId = "",
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                    }
                }
            }

            // Hitung pemakaian dari transaksi yang sudah ada + cek notifikasi (limit baru bisa langsung >= 80%)
            BudgetManager.recalculateBudgetForCategory(appContext, categoryId, notifyIfNeeded = true)
            context?.let { Toast.makeText(it, "Budget berhasil disimpan", Toast.LENGTH_SHORT).show() }
            loadBudgetList()
        }
    }

    private fun confirmDeleteBudget(budget: Budget) {
        AlertDialog.Builder(requireContext())
            .setTitle("Hapus Budget")
            .setMessage("Hapus budget kategori \"${budget.categoryName}\"?")
            .setPositiveButton("Hapus") { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        db.budgetDao().delete(budget)
                    }
                    // Ikut hapus dokumennya di Firestore agar tidak tertinggal
                    FirebaseBudgetSyncHelper.deleteRemoteBudget(budget)
                    context?.let { Toast.makeText(it, "Budget dihapus", Toast.LENGTH_SHORT).show() }
                    loadBudgetList()
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
