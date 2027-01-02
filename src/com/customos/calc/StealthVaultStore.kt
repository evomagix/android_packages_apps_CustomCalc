/*
 * SPDX-FileCopyrightText: 2026 CustomOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.customos.calc

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

data class VaultNote(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val body: String,
    val updatedAt: Long = System.currentTimeMillis(),
)

data class VaultLink(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val value: String,
    val isSecret: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis(),
)

data class VaultAppShortcut(
    val packageName: String,
    val label: String,
)

data class VaultData(
    val notes: List<VaultNote> = emptyList(),
    val links: List<VaultLink> = emptyList(),
    val apps: List<VaultAppShortcut> = emptyList(),
)

/**
 * Hardware-backed Android Keystore AES-256-GCM encrypted store for the Stealth Vault.
 * Data is persisted atomically in [Context.getFilesDir]/calc_vault.enc and never cached
 * in plaintext across lock boundaries.
 */
class StealthVaultStore(context: Context) {

    private val appContext = context.applicationContext
    private val vaultFile = File(appContext.filesDir, VAULT_FILE_NAME)
    private val tempFile = File(appContext.filesDir, "$VAULT_FILE_NAME.tmp")

    private data class StoredPayload(
        val pinSaltB64: String,
        val pinHashB64: String,
        val data: VaultData,
    )

    fun isPinConfigured(): Boolean {
        if (!vaultFile.exists()) return false
        val payload = readPayload() ?: return false
        return payload.pinSaltB64.isNotEmpty() && payload.pinHashB64.isNotEmpty()
    }

    fun setupPin(pin: String): Boolean {
        if (!isValidPin(pin)) return false
        val existingData = readPayload()?.data ?: VaultData()
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val hash = hashPin(pin, salt)
        return writePayload(
            StoredPayload(
                pinSaltB64 = Base64.encodeToString(salt, Base64.NO_WRAP),
                pinHashB64 = Base64.encodeToString(hash, Base64.NO_WRAP),
                data = existingData,
            )
        )
    }

    fun changePin(newPin: String): Boolean = setupPin(newPin)

    fun verifyPin(candidate: String): Boolean {
        if (!isValidPin(candidate) || !vaultFile.exists()) return false
        val payload = readPayload() ?: return false
        if (payload.pinSaltB64.isEmpty() || payload.pinHashB64.isEmpty()) return false
        val salt = runCatching { Base64.decode(payload.pinSaltB64, Base64.NO_WRAP) }.getOrNull()
            ?: return false
        val expected = runCatching { Base64.decode(payload.pinHashB64, Base64.NO_WRAP) }.getOrNull()
            ?: return false
        val actual = hashPin(candidate, salt)
        return MessageDigest.isEqual(expected, actual)
    }

    fun loadVault(): VaultData = readPayload()?.data ?: VaultData()

    fun saveVault(data: VaultData): Boolean {
        val existing = readPayload() ?: return false
        return writePayload(existing.copy(data = data))
    }

    fun wipeVault() {
        runCatching { vaultFile.delete() }
        runCatching { tempFile.delete() }
    }

    private fun readPayload(): StoredPayload? {
        if (!vaultFile.exists()) return null
        return runCatching {
            val encrypted = vaultFile.readBytes()
            val plain = decrypt(encrypted) ?: return null
            val root = JSONObject(String(plain, Charsets.UTF_8))

            val notes = buildList {
                val arr = root.optJSONArray("notes") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        VaultNote(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            title = o.optString("title", ""),
                            body = o.optString("body", ""),
                            updatedAt = o.optLong("updatedAt", 0L),
                        )
                    )
                }
            }

