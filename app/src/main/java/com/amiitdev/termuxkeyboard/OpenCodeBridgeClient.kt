package com.amiitdev.termuxkeyboard

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Thin client for the phone-local OpenCode Bridge already used by AmiAI.
 * Same wire format: POST <baseUrl>/chat/completions with Authorization: Bearer
 * <BRIDGE_TOKEN>. No new AI provider, no new dependency.
 */
object OpenCodeBridgeClient {

    class BridgeException(message: String) : IOException(message)

    /** Verifies URL + token without spending a model request. */
    fun check(baseUrl: String, token: String): String {
        val base = baseUrl.trim().trimEnd('/')
        if (base.isEmpty()) throw BridgeException("Bridge URL is empty")
        if (token.trim().isEmpty()) throw BridgeException("Paste BRIDGE_TOKEN first")
        val connection = URL("$base/models").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 6_000
            connection.readTimeout = 10_000
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Authorization", "Bearer ${token.trim()}")
            val code = connection.responseCode
            val raw = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val msg = try {
                    JSONObject(raw).optJSONObject("error")?.optString("message", raw)
                } catch (_: Exception) {
                    raw
                }
                throw BridgeException("HTTP $code: ${msg?.take(160).orEmpty()}")
            }
            val count = JSONObject(raw).optJSONArray("data")?.length()
            return if (count == null) {
                "OK — bridge reachable (HTTP $code)"
            } else {
                "OK — bridge reachable, $count models available"
            }
        } finally {
            try {
                connection.disconnect()
            } catch (_: Exception) {
            }
        }
    }

    fun generate(
        baseUrl: String,
        token: String,
        model: String,
        system: String,
        user: String,
        conversationId: String,
        timeoutMs: Int = AiReplySettings.TIMEOUT_MS
    ): String {
        val base = baseUrl.trim().trimEnd('/')
        if (base.isEmpty()) throw BridgeException("Bridge URL is empty")
        if (token.trim().isEmpty()) throw BridgeException("Bridge token is not set")
        if (model.trim().isEmpty()) throw BridgeException("Model is not set")

        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", system))
            .put(JSONObject().put("role", "user").put("content", user))
        val body = JSONObject()
            .put("model", model.trim())
            .put("messages", messages)
            .put("temperature", 0.7)
            .put("stream", false)
            // The bridge reuses its OpenCode session for this id, so repeated
            // replies in one conversation stay continuous without replaying
            // a fake transcript.
            .put("conversation_id", conversationId)

        val connection = URL("$base/chat/completions").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 6_000
            connection.readTimeout = timeoutMs
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Authorization", "Bearer ${token.trim()}")
            connection.doOutput = true
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

            val code = connection.responseCode
            val raw = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val msg = try {
                    JSONObject(raw).optJSONObject("error")?.optString("message", raw)
                } catch (_: Exception) {
                    raw
                }
                throw BridgeException("Bridge ${code}: ${msg?.take(240).orEmpty()}")
            }
            val json = JSONObject(raw)
            val content = json.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content", "")
                .orEmpty()
            if (content.isBlank()) throw BridgeException("Bridge returned an empty reply")
            return content.trim()
        } finally {
            try {
                connection.disconnect()
            } catch (_: Exception) {
            }
        }
    }
}
