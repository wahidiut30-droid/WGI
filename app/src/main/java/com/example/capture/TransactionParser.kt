package com.example.capture

import com.example.data.DetectedPaymentDraft
import com.example.data.ExpenseCategory
import com.example.data.PaymentMethod
import java.util.UUID

object TransactionParser {

    private val IGNORE_KEYWORDS = listOf(
        "otp", "one-time password", "verification code", "security code",
        "declined", "failed", "promo", "offer", "cashback up to", "reminder to pay",
        "credited", "received payment", "deposit", "refund"
    )

    private val DEBIT_KEYWORDS = listOf(
        "spent", "charged", "debited", "paid", "purchase", "purchased",
        "payment of", "transaction", "txn", "card ending", "visa", "mastercard",
        "amex", "pos", "withdrawn", "sent", "order total", "receipt"
    )

    private val AMOUNT_REGEX = Regex(
        """(?i)(?:(USD|EUR|GBP|CAD|AUD|BDT|INR|JPY|SGD)|(\$|€|£|৳|₹|¥))\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)|([0-9][0-9,]*(?:\.[0-9]{1,2})?)\s*(USD|EUR|GBP|CAD|AUD|BDT|INR|JPY|SGD)"""
    )

    private val MERCHANT_REGEX = Regex(
        """(?i)(?:\bat\b|\bto\b|\bmerchant[:\s]+|\bfrom\b)\s+([A-Za-z0-9&'.\- ]{2,40}?)(?:\s+(?:on|using|via|with|for|ref|card|\*|ending)\b|[.,;\n]|$)"""
    )

    private val CARD_LAST4_REGEX = Regex(
        """(?i)(?:card|visa|mastercard|amex|ending(?:\s+in)?|\*{2,}|x{2,})\s*([0-9]{4})\b"""
    )

    fun parse(title: String, body: String, fallbackCurrency: String = "USD"): DetectedPaymentDraft? {
        val combined = "$title $body".trim()
        if (combined.length < 8) return null
        val lower = combined.lowercase()

        if (IGNORE_KEYWORDS.any { it in lower } && !lower.contains("spent") && !lower.contains("charged")) {
            return null
        }
        if (DEBIT_KEYWORDS.none { it in lower }) {
            return null
        }

        val amountMatch = AMOUNT_REGEX.find(combined) ?: return null
        val rawCurrency = amountMatch.groupValues[1].ifBlank {
            symbolToCode(amountMatch.groupValues[2])
        }.ifBlank {
            amountMatch.groupValues[5]
        }.ifBlank {
            fallbackCurrency
        }.uppercase()

        val rawAmount = amountMatch.groupValues[3].ifBlank { amountMatch.groupValues[4] }
            .replace(",", "")
        val amount = rawAmount.toDoubleOrNull() ?: return null
        if (amount <= 0.0 || amount > 1_000_000.0) return null

        val merchant = MERCHANT_REGEX.find(combined)?.groupValues?.get(1)?.trim()
            ?.replace(Regex("\\s+"), " ")
            ?.takeIf { it.length >= 2 }
            ?: title.trim().take(36).ifBlank { "Card Purchase" }

        val cardLast4 = CARD_LAST4_REGEX.find(combined)?.groupValues?.get(1).orEmpty()

        val paymentMethod = when {
            lower.contains("online") || lower.contains("paypal") || lower.contains("stripe") ||
                lower.contains("apple pay") || lower.contains("google pay") || lower.contains("checkout") -> {
                if (lower.contains("wallet") || lower.contains("apple pay") || lower.contains("google pay")) {
                    PaymentMethod.WALLET
                } else {
                    PaymentMethod.ONLINE
                }
            }
            lower.contains("transfer") || lower.contains("ach") || lower.contains("wire") -> PaymentMethod.BANK_TRANSFER
            cardLast4.isNotBlank() || lower.contains("card") || lower.contains("visa") ||
                lower.contains("mastercard") || lower.contains("pos") -> PaymentMethod.CARD
            else -> PaymentMethod.ONLINE
        }

        val category = guessCategory("$merchant $lower")

        return DetectedPaymentDraft(
            id = UUID.randomUUID().toString(),
            merchant = merchant.take(100),
            amount = amount,
            currency = rawCurrency.take(6),
            category = category,
            paymentMethod = paymentMethod,
            cardLast4 = cardLast4,
            rawMessage = combined.take(300),
            detectedAtMillis = System.currentTimeMillis(),
        )
    }

    private fun symbolToCode(symbol: String): String = when (symbol) {
        "$" -> "USD"
        "€" -> "EUR"
        "£" -> "GBP"
        "৳" -> "BDT"
        "₹" -> "INR"
        "¥" -> "JPY"
        else -> ""
    }

    fun guessCategory(text: String): ExpenseCategory {
        val l = text.lowercase()
        return when {
            listOf("coffee", "starbucks", "cafe", "restaurant", "pizza", "burger", "doordash", "ubereats", "food", "diner", "sushi").any { it in l } -> ExpenseCategory.Food
            listOf("grocery", "whole foods", "trader joe", "walmart", "aldi", "costco", "market", "supermarket", "kroger").any { it in l } -> ExpenseCategory.Groceries
            listOf("uber", "lyft", "shell", "chevron", "gas", "fuel", "metro", "transit", "parking", "taxi", "train").any { it in l } -> ExpenseCategory.Transport
            listOf("amazon", "target", "nike", "zara", "apple store", "best buy", "ikea", "shop", "mall").any { it in l } -> ExpenseCategory.Shopping
            listOf("electric", "water", "internet", "comcast", "verizon", "at&t", "rent", "utility", "insurance", "bill").any { it in l } -> ExpenseCategory.Bills
            listOf("pharmacy", "cvs", "walgreens", "clinic", "hospital", "doctor", "dental", "gym", "health", "fitness").any { it in l } -> ExpenseCategory.Health
            listOf("netflix", "spotify", "hulu", "disney", "cinema", "movie", "ticket", "steam", "playstation", "concert").any { it in l } -> ExpenseCategory.Entertainment
            listOf("airline", "delta", "united", "hotel", "airbnb", "marriott", "booking", "flight", "expedia").any { it in l } -> ExpenseCategory.Travel
            listOf("google cloud", "aws", "github", "figma", "openai", "software", "adobe", "icloud", "tech").any { it in l } -> ExpenseCategory.Tech
            else -> ExpenseCategory.Other
        }
    }
}
