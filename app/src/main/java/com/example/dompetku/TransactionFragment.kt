package com.example.dompetku

import android.content.SharedPreferences
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import com.example.dompetku.helper.BudgetManager
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.dompetku.R
import com.example.dompetku.databinding.FragmentTransactionBinding
import com.google.gson.Gson

class TransactionFragment : Fragment() {

    private var _binding: FragmentTransactionBinding? = null
    private val binding get() = _binding!!
    private lateinit var prefManager: SharedPrefManager
    private lateinit var transactionRepo: TransactionRepository
    private lateinit var adapter: TransactionAdapter
    private val gson = Gson()

    private var allTransactions: List<Transaction> = emptyList()
    private var currentFilter = "Semua"
    private var currentCategoryFilter = "Semua Kategori"
    private var currentSyncFilter = "Semua Status"
    private var currentSearch = ""
    private var categoryOptions: List<String> = listOf("Semua Kategori")
    private var sortByDateDesc = true
    private var sortByAmountDesc = true
    private var sortBy = "date"
    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "spTransaction" && _binding != null) {
            loadTransactions()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTransactionBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefManager = SharedPrefManager(requireContext())
        transactionRepo = TransactionRepository(requireContext())

        setupRecyclerView()
        setupSearch()
        setupFilter()
        setupCategoryFilter()
        setupSyncFilter()
        setupSort()
        setupResetFilter()
        setupSyncAll()

        loadTransactions()
    }

    override fun onResume() {
        super.onResume()
        if (::prefManager.isInitialized) {
            prefManager.sp.registerOnSharedPreferenceChangeListener(prefListener)
            loadTransactions()
        }
    }

    override fun onPause() {
        super.onPause()
        if (::prefManager.isInitialized) {
            prefManager.sp.unregisterOnSharedPreferenceChangeListener(prefListener)
        }
    }

    private fun setupRecyclerView() {
        adapter = TransactionAdapter(
            mutableListOf(),
            onEdit = { transaction -> editTransaction(transaction) },
            onDelete = { transaction -> deleteTransaction(transaction) },
            onSync = { transaction -> syncSingleTransaction(transaction) }
        )
        binding.rvTransactions.layoutManager = LinearLayoutManager(requireContext())
        binding.rvTransactions.adapter = adapter
    }

    private fun setupSearch() {
        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                currentSearch = s.toString().trim()
                applyFiltersAndSort()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun setupFilter() {
        val filterOptions = arrayOf("Semua", "Pemasukan", "Pengeluaran")
        val spinnerAdapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_item,
            filterOptions
        )
        spinnerAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.spinnerFilter.adapter = spinnerAdapter

        binding.spinnerFilter.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                currentFilter = filterOptions[position]
                applyFiltersAndSort()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun setupCategoryFilter() {
        refreshCategoryFilterOptions()
        binding.spinnerCategoryFilter.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (position in categoryOptions.indices) {
                    currentCategoryFilter = categoryOptions[position]
                    applyFiltersAndSort()
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun refreshCategoryFilterOptions() {
        val namesFromPrefs = prefManager.getCategories().map { it.name }
        val namesFromTx = prefManager.getTransactions().map { it.categoryName }
        val uniqueNames = (namesFromPrefs + namesFromTx)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()

        categoryOptions = listOf("Semua Kategori") + uniqueNames
        val spinnerAdapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_item,
            categoryOptions
        )
        spinnerAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.spinnerCategoryFilter.adapter = spinnerAdapter

        val selectedIndex = categoryOptions.indexOf(currentCategoryFilter)
        if (selectedIndex >= 0) {
            binding.spinnerCategoryFilter.setSelection(selectedIndex)
        } else {
            currentCategoryFilter = "Semua Kategori"
            binding.spinnerCategoryFilter.setSelection(0)
        }
    }

    private fun setupSyncFilter() {
        val syncOptions = arrayOf("Semua Status", "Sudah Sync", "Belum Sync")
        val spinnerAdapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_item,
            syncOptions
        )
        spinnerAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.spinnerSyncFilter.adapter = spinnerAdapter

        binding.spinnerSyncFilter.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                currentSyncFilter = syncOptions[position]
                applyFiltersAndSort()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun setupResetFilter() {
        binding.btnResetFilter.setOnClickListener {
            currentFilter = "Semua"
            currentCategoryFilter = "Semua Kategori"
            currentSyncFilter = "Semua Status"
            currentSearch = ""
            binding.etSearch.setText("")
            binding.spinnerFilter.setSelection(0)
            binding.spinnerCategoryFilter.setSelection(0)
            binding.spinnerSyncFilter.setSelection(0)
            applyFiltersAndSort()
        }
    }

    private fun setupSort() {
        binding.btnSortDate.setOnClickListener {
            sortBy = "date"
            sortByDateDesc = !sortByDateDesc
            binding.btnSortDate.text = if (sortByDateDesc) "Tanggal (Desc)" else "Tanggal (Asc)"
            applyFiltersAndSort()
        }

        binding.btnSortAmount.setOnClickListener {
            sortBy = "amount"
            sortByAmountDesc = !sortByAmountDesc
            binding.btnSortAmount.text = if (sortByAmountDesc) "Jumlah (Desc)" else "Jumlah (Asc)"
            applyFiltersAndSort()
        }
    }

    private fun setupSyncAll() {
        binding.btnSyncAll.setOnClickListener {
            syncAllTransactions()
        }
    }

    private fun syncSingleTransaction(transaction: Transaction) {
        transactionRepo.syncSingleTransaction(transaction) { success, errorMessage ->
            if (!isAdded) return@syncSingleTransaction
            if (success) {
                Toast.makeText(
                    requireContext(),
                    "Transaksi \"${transaction.description}\" berhasil disinkronkan",
                    Toast.LENGTH_SHORT
                ).show()
                loadTransactions()
            } else {
                Toast.makeText(
                    requireContext(),
                    "Gagal sync transaksi: $errorMessage",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun syncAllTransactions() {
        binding.btnSyncAll.isEnabled = false
        transactionRepo.syncFromFirestore(forceServer = true) { success, count, errorMessage ->
            if (!isAdded || _binding == null) return@syncFromFirestore
            binding.btnSyncAll.isEnabled = true
            if (success) {
                Toast.makeText(
                    requireContext(),
                    "Sinkronisasi keseluruhan berhasil ($count transaksi)",
                    Toast.LENGTH_SHORT
                ).show()
                loadTransactions()
            } else {
                Toast.makeText(
                    requireContext(),
                    "Gagal sinkronisasi semua data: $errorMessage",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun loadTransactions() {
        allTransactions = prefManager.getTransactions()
        refreshCategoryFilterOptions()
        applyFiltersAndSort()
    }

    private fun applyFiltersAndSort() {
        var filtered = allTransactions.toList()

        filtered = when (currentFilter) {
            "Pemasukan" -> filtered.filter { it.type.equals("Pemasukan", ignoreCase = true) }
            "Pengeluaran" -> filtered.filter { it.type.equals("Pengeluaran", ignoreCase = true) }
            else -> filtered
        }

        if (currentCategoryFilter != "Semua Kategori") {
            filtered = filtered.filter {
                it.categoryName.equals(currentCategoryFilter, ignoreCase = true)
            }
        }

        filtered = when (currentSyncFilter) {
            "Sudah Sync" -> filtered.filter { it.synced }
            "Belum Sync" -> filtered.filter { !it.synced }
            else -> filtered
        }

        if (currentSearch.isNotEmpty()) {
            filtered = filtered.filter {
                it.description.contains(currentSearch, ignoreCase = true) ||
                it.categoryName.contains(currentSearch, ignoreCase = true)
            }
        }

        filtered = if (sortBy == "amount") {
            if (sortByAmountDesc) filtered.sortedByDescending { it.amount }
            else filtered.sortedBy { it.amount }
        } else {
            if (sortByDateDesc) filtered.sortedByDescending { it.date }
            else filtered.sortedBy { it.date }
        }

        adapter.updateData(filtered)

        if (filtered.isEmpty()) {
            binding.tvEmptyTransaction.visibility = View.VISIBLE
            binding.rvTransactions.visibility = View.GONE
        } else {
            binding.tvEmptyTransaction.visibility = View.GONE
            binding.rvTransactions.visibility = View.VISIBLE
        }
    }

    private fun editTransaction(transaction: Transaction) {
        val bundle = Bundle().apply {
            putString("transaction_json", gson.toJson(transaction))
        }

        if (transaction.type.equals("Pemasukan", ignoreCase = true)) {
            findNavController().navigate(R.id.action_transaction_to_income, bundle)
        } else {
            findNavController().navigate(R.id.action_transaction_to_expense, bundle)
        }
    }

    private fun deleteTransaction(transaction: Transaction) {
        AlertDialog.Builder(requireContext())
            .setTitle("Hapus Transaksi")
            .setMessage("Apakah Anda yakin ingin menghapus transaksi \"${transaction.description}\"?")
            .setPositiveButton("Hapus") { _, _ ->
                transactionRepo.deleteTransaction(transaction.id)
                if (transaction.type.equals("Pengeluaran", ignoreCase = true)) {
                    BudgetManager.launchRecalculateForCategory(requireContext(), transaction.categoryId, false)
                }
                Toast.makeText(requireContext(), "Transaksi berhasil dihapus",
                    Toast.LENGTH_SHORT).show()
                loadTransactions()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

