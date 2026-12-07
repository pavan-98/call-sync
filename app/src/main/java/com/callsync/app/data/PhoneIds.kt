package com.callsync.app.data

import java.security.MessageDigest
import java.util.UUID

/** Host: the Phone ID written next to every row in the sheet (see [Settings.phoneId]). */
object PhoneIds {
    /** A few early Android versions gave many devices this same id. */
    private const val BROKEN_ANDROID_ID = "9774d56d682e549c"

    private val VALID = Regex("[A-Za-z0-9_-]{2,40}")

    /** The Phone ID for Android's id of this app on this device, hashed so the id itself never reaches the sheet; null if it is unusable. */
    fun fromDevice(androidId: String): String? {
        val id = androidId.trim().lowercase()
        if (id.isEmpty() || id == BROKEN_ANDROID_ID || id.all { it == '0' }) return null
        val hash = MessageDigest.getInstance("SHA-256").digest("call-sync phone:$id".toByteArray(Charsets.UTF_8))
        return "p" + hash.joinToString("") { "%02x".format(it) }.take(9)
    }

    fun random(): String = "p" + UUID.randomUUID().toString().replace("-", "").take(9)

    /** Whether [id] can be used as a Phone ID (copied from the sheet's Phone ID column). */
    fun isValid(id: String): Boolean = VALID.matches(id.trim())
}