            val links = buildList {
                val arr = root.optJSONArray("links") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        VaultLink(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            label = o.optString("label", ""),
                            value = o.optString("value", ""),
                            isSecret = o.optBoolean("isSecret", false),
                            updatedAt = o.optLong("updatedAt", 0L),
                        )
                    )
                }
            }

            val apps = buildList {
                val arr = root.optJSONArray("apps") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val pkg = o.optString("packageName", "")
                    if (pkg.isNotEmpty()) {
                        add(
                            VaultAppShortcut(
                                packageName = pkg,
                                label = o.optString("label", pkg),
                            )
                        )
                    }
                }
            }

            StoredPayload(
                pinSaltB64 = root.optString("pinSalt", ""),
                pinHashB64 = root.optString("pinHash", ""),
                data = VaultData(notes = notes, links = links, apps = apps),
            )
        }.getOrNull()
    }

    private fun writePayload(payload: StoredPayload): Boolean = runCatching {
        val root = JSONObject().apply {
            put("pinSalt", payload.pinSaltB64)
            put("pinHash", payload.pinHashB64)
            put(
                "notes",
                JSONArray().apply {
                    payload.data.notes.forEach { n ->
                        put(
                            JSONObject().apply {
                                put("id", n.id)
                                put("title", n.title)
                                put("body", n.body)
                                put("updatedAt", n.updatedAt)
                            }
                        )
                    }
                }
            )
            put(
                "links",
                JSONArray().apply {
                    payload.data.links.forEach { l ->
                        put(
                            JSONObject().apply {
                                put("id", l.id)
                                put("label", l.label)
                                put("value", l.value)
                                put("isSecret", l.isSecret)
                                put("updatedAt", l.updatedAt)
                            }
                        )
                    }
                }
            )
            put(
                "apps",
                JSONArray().apply {
                    payload.data.apps.forEach { a ->
                        put(
                            JSONObject().apply {
                                put("packageName", a.packageName)
                                put("label", a.label)
                            }
                        )
                    }
                }
            )
        }

        val encrypted = encrypt(root.toString().toByteArray(Charsets.UTF_8))
        tempFile.writeBytes(encrypted)
        if (!tempFile.renameTo(vaultFile)) {
            vaultFile.writeBytes(encrypted)
            tempFile.delete()
        }
        true
    }.getOrDefault(false)

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun encrypt(plainBytes: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plainBytes)
        val out = ByteArray(2 + iv.size + ciphertext.size)
        out[0] = FORMAT_VERSION.toByte()
        out[1] = iv.size.toByte()
        System.arraycopy(iv, 0, out, 2, iv.size)
        System.arraycopy(ciphertext, 0, out, 2 + iv.size, ciphertext.size)
        return out
    }

    private fun decrypt(blob: ByteArray): ByteArray? {
        if (blob.size < 3) return null
        val version = blob[0].toInt() and 0xFF
        if (version != FORMAT_VERSION) return null
        val ivLen = blob[1].toInt() and 0xFF
        if (ivLen <= 0 || blob.size <= 2 + ivLen) return null
        val iv = blob.copyOfRange(2, 2 + ivLen)
        val ciphertext = blob.copyOfRange(2 + ivLen, blob.size)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    private fun hashPin(pin: String, salt: ByteArray): ByteArray = runCatching {
        val spec = PBEKeySpec(pin.toCharArray(), salt, PBKDF2_ITERATIONS, 256)
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }.getOrElse {
        val md = MessageDigest.getInstance("SHA-256")
        var digest = md.digest(salt + pin.toByteArray(Charsets.UTF_8))
        repeat(10_000) {
            md.reset()
            digest = md.digest(digest + salt)
        }
        digest
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "customos_calc_stealth_vault_v1"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val VAULT_FILE_NAME = "calc_vault.enc"
        private const val FORMAT_VERSION = 1
        private const val GCM_TAG_BITS = 128
        private const val SALT_BYTES = 16
        private const val PBKDF2_ITERATIONS = 65_536

        const val DEFAULT_SETUP_CODE = "0000"
        const val MIN_PIN_LENGTH = 4
        const val MAX_PIN_LENGTH = 8

        fun isValidPin(pin: String): Boolean =
            pin.length in MIN_PIN_LENGTH..MAX_PIN_LENGTH && pin.all { it.isDigit() }
    }
}
