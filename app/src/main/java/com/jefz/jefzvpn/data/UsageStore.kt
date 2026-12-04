package com.jefz.jefzvpn.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Calendar

/** Pemakaian data VPN per hari (byte xray <-> server), diringkas untuk hari ini s/d tahun ini. */
class UsageStore(context: Context) {

    data class Summary(
        val today: Long = 0, val yesterday: Long = 0, val week: Long = 0,
        val month: Long = 0, val year: Long = 0
    )

    private val prefs = context.getSharedPreferences("usage", Context.MODE_PRIVATE)
    private var pending = 0L
    private val _summary = MutableStateFlow(compute())
    val summary: StateFlow<Summary> = _summary

    private fun key(c: Calendar) =
        c.get(Calendar.YEAR) * 10000 + (c.get(Calendar.MONTH) + 1) * 100 + c.get(Calendar.DAY_OF_MONTH)

    @Synchronized
    fun add(bytes: Long) {
        pending += bytes
    }

    @Synchronized
    fun flush() {
        if (pending > 0) {
            val k = key(Calendar.getInstance()).toString()
            prefs.edit().putLong(k, prefs.getLong(k, 0) + pending).apply()
            pending = 0
        }
        _summary.value = compute()
    }

    private fun compute(): Summary {
        val now = Calendar.getInstance()
        val today = key(now)
        val yesterday = key((now.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, -1) })
        val weekStart = key((now.clone() as Calendar).apply {
            firstDayOfWeek = Calendar.MONDAY
            set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
        })
        var t = 0L; var y = 0L; var w = 0L; var m = 0L; var yr = 0L
        for ((k, v) in prefs.all) {
            val day = k.toIntOrNull() ?: continue
            val b = (v as? Long) ?: continue
            if (day == today) t += b
            if (day == yesterday) y += b
            if (day in weekStart..today) w += b
            if (day / 100 == today / 100) m += b
            if (day / 10000 == today / 10000) yr += b
        }
        return Summary(t, y, w, m, yr)
    }
}
