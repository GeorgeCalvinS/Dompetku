package com.example.dompetku.helper

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object DateHelper {

    // Kunci bulan (yyyy-MM) HARUS pakai Locale.US supaya angka selalu 0-9
    // dan tidak berubah mengikuti bahasa/region perangkat.
    private val MONTH_KEY_REGEX = Regex("^\\d{4}-\\d{2}.*")

    fun getCurrentDate(): String {
        val dateFormat = SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.getDefault())
        return dateFormat.format(Date())
    }

    fun getCurrentMonthYear(): String {
        return SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
    }

    /**
     * Mengambil "yyyy-MM" dari tanggal transaksi ("yyyy-MM-dd" atau "yyyy/MM/dd").
     * Jika format tidak dikenali mengembalikan "" (BUKAN bulan ini), supaya transaksi
     * dengan tanggal rusak tidak ikut terhitung ke budget bulan berjalan.
     */
    fun getMonthYearFromDate(date: String): String {
        val normalized = date.trim().replace('/', '-')
        return if (normalized.length >= 7 && MONTH_KEY_REGEX.matches(normalized)) {
            normalized.substring(0, 7)
        } else {
            ""
        }
    }

    fun formatMonthYearDisplay(monthYear: String): String {
        return try {
            val inputFormat = SimpleDateFormat("yyyy-MM", Locale.US)
            val outputFormat = SimpleDateFormat("MMMM yyyy", Locale("id", "ID"))
            val parsedDate = inputFormat.parse(monthYear)
            if (parsedDate != null) outputFormat.format(parsedDate) else monthYear
        } catch (e: Exception) {
            monthYear
        }
    }
}
