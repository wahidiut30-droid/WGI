package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.dayLedgerDataStore by preferencesDataStore(name = "dayledger_prefs")

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DEFAULT_CURRENCY = stringPreferencesKey("default_currency")
        val AUTO_CAPTURE_ENABLED = booleanPreferencesKey("auto_capture_enabled")
        val AUTO_TAG_LOCATION = booleanPreferencesKey("auto_tag_location")
        val DEFAULT_REMINDER_MINS = longPreferencesKey("default_reminder_mins")
        val PENDING_DRAFTS_JSON = stringPreferencesKey("pending_payment_drafts_json")
    }

    val preferences: Flow<AppPreferences> = context.applicationContext.dayLedgerDataStore.data.map { prefs ->
        AppPreferences(
            themeMode = ThemeMode.entries.firstOrNull { it.name == prefs[Keys.THEME_MODE] } ?: ThemeMode.SYSTEM,
            defaultCurrency = prefs[Keys.DEFAULT_CURRENCY] ?: "USD",
            autoCaptureEnabled = prefs[Keys.AUTO_CAPTURE_ENABLED] ?: true,
            autoTagLocationEnabled = prefs[Keys.AUTO_TAG_LOCATION] ?: true,
            defaultReminderMinutes = prefs[Keys.DEFAULT_REMINDER_MINS] ?: 30L,
        )
    }

    val pendingDrafts: Flow<List<DetectedPaymentDraft>> =
        context.applicationContext.dayLedgerDataStore.data.map { prefs ->
            decodeDrafts(prefs[Keys.PENDING_DRAFTS_JSON].orEmpty())
        }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.applicationContext.dayLedgerDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDefaultCurrency(currency: String) {
        val clean = currency.trim().uppercase().take(6).ifBlank { "USD" }
        context.applicationContext.dayLedgerDataStore.edit { it[Keys.DEFAULT_CURRENCY] = clean }
    }

    suspend fun setAutoCaptureEnabled(enabled: Boolean) {
        context.applicationContext.dayLedgerDataStore.edit { it[Keys.AUTO_CAPTURE_ENABLED] = enabled }
    }

    suspend fun setAutoTagLocationEnabled(enabled: Boolean) {
        context.applicationContext.dayLedgerDataStore.edit { it[Keys.AUTO_TAG_LOCATION] = enabled }
    }

    suspend fun setDefaultReminderMinutes(minutes: Long) {
        context.applicationContext.dayLedgerDataStore.edit { it[Keys.DEFAULT_REMINDER_MINS] = minutes.coerceIn(0L, 10_080L) }
    }

    suspend fun addDraft(draft: DetectedPaymentDraft) {
        context.applicationContext.dayLedgerDataStore.edit { prefs ->
            val current = decodeDrafts(prefs[Keys.PENDING_DRAFTS_JSON].orEmpty()).toMutableList()
            // Deduplicate near-identical drafts within 2 minutes
            val duplicate = current.any {
                it.merchant.equals(draft.merchant, ignoreCase = true) &&
                    it.amount == draft.amount &&
                    kotlin.math.abs(it.detectedAtMillis - draft.detectedAtMillis) < 120_000L
            }
            if (!duplicate) {
                current.add(0, draft)
                prefs[Keys.PENDING_DRAFTS_JSON] = encodeDrafts(current.take(25))
            }
        }
    }

    suspend fun removeDraft(draftId: String) {
        context.applicationContext.dayLedgerDataStore.edit { prefs ->
            val remaining = decodeDrafts(prefs[Keys.PENDING_DRAFTS_JSON].orEmpty())
                .filterNot { it.id == draftId }
            prefs[Keys.PENDING_DRAFTS_JSON] = encodeDrafts(remaining)
        }
    }

    private fun encodeDrafts(drafts: List<DetectedPaymentDraft>): String {
        val arr = JSONArray()
        drafts.forEach { d ->
            arr.put(
                JSONObject().apply {
                    put("id", d.id)
                    put("merchant", d.merchant)
                    put("amount", d.amount)
                    put("currency", d.currency)
                    put("category", d.category.label)
                    put("paymentMethod", d.paymentMethod.name)
                    put("cardLast4", d.cardLast4)
                    put("rawMessage", d.rawMessage.take(300))
                    put("detectedAtMillis", d.detectedAtMillis)
                    if (d.latitude != null) put("latitude", d.latitude)
                    if (d.longitude != null) put("longitude", d.longitude)
                    put("locationName", d.locationName)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeDrafts(raw: String): List<DetectedPaymentDraft> {
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        DetectedPaymentDraft(
                            id = o.optString("id"),
                            merchant = o.optString("merchant", "Card Purchase"),
                            amount = o.optDouble("amount", 0.0),
                            currency = o.optString("currency", "USD"),
                            category = ExpenseCategory.fromRaw(o.optString("category", "Other")),
                            paymentMethod = PaymentMethod.fromRaw(o.optString("paymentMethod", "CARD")),
                            cardLast4 = o.optString("cardLast4", ""),
                            rawMessage = o.optString("rawMessage", ""),
                            detectedAtMillis = o.optLong("detectedAtMillis", System.currentTimeMillis()),
                            latitude = if (o.has("latitude") && !o.isNull("latitude")) o.optDouble("latitude") else null,
                            longitude = if (o.has("longitude") && !o.isNull("longitude")) o.optDouble("longitude") else null,
                            locationName = o.optString("locationName", ""),
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
