package com.example.automation

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

data class ContactMatch(
    val displayName: String,
    val phoneNumber: String
)

sealed class CallPrepResult {
    data class DialerOpened(val label: String, val phoneNumber: String) : CallPrepResult()
    data class MultipleMatches(val matches: List<ContactMatch>) : CallPrepResult()
    data class PermissionNeeded(val query: String) : CallPrepResult()
    data class NotFound(val query: String) : CallPrepResult()
}

/**
 * Resolves contacts safely when READ_CONTACTS is granted and prepares calls strictly via
 * Intent.ACTION_DIAL so the user always sees and confirms the recipient before placing a call.
 */
object ContactResolver {

    fun hasContactsPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    fun looksLikePhoneNumber(input: String): Boolean {
        val cleaned = input.replace(Regex("""[\s\-().+]"""), "")
        return cleaned.length >= 6 && cleaned.all { it.isDigit() }
    }

    fun prepareCall(context: Context, rawQuery: String): CallPrepResult {
        val query = rawQuery.trim()
        if (query.isEmpty()) return CallPrepResult.NotFound(query)

        if (looksLikePhoneNumber(query)) {
            val number = query.filter { it.isDigit() || it == '+' }
            openDialer(context, number)
            return CallPrepResult.DialerOpened(number, number)
        }

        if (!hasContactsPermission(context)) {
            openDialer(context, "")
            return CallPrepResult.PermissionNeeded(query)
        }

        val matches = lookupContacts(context, query)
        return when {
            matches.isEmpty() -> CallPrepResult.NotFound(query)
            matches.size == 1 -> {
                val m = matches.first()
                openDialer(context, m.phoneNumber)
                CallPrepResult.DialerOpened(m.displayName, m.phoneNumber)
            }
            else -> {
                val exact = matches.filter { it.displayName.equals(query, ignoreCase = true) }
                if (exact.size == 1) {
                    val m = exact.first()
                    openDialer(context, m.phoneNumber)
                    CallPrepResult.DialerOpened(m.displayName, m.phoneNumber)
                } else {
                    CallPrepResult.MultipleMatches(matches.take(5))
                }
            }
        }
    }

    private fun lookupContacts(context: Context, query: String): List<ContactMatch> {
        val results = mutableListOf<ContactMatch>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        val args = arrayOf("%$query%")
        val seenNumbers = mutableSetOf<String>()

        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                selection,
                args,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext() && results.size < 10) {
                    val name = cursor.getString(nameIdx)?.trim().orEmpty()
                    val num = cursor.getString(numIdx)?.trim().orEmpty()
                    val normalized = num.filter { it.isDigit() || it == '+' }
                    if (name.isNotBlank() && normalized.isNotBlank() && seenNumbers.add(normalized)) {
                        results.add(ContactMatch(name, num))
                    }
                }
            }
        }
        return results
    }

    private fun openDialer(context: Context, number: String) {
        val intent = if (number.isNotBlank()) {
            Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))
        } else {
            Intent(Intent.ACTION_DIAL)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }
}
