package com.example.dompetku

import android.content.SharedPreferences
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.example.dompetku.R
import com.example.dompetku.databinding.FragmentBalanceBinding
import java.text.NumberFormat
import java.util.Locale

class BalanceFragment : Fragment() {

    private var _binding: FragmentBalanceBinding? = null
    private val binding get() = _binding!!
    private lateinit var prefManager: SharedPrefManager
    private val currencyFormat = NumberFormat.getCurrencyInstance(Locale("id", "ID"))
    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "spTransaction" && _binding != null) {
            loadBalance()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentBalanceBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefManager = SharedPrefManager(requireContext())
        loadBalance()
    }

    override fun onResume() {
        super.onResume()
        if (::prefManager.isInitialized) {
            prefManager.sp.registerOnSharedPreferenceChangeListener(prefListener)
            loadBalance()
        }
    }

    override fun onPause() {
        super.onPause()
        if (::prefManager.isInitialized) {
            prefManager.sp.unregisterOnSharedPreferenceChangeListener(prefListener)
        }
    }

    private fun loadBalance() {
        val totalIncome = prefManager.getTotalIncome()
        val totalExpense = prefManager.getTotalExpense()
        val balance = prefManager.getBalance()

        binding.tvBalanceAmount.text = currencyFormat.format(balance)
        binding.tvBalanceIncome.text = currencyFormat.format(totalIncome)
        binding.tvBalanceExpense.text = currencyFormat.format(totalExpense)

        if (balance >= 0) {
            binding.tvBalanceAmount.setTextColor(
                ContextCompat.getColor(requireContext(), R.color.green)
            )
        } else {
            binding.tvBalanceAmount.setTextColor(
                ContextCompat.getColor(requireContext(), R.color.red)
            )
        }

        val totalTransactions = prefManager.getTransactions().size
        val incomeCount = prefManager.getTransactionsByType("Pemasukan").size
        val expenseCount = prefManager.getTransactionsByType("Pengeluaran").size

        binding.tvTotalTransactionCount.text = "Total Transaksi: $totalTransactions"
        binding.tvIncomeCount.text = "Transaksi Pemasukan: $incomeCount"
        binding.tvExpenseCount.text = "Transaksi Pengeluaran: $expenseCount"
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
