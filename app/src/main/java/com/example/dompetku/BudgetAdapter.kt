package com.example.dompetku

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.example.dompetku.database.Budget
import com.example.dompetku.databinding.ItemBudgetBinding
import com.example.dompetku.helper.BudgetNotificationHelper
import java.text.NumberFormat
import java.util.Locale

class BudgetAdapter(
    private var budgets: MutableList<Budget>,
    private val onSync: (Budget) -> Unit,
    private val onEdit: (Budget) -> Unit,
    private val onDelete: (Budget) -> Unit
) : RecyclerView.Adapter<BudgetAdapter.BudgetViewHolder>() {

    private val currencyFormat = NumberFormat.getCurrencyInstance(Locale("id", "ID"))

    inner class BudgetViewHolder(val binding: ItemBudgetBinding) :
        RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): BudgetViewHolder {
        val binding = ItemBudgetBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return BudgetViewHolder(binding)
    }

    override fun onBindViewHolder(holder: BudgetViewHolder, position: Int) {
        val budget = budgets[position]
        val context = holder.itemView.context

        val percentRaw = if (budget.monthlyLimit > 0) {
            ((budget.usedAmount / budget.monthlyLimit) * 100).toInt()
        } else 0
        val progressValue = percentRaw.coerceIn(0, 100)
        val remaining = budget.monthlyLimit - budget.usedAmount
        val level = BudgetNotificationHelper.getBudgetLevel(budget)

        val (statusText, statusColorRes) = when (level) {
            2 -> "Terlampaui!" to R.color.red
            1 -> "Hampir Terlampaui (>=80%)" to R.color.orange
            else -> "Aman" to R.color.green
        }
        val statusColor = ContextCompat.getColor(context, statusColorRes)

        holder.binding.apply {
            tvBudgetCategory.text = budget.categoryName
            tvBudgetAlertBadge.text = statusText
            tvBudgetAlertBadge.setTextColor(statusColor)

            tvBudgetUsage.text =
                "${currencyFormat.format(budget.usedAmount)} / ${currencyFormat.format(budget.monthlyLimit)}"
            tvBudgetPercent.text = "$percentRaw%"
            tvBudgetPercent.setTextColor(statusColor)

            progressBudget.progress = progressValue
            progressBudget.progressTintList = ColorStateList.valueOf(statusColor)

            tvBudgetRemaining.text = if (remaining >= 0) {
                "Sisa: ${currencyFormat.format(remaining)}"
            } else {
                "Lebih: ${currencyFormat.format(-remaining)}"
            }

            if (budget.isSynced) {
                tvBudgetSyncStatus.text = "Sudah Sync"
                tvBudgetSyncStatus.setTextColor(ContextCompat.getColor(context, R.color.green))
                btnSyncBudget.setImageResource(R.drawable.ic_sync_done)
            } else {
                tvBudgetSyncStatus.text = "Belum Sync"
                tvBudgetSyncStatus.setTextColor(ContextCompat.getColor(context, R.color.orange))
                btnSyncBudget.setImageResource(R.drawable.ic_sync)
            }

            btnSyncBudget.setOnClickListener { onSync(budget) }
            btnEditBudget.setOnClickListener { onEdit(budget) }
            btnDeleteBudget.setOnClickListener { onDelete(budget) }
        }
    }

    override fun getItemCount(): Int = budgets.size

    fun isiData(newBudgets: List<Budget>) {
        budgets.clear()
        budgets.addAll(newBudgets)
        notifyDataSetChanged()
    }
}
