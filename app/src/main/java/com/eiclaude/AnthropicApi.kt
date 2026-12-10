package com.eiclaude

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object AnthropicApi {
    private val client = OkHttpClient.Builder().readTimeout(60, TimeUnit.SECONDS).build()

    // Memoria curta da conversa (ultimas trocas), para perguntas de acompanhamento
    private val history = ArrayDeque<JSONObject>()

    private fun tool(name: String, desc: String, props: JSONObject, vararg req: String) = JSONObject()
        .put("name", name).put("description", desc)
        .put("input_schema", JSONObject().put("type", "object").put("properties", props).put("required", JSONArray(req.toList())))

    private fun str(d: String) = JSONObject().put("type", "string").put("description", d)
    private fun int(d: String) = JSONObject().put("type", "integer").put("description", d)
    private fun enumStr(vararg v: String) = JSONObject().put("type", "string").put("enum", JSONArray(v.toList()))

    private val tools = JSONArray()
        .put(JSONObject().put("type", "web_search_20250305").put("name", "web_search").put("max_uses", 3)
            .put("user_location", JSONObject().put("type", "approximate").put("city", "Três Corações").put("region", "Minas Gerais").put("country", "BR").put("timezone", "America/Sao_Paulo")))
        .put(tool("play_music", "Toca uma música, artista, álbum, playlist, rádio ou podcast. Toca direto, sem abrir busca.",
            JSONObject().put("query", str("O que tocar, ex.: 'Panda', 'Evidências Chitãozinho', 'playlist sertanejo'"))
                .put("app", enumStr("spotify", "youtube_music", "deezer", "qualquer")), "query"))
        .put(tool("media_control", "Controla a música tocando e o volume.",
            JSONObject().put("action", enumStr("pause", "resume", "next", "previous", "volume_up", "volume_down", "volume_max", "mute")), "action"))
        .put(tool("set_timer", "Cria um timer.", JSONObject().put("seconds", int("Duração em segundos")).put("label", str("Nome do timer")), "seconds"))
        .put(tool("set_alarm", "Cria um alarme no relógio do celular.", JSONObject().put("hour", int("0-23")).put("minute", int("0-59")).put("label", str("Nome")), "hour", "minute"))
        .put(tool("open_app", "Abre um aplicativo instalado pelo nome.", JSONObject().put("name", str("Nome do app, ex.: YouTube, Waze")), "name"))

    fun send(apiKey: String, userText: String): JSONObject {
        val now = SimpleDateFormat("EEEE, dd/MM/yyyy HH:mm", Locale("pt", "BR")).format(Date())
        val system = """Você é o Claude, assistente de voz da casa do Maurício, em Três Corações (MG). Agora é $now.
Sua resposta em texto será FALADA em voz alta: português do Brasil, natural, no máximo 2 ou 3 frases curtas, sem markdown, sem listas, sem links, sem emojis. Números e horários por extenso quando soar melhor.
Use web_search para tudo que depende de informação atual: previsão do tempo, notícias, resultados de jogos, preços, horários de lojas. Para o resto, responda com o que sabe.
Pedidos de música: use play_music (padrão Spotify) e responda só algo curto como "Tocando Panda".
Use as outras ferramentas quando o pedido for timer, alarme, controle de volume ou abrir app.
Se algo não for possível (ex.: controlar lâmpadas, que ainda não estão integradas), diga em uma frase."""

        val messages = JSONArray()
        history.forEach { messages.put(it) }
        messages.put(JSONObject().put("role", "user").put("content", userText))

        val body = JSONObject()
            .put("model", "claude-haiku-4-5")
            .put("max_tokens", 600)
            .put("system", system)
            .put("tools", tools)
            .put("messages", messages)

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

    // Guarda so o texto da troca (sem blocos de ferramenta) para a proxima pergunta
    fun remember(userText: String, reply: String) {
        history.addLast(JSONObject().put("role", "user").put("content", userText))
        history.addLast(JSONObject().put("role", "assistant").put("content", reply.ifBlank { "Ok." }))
        while (history.size > 8) history.removeFirst()
    }
}
