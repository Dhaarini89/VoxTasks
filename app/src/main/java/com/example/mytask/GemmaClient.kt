
package com.example.mytask

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object GemmaClient {

    private const val API_URL =
        "https://voxtask-api.gdhaarini.workers.dev/api/ai"

    // Temporary development token.
    // Replace this placeholder with your NEW development token for testing.
    private const val API_TOKEN = "084e8d27f5514ef2a2741dc28644c1ce4e09007a156893fafe47b93c17f3a56a"


    suspend fun ask(prompt: String): String =
        withContext(Dispatchers.IO) {

            // Get today's date from the user's phone.
            val dateFormat = SimpleDateFormat(
                "yyyy-MM-dd",
                Locale.US
            )

            dateFormat.timeZone = TimeZone.getDefault()

            val today = dateFormat.format(Date())
            val timeZone = TimeZone.getDefault().id

            // Give the AI instructions about interpreting dates.
            val updatedPrompt = """
            Today's date is $today.
            User's timezone is $timeZone.

            DATE RULES:
            - Convert today to today's actual date.
            - Convert tomorrow to the next calendar date.
            - Convert day after tomorrow to two days after today.
            - Convert phrases like "after 5 days" to the exact calendar date.
            - Always return dueDate in yyyy-MM-dd format.
            - Never return words like Today, Tomorrow or 5 days.
            - If no due date is mentioned, return an empty string.

            USER INSTRUCTION:
            $prompt
        """.trimIndent()

            val connection =
                URL(API_URL).openConnection() as HttpURLConnection

            try {
                connection.requestMethod = "POST"
                connection.connectTimeout = 20000
                connection.readTimeout = 120000
                connection.doOutput = true

                connection.setRequestProperty(
                    "Content-Type",
                    "application/json"
                )

                connection.setRequestProperty(
                    "Authorization",
                    "Bearer $API_TOKEN"
                )

                val request = JSONObject()
                    .put("prompt", updatedPrompt)

                connection.outputStream.use {
                    it.write(
                        request.toString().toByteArray(Charsets.UTF_8)
                    )
                }

                val responseCode = connection.responseCode

                val responseStream =
                    if (responseCode in 200..299) {
                        connection.inputStream
                    } else {
                        connection.errorStream
                    }

                val responseText = responseStream
                    ?.bufferedReader()
                    ?.use { it.readText() } ?: ""

                if (responseCode !in 200..299) {
                    throw Exception(
                        "AI server error ($responseCode): $responseText"
                    )
                }

                val root = JSONObject(responseText)

                if (!root.optBoolean("success")) {
                    throw Exception("AI request was not successful")
                }

                val aiResponse = root.getJSONObject("response")

                aiResponse.toString()

            } finally {
                connection.disconnect()
            }
        }

}
