package com.eiclaude

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object AnthropicApi {
    private val client = OkHttpClient.Builder().readTimeout(30, TimeUnit.SECONDS).build()

    private fun tool(name: String, desc: String, props: JSONObject, req: String) = JSONObject()
        .put("name", name).put("description", desc)
        .put("input_schema", JSONObject().put("type", "object").put("properties", props).put("required", JSONArray().put(req)))

    private fun enumStr(vararg v: String) = JSONObject().put("type", "string").put("enum", JSONArray(v.toList()))

    fun send(apiKey: String, userText: String): JSONObject {
        val tools = JSONArray()
            .put(tool("spotify_play", "Toca música no Spotify. query = o que buscar (artista, música, playlist ou álbum).",
                JSONObject().put("query", JSONObject().put("type", "string")).put("type", enumStr("artist", "track", "playlist", "album")), "query"))
            .put(tool("spotify_control", "Controla a reprodução e o volume.",
                JSONObject().put("action", enumStr("pause", "resume", "next", "previous", "volume_up", "volume_down")), "action"))
            .put(tool("speak", "Fala uma resposta curta em voz alta.",
                JSONObject().put("text", JSONObject().put("type", "string")), "text"))

        val body = JSONObject()
            .put("model", "claude-haiku-4-5")
            .put("max_tokens", 300)
            .put("system", "Você é um assistente doméstico de voz, em português do Brasil. Responda em no máximo 2 frases curtas, sem markdown. Quando o pedido for de música, sempre use as ferramentas do Spotify. Para perguntas gerais, use speak.")
            .put("tools", tools)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", userText)))

        val req = Request.Builder().url("https://api.anthropic.com/v1/messages")
            .addHeader("x-api-key", apiKey)
            .addHeader("anthropic-version", "2023-06-01")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(req).execute().use { r ->
            if (r.code == 401) throw Exception("Chave da API inválida")
            if (!r.isSuccessful) throw Exception("Erro na API ${r.code}")
            return JSONObject(r.body!!.string())
        }
    }
}
