package com.pro.book.utils

import android.util.Log
import com.pro.book.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Minimal client to call Google Gemini generateContent API using HttpURLConnection
 * to avoid adding extra dependencies. Designed to work similarly to the user's
 * provided PHP logic: send systemInstruction, short history (last N messages),
 * and current user message.
 */
object GeminiApi {

    data class Part(val text: String)
    data class Message(val role: String, val parts: List<Part>)

    private const val TAG = "GeminiApi"
    private const val MODEL = "gemini-2.0-flash"

    /**
     * Calls Gemini with the given system instruction, message history, and returns the text.
     * Returns null if any error occurs.
     */
    fun generateContent(
        systemInstruction: String,
        contents: List<Message>
    ): String? {
        val apiKey = BuildConfig.GEMINI_API_KEY
        if (apiKey.isBlank()) {
            Log.e(TAG, "GEMINI_API_KEY is empty. Please set GOOGLE_GEMINI_API_KEY or gradle.properties GEMINI_API_KEY.")
            return "ERROR: GEMINI_API_KEY is empty"
        }

        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent?key=$apiKey"

        val payload = buildPayload(systemInstruction, contents)

        return try {
            var attempt = 0
            var lastError: String? = null
            while (attempt < 3) {
                attempt++
                val url = URL(endpoint)
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    doOutput = true
                    connectTimeout = 20000
                    readTimeout = 20000
                }

                val bodyBytes = payload.toString().toByteArray(Charsets.UTF_8)
                conn.outputStream.use { os: OutputStream -> os.write(bodyBytes) }

                val responseCode = conn.responseCode
                val responseText = if (responseCode in 200..299) {
                    conn.inputStream.bufferedReader().use(BufferedReader::readText)
                } else {
                    conn.errorStream?.bufferedReader()?.use(BufferedReader::readText)
                }

                if (responseCode in 200..299) {
                    val json = JSONObject(responseText)
                    val candidates = json.optJSONArray("candidates") ?: return null
                    if (candidates.length() == 0) return null
                    val content = candidates.getJSONObject(0).optJSONObject("content") ?: return null
                    val parts = content.optJSONArray("parts") ?: return null
                    if (parts.length() == 0) return null
                    return parts.getJSONObject(0).optString("text", null)
                } else {
                    lastError = "ERROR: HTTP ${'$'}responseCode"
                    Log.w(TAG, "Gemini attempt ${'$'}attempt failed: ${'$'}lastError - ${'$'}responseText")
                    if (responseCode in 500..599) {
                        Thread.sleep((attempt * 500).toLong())
                        continue
                    } else {
                        return lastError
                    }
                }
            }
            lastError
        } catch (e: Exception) {
            Log.e(TAG, "Gemini call failed", e)
            "ERROR: ${'$'}{e.message}"
        }
    }

    private fun buildPayload(systemInstruction: String, contents: List<Message>): JSONObject {
        val sys = JSONObject().apply {
            put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
        }

        val arr = JSONArray()
        contents.forEach { msg ->
            val partArr = JSONArray()
            msg.parts.forEach { p -> partArr.put(JSONObject().put("text", p.text)) }
            arr.put(JSONObject().apply {
                put("role", msg.role)
                put("parts", partArr)
            })
        }

        return JSONObject().apply {
            put("systemInstruction", sys)
            put("contents", arr)
        }
    }
}


