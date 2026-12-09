package com.example.dompetku

import android.content.SharedPreferences
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.dompetku.databinding.FragmentReportBinding
import java.text.NumberFormat
import java.util.Calendar
import java.util.Locale

class ReportFragment : Fragment() {

    private var _binding: FragmentReportBinding? = null
    private val binding get() = _binding!!
    private lateinit var prefManager: SharedPrefManager
    private val currencyFormat = NumberFormat.getCurrencyInstance(Locale("id", "ID"))
    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "spTransaction" && _binding != null) {
            loadReport()
        }
    }

    private val months = arrayOf(
        "Januari", "Februari", "Maret", "April", "Mei", "Juni",
        "Juli", "Agustus", "September", "Oktober", "November", "Desember"
    )

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentReportBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefManager = SharedPrefManager(requireContext())

        setupMonthSpinner()
        setupYearSpinner()
        setupShowReportButton()
    }

    override fun onResume() {
        super.onResume()
        if (::prefManager.isInitialized) {
            prefManager.sp.registerOnSharedPreferenceChangeListener(prefListener)
            loadReport()
        }
    }

    override fun onPause() {
        super.onPause()
        if (::prefManager.isInitialized) {
            prefManager.sp.unregisterOnSharedPreferenceChangeListener(prefListener)
        }
    }

    private fun setupMonthSpinner() {
        val monthAdapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_item,
            months
        )
        monthAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.spinnerMonth.adapter = monthAdapter

        val currentMonth = Calendar.getInstance().get(Calendar.MONTH)
        binding.spinnerMonth.setSelection(currentMonth)
    }

    private fun setupYearSpinner() {
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
        val years = (currentYear - 5..currentYear + 1).map { it.toString() }.toTypedArray()

        val yearAdapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_item,
            years
        )
        yearAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.spinnerYear.adapter = yearAdapter

        val defaultIndex = years.indexOf(currentYear.toString())
        if (defaultIndex >= 0) {
            binding.spinnerYear.setSelection(defaultIndex)
        }
    }

    private fun setupShowReportButton() {
        binding.btnShowReport.setOnClickListener {
            loadReport()
        }

        loadReport()
    }

    private fun loadReport() {
        val selectedMonth = binding.spinnerMonth.selectedItemPosition + 1
        val selectedYear = binding.spinnerYear.selectedItem.toString().toInt()

        val monthlyTransactions = prefManager.getTransactionsByMonth(selectedYear, selectedMonth)

        val totalIncome = monthlyTransactions
            .filter { it.type.equals("Pemasukan", ignoreCase = true) }
            .sumOf { it.amount }

        val totalExpense = monthlyTransactions
            .filter { it.type.equals("Pengeluaran", ignoreCase = true) }
            .sumOf { it.amount }

        val difference = totalIncome - totalExpense

        binding.tvReportIncome.text = currencyFormat.format(totalIncome)
        binding.tvReportExpense.text = currencyFormat.format(totalExpense)
        binding.tvReportDifference.text = currencyFormat.format(difference)

        val monthName = months[selectedMonth - 1]
        binding.tvReportPeriod.text = "Periode: $monthName $selectedYear"

        val sortedTransactions = monthlyTransactions
            .sortedByDescending { it.date }
            .toMutableList()

        val adapter = TransactionAdapter(
            sortedTransactions,
            onEdit = { },
            onDelete = { },
            showActions = false
        )
        binding.rvReportTransactions.layoutManager = LinearLayoutManager(requireContext())
        binding.rvReportTransactions.adapter = adapter

        if (monthlyTransactions.isEmpty()) {
            binding.tvReportEmpty.visibility = View.VISIBLE
            binding.rvReportTransactions.visibility = View.GONE
        } else {
            binding.tvReportEmpty.visibility = View.GONE
            binding.rvReportTransactions.visibility = View.VISIBLE
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
