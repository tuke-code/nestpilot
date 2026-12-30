// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
package org.nestbox.app.pilot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudEndpointCodecTest {
    private class ReversingCipher : SecretCipher {
        override fun encrypt(plaintext: String): String = "enc:" + plaintext.reversed()
        override fun decrypt(ciphertext: String): String? =
            if (ciphertext.startsWith("enc:")) ciphertext.removePrefix("enc:").reversed() else null
    }

    private val cipher = ReversingCipher()

    @Test
    fun roundTripsSeveralProvidersAndStatuses() {
        val endpoints = listOf(
            CloudEndpoint(
                id = "one",
                provider = CloudProvider.QWEN,
                name = "Qwen 主力",
                baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
                apiKey = "sk-qwen-secret",
                modelId = "qwen-plus",
                status = EndpointStatus.CONNECTED,
            ),
            CloudEndpoint(
                id = "two",
                provider = CloudProvider.CUSTOM_ANTHROPIC,
                name = "本地兼容",
                baseUrl = "http://10.0.0.2:8080",
                apiKey = "sk-local-secret",
                modelId = "claude-compatible",
                status = EndpointStatus.SAVED,
            ),
        )
        val encoded = CloudEndpointCodec.encode(endpoints, cipher)
        assertFalse(encoded.contains("sk-qwen-secret"))
        assertFalse(encoded.contains("sk-local-secret"))
        assertEquals(endpoints, CloudEndpointCodec.decode(encoded, cipher))
    }

    @Test
    fun skipsEntriesWhoseKeyCannotBeDecryptedOrProviderIsUnknown() {
        val json = """
            [
              {"id":"good","provider":"openai","name":"OpenAI","baseUrl":"https://api.openai.com/v1",
               "modelId":"gpt-test","status":"CONNECTED","encryptedKey":"${cipher.encrypt("sk-good")}"},
              {"id":"bad-key","provider":"openai","name":"Bad","baseUrl":"https://api.openai.com/v1",
               "modelId":"gpt-test","status":"CONNECTED","encryptedKey":"not-ours"},
              {"id":"bad-provider","provider":"unknown","name":"Bad","baseUrl":"https://x.example/v1",
               "modelId":"m","status":"CONNECTED","encryptedKey":"${cipher.encrypt("sk-bad")}"}
            ]
        """.trimIndent()
        val decoded = CloudEndpointCodec.decode(json, cipher)
        assertEquals(1, decoded.size)
        assertEquals("good", decoded.single().id)
        assertEquals("sk-good", decoded.single().apiKey)
    }

    @Test
    fun builtInProvidersRequireHttpsButCustomAllowsHttp() {
        assertTrue(
            CloudEndpoint(
                "a", CloudProvider.DEEPSEEK, "DeepSeek", "https://api.deepseek.com/v1",
                "sk-key", "deepseek-chat", EndpointStatus.CONNECTED,
            ).isValid(),
        )
        assertFalse(
            CloudEndpoint(
                "a", CloudProvider.DEEPSEEK, "DeepSeek", "http://api.deepseek.com/v1",
                "sk-key", "deepseek-chat", EndpointStatus.CONNECTED,
            ).isValid(),
        )
        assertTrue(
            CloudEndpoint(
                "b", CloudProvider.CUSTOM_OPENAI, "本地", "http://127.0.0.1:11434/v1",
                "sk-key", "qwen", EndpointStatus.SAVED,
            ).isValid(),
        )
        assertFalse(
            CloudEndpoint(
                "c", CloudProvider.OPENAI, "OpenAI", "https://api.openai.com/v1",
                " ", "gpt-test", EndpointStatus.CONNECTED,
            ).isValid(),
        )
    }
}
