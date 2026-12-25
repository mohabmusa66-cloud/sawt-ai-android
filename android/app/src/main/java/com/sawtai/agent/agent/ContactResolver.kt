package com.sawtai.agent.agent

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

data class ContactMatch(
    val displayName: String,
    val number: String
)

/**
 * Resolves Arabic & English contact names/emails from Android ContactsContract
 * and normalizes Egyptian phone numbers (01xxxxxxxxx -> 201xxxxxxxxx) for WhatsApp wa.me links.
 */
class ContactResolver(private val context: Context) {

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    fun findPhoneMatches(queryName: String, limit: Int = 5): List<ContactMatch> {
        if (!hasPermission()) return emptyList()
        val target = normalizeArabicName(queryName)
        if (target.isBlank()) return emptyList()

        val exact = mutableListOf<ContactMatch>()
        val partial = mutableListOf<ContactMatch>()
        val seenNumbers = mutableSetOf<String>()

        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext()) {
                    val displayName = cursor.getString(nameIdx)?.trim().orEmpty()
                    val rawNumber = cursor.getString(numIdx)?.trim().orEmpty()
                    if (displayName.isBlank() || rawNumber.isBlank()) continue
                    val normalizedNum = ActionExecutor.normalizeDigits(rawNumber).replace(Regex("[^0-9+]"), "")
                    if (normalizedNum.length < 3 || !seenNumbers.add(normalizedNum)) continue

                    val normContact = normalizeArabicName(displayName)
                    if (normContact == target) {
                        exact.add(ContactMatch(displayName, normalizedNum))
                    } else if (normContact.contains(target) || target.contains(normContact) && normContact.length >= 3) {
                        partial.add(ContactMatch(displayName, normalizedNum))
                    } else {
                        val queryTokens = target.split(" ").filter { it.length >= 2 }
                        if (queryTokens.isNotEmpty() && queryTokens.all { normContact.contains(it) }) {
                            partial.add(ContactMatch(displayName, normalizedNum))
                        }
                    }
                }
            }
        }
        return (exact + partial).take(limit)
    }

    fun findEmail(queryName: String): String? {
        if (!hasPermission()) return null
        val target = normalizeArabicName(queryName)
        if (target.isBlank()) return null

        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Email.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Email.ADDRESS
        )
        return runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                projection,
                null,
                null,
                null
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Email.DISPLAY_NAME)
                val mailIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Email.ADDRESS)
                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameIdx)?.trim().orEmpty()
                    val mail = cursor.getString(mailIdx)?.trim().orEmpty()
                    if (mail.isNotBlank() && normalizeArabicName(name).contains(target)) {
                        return@use mail
                    }
                }
                null
            }
        }.getOrNull()
    }

    companion object {
        private val TASHKEEL = Regex("[\u064B-\u065F\u0670\u0640]")

        fun normalizeArabicName(input: String): String {
            var s = ActionExecutor.normalizeDigits(input)
                .replace(TASHKEEL, "")
                .replace("أ", "ا")
                .replace("إ", "ا")
                .replace("آ", "ا")
                .replace("ٱ", "ا")
                .replace("ة", "ه")
                .replace("ى", "ي")
                .replace("ؤ", "و")
                .replace("ئ", "ي")
                .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
                .trim()
                .lowercase()
                .replace(Regex("\\s+"), " ")
            // Remove common Arabic definite prefix "ال" per token for forgiving matching
            s = s.split(" ").joinToString(" ") { token ->
                if (token.startsWith("ال") && token.length >= 4) token.removePrefix("ال") else token
            }
            return s.trim()
        }

        /**
         * Strips spoken Arabic call/message prepositions like "بأحمد" -> "أحمد", "لمحمد" -> "محمد", "على ماما" -> "ماما".
         */
        fun cleanSpokenContactName(raw: String): String {
            var s = raw.trim()
                .replace(Regex("^(على|علي|مع|عن|في|إلى|الي|عند|ل|ب|لـ|بـ)\\s+"), "")
                .trim()
            // Strip attached ب/ل only when the word doesn't look like a common root starting with those letters if short
            if ((s.startsWith("بـ") || s.startsWith("لـ")) && s.length > 3) {
                s = s.substring(2).trim()
            } else if ((s.startsWith("ب") || s.startsWith("ل")) && s.length >= 4) {
                val withoutFirst = s.substring(1)
                if (withoutFirst.startsWith("ا") || withoutFirst.startsWith("أ") ||
                    withoutFirst.startsWith("إ") || withoutFirst.startsWith("م") ||
                    withoutFirst.startsWith("ع") || withoutFirst.startsWith("س") ||
                    withoutFirst.startsWith("ي") || withoutFirst.startsWith("ن") ||
                    withoutFirst.startsWith("ك") || withoutFirst.startsWith("ح") ||
                    withoutFirst.startsWith("خ") || withoutFirst.startsWith("ط") ||
                    withoutFirst.startsWith("ف") || withoutFirst.startsWith("ر") ||
                    withoutFirst.startsWith("ز") || withoutFirst.startsWith("د") ||
                    withoutFirst.startsWith("و") || withoutFirst.startsWith("ت") ||
                    withoutFirst.startsWith("ش") || withoutFirst.startsWith("ج") ||
                    withoutFirst.startsWith("ه")
                ) {
                    // Only strip when it clearly looks like preposition+name (e.g., بمحمد, لأحمد, لماما, لبابا)
                    val commonNamesNotToStrip = setOf("باسم", "باهر", "بدر", "بسام", "لطفي", "ليلي", "ليلى", "لمياء", "بلال", "بشير", "بكار")
                    val normFull = normalizeArabicName(s)
                    if (normFull !in commonNamesNotToStrip) {
                        s = withoutFirst
                    }
                }
            }
            return s.trim()
        }

        /**
         * Formats phone numbers into digits-only international format required by WhatsApp wa.me links.
         * Handles Egyptian local numbers cleanly:
         *  - 01001234567 -> 201001234567
         *  - +20 100 123 4567 -> 201001234567
         *  - 00201001234567 -> 201001234567
         *  - ٠١٠٠١٢٣٤٥٦٧ -> 201001234567
         */
        fun formatForWhatsApp(rawNumber: String, defaultCountryCode: String = "20"): String {
            var digits = ActionExecutor.normalizeDigits(rawNumber).filter { it.isDigit() }
            if (digits.isBlank()) return ""
            if (digits.startsWith("00")) {
                digits = digits.substring(2)
            }
            return when {
                digits.startsWith("20") && digits.length == 12 -> digits
                digits.startsWith("01") && digits.length == 11 -> defaultCountryCode + digits.substring(1)
                digits.startsWith("1") && digits.length == 10 -> defaultCountryCode + digits
                digits.startsWith("0") && defaultCountryCode == "20" && digits.length in 9..11 ->
                    defaultCountryCode + digits.substring(1)
                else -> digits
            }
        }
    }
}
