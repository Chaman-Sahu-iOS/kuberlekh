package com.chamansahu.kuberlekh.capture

import android.content.Context

/**
 * The user's choice to read bank alert emails from mail notifications (off by default). Even when on,
 * only notifications whose sender is a known bank are read (see BankEmail); everything else is ignored.
 */
object BankEmailAlerts {
    private const val PREFS = "bank_email"
    private const val KEY = "on"
    fun isOn(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)
    fun set(context: Context, on: Boolean) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
}
