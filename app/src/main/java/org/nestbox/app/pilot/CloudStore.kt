// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
//
// Cloud endpoint metadata is stored in app-private preferences. API keys are
// encrypted with an AES-256-GCM key that lives in Android Keystore and never
// leaves the device; plaintext keys are only held in memory for requests.
package org.nestbox.app.pilot

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface SecretCipher {
    fun encrypt(plaintext: String): String
    fun decrypt(ciphertext: String): String?
}

class AndroidKeystoreSecretCipher : SecretCipher {
    private val lock = Any()

    private fun key(): SecretKey = synchronized(lock) {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return@synchronized existing.secretKey
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        generator.generateKey()
    }

    override fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(iv) + "." + Base64.getEncoder().encodeToString(encrypted)
    }

    override fun decrypt(ciphertext: String): String? {
        return try {
            val parts = ciphertext.split('.', limit = 2)
            if (parts.size != 2) return null
            val iv = Base64.getDecoder().decode(parts[0])
            val encrypted = Base64.getDecoder().decode(parts[1])
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    private companion object {
        const val ALIAS = "nestpilot-cloud-api-keys-v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

/**
 * Serialises endpoint records. The API key goes through [SecretCipher]; all
 * other fields are ordinary JSON. A missing/invalid encrypted key causes that
 * endpoint to be skipped rather than resurrected with a broken credential.
 */
object CloudEndpointCodec {
    fun encode(endpoints: List<CloudEndpoint>, cipher: SecretCipher): String {
        val array = JSONArray()
        for (endpoint in endpoints) {
            val item = JSONObject()
            item.put("id", endpoint.id)
            item.put("provider", endpoint.provider.id)
            item.put("name", endpoint.name)
            item.put("baseUrl", endpoint.baseUrl)
            item.put("modelId", endpoint.modelId)
            item.put("status", endpoint.status.name)
            item.put("encryptedKey", cipher.encrypt(endpoint.apiKey))
            array.put(item)
        }
        return array.toString()
    }

    fun decode(raw: String, cipher: SecretCipher): List<CloudEndpoint> {
        if (raw.isBlank()) return emptyList()
        val array = JSONArray(raw)
        val result = ArrayList<CloudEndpoint>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val provider = CloudProvider.byId(item.optString("provider")) ?: continue
            val id = item.optString("id")
            val name = item.optString("name")
            val baseUrl = normalizeCloudBaseUrl(item.optString("baseUrl"))
            val modelId = item.optString("modelId").trim()
            val key = cipher.decrypt(item.optString("encryptedKey")) ?: continue
            if (id.isBlank() || name.isBlank() || baseUrl.isBlank() || modelId.isBlank() || key.isBlank()) {
                continue
            }
            val status = runCatching { EndpointStatus.valueOf(item.optString("status")) }
                .getOrDefault(EndpointStatus.SAVED)
            val endpoint = CloudEndpoint(
                id = id,
                provider = provider,
                name = name,
                baseUrl = baseUrl,
                apiKey = key,
                modelId = modelId,
                status = status,
            )
            if (!endpoint.isValid()) continue
            result += endpoint
        }
        return result
    }
}

class CloudEndpointStore(
    context: Context,
    private val cipher: SecretCipher = AndroidKeystoreSecretCipher(),
) {
    private val prefs = context.applicationContext
        .getSharedPreferences("pilot_cloud_endpoints", Context.MODE_PRIVATE)

    fun load(): List<CloudEndpoint> {
        val raw = prefs.getString(KEY_ENDPOINTS, null) ?: return emptyList()
        return try {
            CloudEndpointCodec.decode(raw, cipher)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(endpoints: List<CloudEndpoint>): Boolean {
        return try {
            prefs.edit().putString(KEY_ENDPOINTS, CloudEndpointCodec.encode(endpoints, cipher)).apply()
            true
        } catch (_: Exception) {
            false
        }
    }

    private companion object {
        const val KEY_ENDPOINTS = "endpoints_json"
    }
}
