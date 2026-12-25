package com.adialer.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import android.webkit.JavascriptInterface
import android.widget.Toast
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class AndroidBridge(private val context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("ADialerPrefs", Context.MODE_PRIVATE)

    @JavascriptInterface
    fun makeCall(number: String) {
        val cleanNumber = number.replace(" ", "").replace("-", "")
        val intent = Intent(Intent.ACTION_CALL).apply {
            data = Uri.parse("tel:$cleanNumber")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        if (hasPermission(Manifest.permission.CALL_PHONE)) {
            context.startActivity(intent)
        }
    }

    @SuppressLint("MissingPermission") // guarded by hasPermission(READ_PHONE_STATE) below
    @JavascriptInterface
    fun makeCallWithSim(number: String, simSlot: Int) {
        val cleanNumber = number.replace(" ", "").replace("-", "")
        val extras = Bundle()
        extras.putInt("com.android.phone.extra.slot", simSlot)
        val intent = Intent(Intent.ACTION_CALL).apply {
            data = Uri.parse("tel:$cleanNumber")
            putExtras(extras)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        if (hasPermission(Manifest.permission.READ_PHONE_STATE)) {
            val subscriptionManager =
                context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager
            val activeSubscriptionInfoList = subscriptionManager.activeSubscriptionInfoList
            val subscriptionInfo = activeSubscriptionInfoList?.find { it.simSlotIndex == simSlot }
            if (subscriptionInfo != null) {
                intent.putExtra("subscription", subscriptionInfo.subscriptionId)
            }
        }
        if (hasPermission(Manifest.permission.CALL_PHONE)) {
            context.startActivity(intent)
        }
    }

    @JavascriptInterface
    fun openWhatsApp(number: String) {
        var clean = number.replace(" ", "").replace("-", "").replace("+", "")
        if (clean.startsWith("0")) {
            clean = "91" + clean.substring(1)
        }
        if (!clean.startsWith("91")) {
            clean = "91$clean"
        }
        val uri = Uri.parse("https://wa.me/$clean")
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(context, "WhatsApp not installed", Toast.LENGTH_SHORT).show()
        }
    }

    @JavascriptInterface
    fun getContacts(): String {
        val contacts = JSONArray()
        if (!hasPermission(Manifest.permission.READ_CONTACTS)) return contacts.toString()
        val contentResolver = context.contentResolver
        val cursor = contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            ),
            null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC LIMIT 200"
        )
        cursor?.use {
            while (it.moveToNext()) {
                val name = it.getString(0) ?: "Unknown"
                val number = it.getString(1) ?: ""
                val contact = JSONObject()
                contact.put("name", name)
                contact.put("number", number)
                contact.put("initials", name.take(1).uppercase())
                contacts.put(contact)
            }
        }
        return contacts.toString()
    }

    @JavascriptInterface
    fun getCallHistory(): String {
        return try {
            val calls = mutableListOf<Map<String, String>>()
            val thirtyDaysAgo = System.currentTimeMillis() - (30L * 24 * 60 * 60 * 1000)
            val projection = arrayOf(
                CallLog.Calls.CACHED_NAME,
                CallLog.Calls.NUMBER,
                CallLog.Calls.TYPE,
                CallLog.Calls.DATE,
                CallLog.Calls.DURATION
            )
            val cursor = context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                "${CallLog.Calls.DATE} > ?",
                arrayOf(thirtyDaysAgo.toString()),
                "${CallLog.Calls.DATE} DESC"
            )
            cursor?.use {
                val nameIdx = it.getColumnIndex(CallLog.Calls.CACHED_NAME)
                val numIdx = it.getColumnIndex(CallLog.Calls.NUMBER)
                val typeIdx = it.getColumnIndex(CallLog.Calls.TYPE)
                val dateIdx = it.getColumnIndex(CallLog.Calls.DATE)
                val durIdx = it.getColumnIndex(CallLog.Calls.DURATION)
                while (it.moveToNext() && calls.size < 100) {
                    val type = when (it.getInt(typeIdx)) {
                        CallLog.Calls.INCOMING_TYPE -> "incoming"
                        CallLog.Calls.OUTGOING_TYPE -> "outgoing"
                        CallLog.Calls.MISSED_TYPE -> "missed"
                        else -> "incoming"
                    }
                    val dateMs = it.getLong(dateIdx)
                    val sdf = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
                    val durSec = it.getLong(durIdx)
                    val durStr = if (durSec > 0) {
                        val m = durSec / 60
                        val s = durSec % 60
                        if (m > 0) "${m}m ${s}s" else "${s}s"
                    } else ""
                    val name = it.getString(nameIdx)?.takeIf { n -> n.isNotBlank() }
                        ?: it.getString(numIdx) ?: "Unknown"
                    calls.add(mapOf(
                        "name" to name,
                        "number" to (it.getString(numIdx) ?: ""),
                        "type" to type,
                        "date" to sdf.format(Date(dateMs)),
                        "duration" to durStr
                    ))
                }
            }
            JSONArray(calls.map { JSONObject(it) }).toString()
        } catch (e: Exception) {
            "[]"
        }
    }

    @JavascriptInterface
    fun getCallStats(monthOffset: Int = 0): String {
        return try {
            val cal = Calendar.getInstance()
            cal.set(Calendar.DAY_OF_MONTH, 1)
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            cal.add(Calendar.MONTH, monthOffset)
            val monthStart = cal.timeInMillis
            cal.add(Calendar.MONTH, 1)
            val monthEnd = cal.timeInMillis

            val projection = arrayOf(
                CallLog.Calls.CACHED_NAME,
                CallLog.Calls.NUMBER,
                CallLog.Calls.TYPE,
                CallLog.Calls.DATE,
                CallLog.Calls.DURATION
            )
            val cursor = context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                "${CallLog.Calls.DATE} >= ? AND ${CallLog.Calls.DATE} < ?",
                arrayOf(monthStart.toString(), monthEnd.toString()),
                "${CallLog.Calls.DATE} DESC"
            )
            var total = 0
            var missed = 0
            var incoming = 0
            var outgoing = 0
            var totalTalkSeconds = 0L
            val contactCount = mutableMapOf<String, Int>()
            val contactDuration = mutableMapOf<String, Long>()
            val contactNames = mutableMapOf<String, String>()
            cursor?.use {
                val nameIdx = it.getColumnIndex(CallLog.Calls.CACHED_NAME)
                val numIdx = it.getColumnIndex(CallLog.Calls.NUMBER)
                val typeIdx = it.getColumnIndex(CallLog.Calls.TYPE)
                val durIdx = it.getColumnIndex(CallLog.Calls.DURATION)
                while (it.moveToNext()) {
                    total++
                    val type = it.getInt(typeIdx)
                    val dur = it.getLong(durIdx)
                    val num = it.getString(numIdx) ?: ""
                    val name = it.getString(nameIdx)?.takeIf { n -> n.isNotBlank() } ?: num
                    when (type) {
                        CallLog.Calls.INCOMING_TYPE -> incoming++
                        CallLog.Calls.OUTGOING_TYPE -> outgoing++
                        CallLog.Calls.MISSED_TYPE -> missed++
                    }
                    if (dur > 0) {
                        totalTalkSeconds += dur
                    }
                    if (num.isNotBlank()) {
                        contactCount[num] = (contactCount[num] ?: 0) + 1
                        contactDuration[num] = (contactDuration[num] ?: 0L) + dur
                        contactNames[num] = name
                    }
                }
            }

            val mostCalled = contactCount.entries
                .sortedByDescending { it.value }
                .take(5)
            val longest = contactDuration.entries
                .sortedByDescending { it.value }
                .take(5)

            val contacts = JSONArray()
            mostCalled.forEach { entry ->
                val dur = contactDuration[entry.key] ?: 0L
                val count = entry.value
                val avgSeconds = if (count > 0) dur / count else 0L
                contacts.put(JSONObject().apply {
                    put("name", contactNames[entry.key] ?: entry.key)
                    put("number", entry.key)
                    put("count", count)
                    put("totalDuration", dur)
                    put("avgDuration", formatDuration(avgSeconds))
                })
            }

            val longestJson = JSONArray()
            longest.forEach { entry ->
                longestJson.put(JSONObject().apply {
                    put("name", contactNames[entry.key] ?: entry.key)
                    put("number", entry.key)
                    put("duration", formatDuration(entry.value))
                    put("totalDuration", entry.value)
                })
            }

            val result = JSONObject().apply {
                put("totalCalls", total)
                put("missedCalls", missed)
                put("avgDuration", formatDuration(if (total > 0) totalTalkSeconds / total else 0L))
                put("totalTalkSeconds", totalTalkSeconds)
                put("totalTalkTime", formatDuration(totalTalkSeconds))
                put("spamBlocked", prefs.getInt("spam_blocked_count", 0))
                put("monthSpam", spamBlockedInRange(monthStart, monthEnd))
                put("breakdown", JSONObject().apply {
                    put("incoming", incoming)
                    put("outgoing", outgoing)
                    put("missed", missed)
                })
                put("mostCalled", JSONObject().apply {
                    put("name", contactNames[mostCalled.firstOrNull()?.key] ?: "")
                    put("number", mostCalled.firstOrNull()?.key ?: "")
                    put("count", mostCalled.firstOrNull()?.value ?: 0)
                })
                put("contacts", contacts)
                put("longest", longestJson)
            }
            result.toString()
        } catch (e: Exception) {
            "{\"totalCalls\":0,\"missedCalls\":0,\"monthSpam\":0,\"totalTalkSeconds\":0}"
        }
    }

    private fun formatDuration(seconds: Long): String {
        if (seconds <= 0) return "0s"
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return when {
            h > 0 -> "${h}h ${m}m"
            m > 0 -> "${m}m ${s}s"
            else -> "${s}s"
        }
    }

    /** Counts spam-logged entries (blocked calls) within the given range. */
    private fun spamBlockedInRange(start: Long, end: Long): Int {
        return try {
            val spamLog = prefs.getString("spam_log", "[]") ?: "[]"
            val array = JSONArray(spamLog)
            var count = 0
            for (i in 0 until array.length()) {
                val ts = array.optJSONObject(i)?.optLong("timestamp", 0L) ?: 0L
                if (ts >= start && ts < end) count++
            }
            count
        } catch (e: Exception) {
            0
        }
    }

    @JavascriptInterface
    fun sendSMS(number: String, message: String) {
        try {
            val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                context.getSystemService(SmsManager::class.java)
            } else {
                SmsManager.getDefault()
            }
            smsManager.sendTextMessage(number, null, message, null, null)
            Toast.makeText(context, "SMS Sent", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(context, "SMS Failed: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    @JavascriptInterface
    fun saveContact(name: String, number: String) {
        val intent = Intent(ContactsContract.Intents.Insert.ACTION).apply {
            type = ContactsContract.RawContacts.CONTENT_TYPE
            putExtra(ContactsContract.Intents.Insert.NAME, name)
            putExtra(ContactsContract.Intents.Insert.PHONE, number)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(context, "No contacts app found", Toast.LENGTH_SHORT).show()
        }
    }

    /** Opens the system contact editor for a number (insert-or-edit). */
    @JavascriptInterface
    fun editContact(number: String) {
        try {
            val intent = Intent(Intent.ACTION_INSERT_OR_EDIT).apply {
                type = ContactsContract.RawContacts.CONTENT_ITEM_TYPE
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            intent.putExtra(ContactsContract.Intents.Insert.PHONE, number)
            context.startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(context, "No contacts app found", Toast.LENGTH_SHORT).show()
        }
    }

    // ===== Spam / blocking =====

    @JavascriptInterface
    fun isSpamNumber(number: String): Boolean {
        val clean = normalize(number)
        val blockedNumbers = getBlockedNumbersList()
        if (blockedNumbers.any { clean == normalize(it) || clean.startsWith(normalize(it)) }) return true
        val prefixes = loadSpamPrefixes()
        return prefixes.any { clean.startsWith(it) }
    }

    /**
     * Whether an incoming call should be rejected. Spam check first, then
     * the user's "block unknown numbers" toggle.
     */
    @JavascriptInterface
    fun shouldRejectIncoming(number: String): Boolean {
        if (isSpamNumber(number)) return true
        if (prefs.getBoolean("block_unknown", false) && !isKnownContact(number)) return true
        return false
    }

    private fun isKnownContact(number: String): Boolean {
        val clean = normalizeForLookup(number)
        if (clean.isBlank()) return false
        // Without READ_CONTACTS we can't evaluate "unknown" — treat as known.
        if (!hasPermission(Manifest.permission.READ_CONTACTS)) return true
        return try {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(clean)
            )
            val cursor = context.contentResolver.query(
                uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null
            )
            cursor?.use { it.moveToFirst() } ?: false
        } catch (e: Exception) {
            false
        }
    }

    @JavascriptInterface
    fun getBlockedNumbers(): String {
        return JSONArray(getBlockedNumbersList()).toString()
    }

    private fun getBlockedNumbersList(): List<String> {
        val json = prefs.getString("blocked_numbers", "[]") ?: "[]"
        val array = JSONArray(json)
        val list = mutableListOf<String>()
        for (i in 0 until array.length()) {
            list.add(array.optString(i))
        }
        return list
    }

    @JavascriptInterface
    fun addBlockedNumber(number: String) {
        val list = getBlockedNumbersList().toMutableList()
        if (!list.contains(number)) {
            list.add(number)
            prefs.edit().putString("blocked_numbers", JSONArray(list).toString()).apply()
        }
    }

    @JavascriptInterface
    fun removeBlockedNumber(number: String) {
        val list = getBlockedNumbersList().toMutableList()
        if (list.contains(number)) {
            list.remove(number)
            prefs.edit().putString("blocked_numbers", JSONArray(list).toString()).apply()
        }
    }

    @JavascriptInterface
    fun getBlockUnknown(): Boolean = prefs.getBoolean("block_unknown", false)

    @JavascriptInterface
    fun saveBlockUnknown(enabled: Boolean) {
        prefs.edit().putBoolean("block_unknown", enabled).apply()
    }

    // ---- Spam prefix list (bundled + cached online refresh) ----

    private fun normalize(number: String): String =
        number.replace(" ", "").replace("-", "").replace("(", "").replace(")", "")

    private fun normalizeForLookup(number: String): String =
        normalize(number).replace("+", "")

    private fun loadSpamPrefixes(): List<String> {
        val set = LinkedHashSet<String>()
        getBundledSpamPrefixes().forEach { set.add(it) }
        val online = prefs.getString("online_spam_list", "") ?: ""
        if (online.isNotBlank()) {
            try {
                val array = JSONArray(online)
                for (i in 0 until array.length()) {
                    val value = array.optJSONObject(i)?.optString("value", "")
                    if (!value.isNullOrBlank()) set.add(normalize(value))
                }
            } catch (e: Exception) {
            }
        }
        return set.toList()
    }

    /**
     * Narrow built-in prefixes only. No country-code-level entries —
     * those block legitimate calls and flag the app with scanners.
     */
    private fun getBundledSpamPrefixes(): List<String> {
        val result = mutableListOf<String>()
        try {
            val stream: InputStream = context.assets.open("spam_numbers.json")
            val text = stream.bufferedReader().use { it.readText() }
            val array = JSONArray(text)
            for (i in 0 until array.length()) {
                val value = array.optJSONObject(i)?.optString("value", "")
                if (!value.isNullOrBlank()) result.add(normalize(value))
            }
        } catch (e: Exception) {
            result.addAll(
                listOf("140", "1800", "000000", "0000", "1600", "+91140", "+911800")
            )
        }
        return result.distinct()
    }

    @JavascriptInterface
    fun refreshSpamListFromOnline() {
        Thread {
            try {
                val url = URL(SPAM_LIST_URL)
                val conn = url.openConnection() as HttpURLConnection
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                val array = JSONArray(text)
                prefs.edit()
                    .putString("online_spam_list", array.toString())
                    .putLong("online_spam_list_timestamp", System.currentTimeMillis())
                    .apply()
                Toast.makeText(context, "Spam list updated", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Spam list refresh failed", Toast.LENGTH_SHORT).show()
            }
        }.start()
    }

    // ---- Permissions (contextual, from JS) ----

    /**
     * @SuppressLint lets lint treat this helper as a real permission check,
     * so guarded call sites are not flagged [MissingPermission].
     */
    @SuppressLint("MissingPermission")
    @JavascriptInterface
    fun hasPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    /** Requests a single runtime permission; JS is notified via window.androidPermissionResult. */
    @JavascriptInterface
    fun requestPermission(permission: String) {
        val activity = context as? MainActivity ?: return
        activity.requestPermission(permission)
    }

    @JavascriptInterface
    fun getPermissionsStatus(): String {
        val list = JSONArray()
        val perms = listOf(
            Manifest.permission.READ_PHONE_STATE to "Phone state",
            Manifest.permission.READ_CALL_LOG to "Call log",
            Manifest.permission.CALL_PHONE to "Make calls",
            Manifest.permission.READ_CONTACTS to "Contacts",
            Manifest.permission.SEND_SMS to "Send SMS",
            Manifest.permission.ANSWER_PHONE_CALLS to "Reject spam",
            Manifest.permission.POST_NOTIFICATIONS to "Notifications"
        )
        for ((p, label) in perms) {
            list.put(JSONObject().apply {
                put("label", label)
                put("permission", p)
                put("granted", hasPermission(p))
            })
        }
        return list.toString()
    }

    // ---- Auto-reply settings ----

    @JavascriptInterface
    fun getAutoReplySettings(): String {
        val enabled = prefs.getBoolean("auto_sms_enabled", true)
        val message = prefs.getString("auto_sms_message", "") ?: ""
        return JSONObject().apply {
            put("enabled", enabled)
            put("message", message)
        }.toString()
    }

    @JavascriptInterface
    fun saveAutoReplySettings(enabled: Boolean, message: String) {
        prefs.edit()
            .putBoolean("auto_sms_enabled", enabled)
            .putString("auto_sms_message", message)
            .apply()
    }

    @JavascriptInterface
    fun getContactNote(number: String): String {
        return prefs.getString("note_$number", "") ?: ""
    }

    @JavascriptInterface
    fun saveContactNote(number: String, note: String) {
        prefs.edit().putString("note_$number", note).apply()
    }

    // ---- Call reminders (non-exact — safe on Android 12+) ----

    @JavascriptInterface
    fun setCallReminder(number: String, name: String, timeMillis: Long) {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra("number", number)
            putExtra("name", name)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            number.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        // Deliberately non-exact — fires within ~minutes of the target time,
        // requires no restricted permission, works on every Android version.
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, timeMillis, pendingIntent)
        persistReminder(number, name, timeMillis)
    }

    // ---- Reminder persistence (survives reboot via BootReceiver) ----

    fun persistReminder(number: String, name: String, timeMillis: Long) {
        val json = prefs.getString("reminders", "[]") ?: "[]"
        val array = JSONArray(json)
        val obj = JSONObject()
        obj.put("number", number)
        obj.put("name", name)
        obj.put("timeMillis", timeMillis)
        array.put(obj)
        prefs.edit().putString("reminders", array.toString()).apply()
    }

    fun removeReminder(number: String) {
        val json = prefs.getString("reminders", "[]") ?: "[]"
        val array = JSONArray(json)
        val newArray = JSONArray()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i)
            if (obj == null || obj.optString("number") != number) {
                newArray.put(obj)
            }
        }
        prefs.edit().putString("reminders", newArray.toString()).apply()
    }

    // ---- Misc ----

    @SuppressLint("MissingPermission") // guarded by hasPermission(READ_PHONE_STATE) below
    @JavascriptInterface
    fun getSimCards(): String {
        val simList = JSONArray()
        if (hasPermission(Manifest.permission.READ_PHONE_STATE)) {
            val subscriptionManager =
                context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager
            val activeSubscriptionInfoList = subscriptionManager.activeSubscriptionInfoList
            activeSubscriptionInfoList?.forEach { info ->
                val sim = JSONObject()
                sim.put("slotIndex", info.simSlotIndex)
                sim.put("displayName", info.displayName)
                sim.put("number", info.number)
                simList.put(sim)
            }
        }
        return simList.toString()
    }

    @JavascriptInterface
    fun getAppVersion(): String {
        return try {
            val label = context.applicationInfo.loadLabel(context.packageManager).toString()
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            JSONObject().apply {
                put("name", label)
                put("versionName", info.versionName ?: "1.0")
                val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    info.longVersionCode
                } else {
                    @Suppress("DEPRECATION")
                    info.versionCode.toLong()
                }
                put("versionCode", versionCode)
            }.toString()
        } catch (e: Exception) {
            "{\"name\":\"ADialer\",\"versionName\":\"1.0\",\"versionCode\":1}"
        }
    }

    // ---- Default dialer ----

    @JavascriptInterface
    fun isDefaultDialer(): Boolean {
        val tm = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
        return tm.defaultDialerPackage == context.packageName
    }

    /** Opens the system prompt that makes ADialer the default phone app. */
    @JavascriptInterface
    fun requestDefaultDialer() {
        val activity = context as? MainActivity ?: return
        activity.runOnUiThread { activity.requestDefaultDialer() }
    }

    /** Records a rejected spam call (used by the in-call service). */
    fun recordSpamBlocked(number: String) {
        val log = JSONArray(prefs.getString("spam_log", "[]") ?: "[]")
        log.put(JSONObject().apply {
            put("number", number)
            put("timestamp", System.currentTimeMillis())
            put("type", "spam")
        })
        prefs.edit()
            .putString("spam_log", log.toString())
            .putInt("spam_blocked_count", prefs.getInt("spam_blocked_count", 0) + 1)
            .apply()
    }

    @JavascriptInterface
    fun requestPermissions() {
        val activity = context as? MainActivity ?: return
        activity.requestCorePermissions()
    }

    companion object {
        // Point this at your own hosted JSON list of spam numbers
        // ([{ "value": "140", "match": "prefix", "label": "TRAI" }]) to
        // enable the in-app "Refresh Spam List Online" button.
        private const val SPAM_LIST_URL = "https://your-host.example/spam_numbers.json"
    }
}