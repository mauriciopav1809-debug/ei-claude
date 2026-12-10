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
    private val history = ArrayDeque<JSONObject>()

    private fun tool(name: String, desc: String, props: JSONObject, vararg req: String) = JSONObject()
        .put("name", name).put("description", desc)
        .put("input_schema", JSONObject().put("type", "object").put("properties", props).put("required", JSONArray(req.toList())))
    private fun str(d: String) = JSONObject().put("type", "string").put("description", d)
    private fun int(d: String) = JSONObject().put("type", "integer").put("description", d)
    private fun bool(d: String) = JSONObject().put("type", "boolean").put("description", d)
    private fun enumStr(vararg v: String) = JSONObject().put("type", "string").put("enum", JSONArray(v.toList()))

    val tools: JSONArray = JSONArray()
        .put(JSONObject().put("type", "web_search_20250305").put("name", "web_search").put("max_uses", 3)
            .put("user_location", JSONObject().put("type", "approximate").put("city", "Três Corações").put("region", "Minas Gerais").put("country", "BR").put("timezone", "America/Sao_Paulo")))
        .put(tool("play_music", "Toca direto uma música, artista, álbum ou playlist.",
            JSONObject().put("query", str("O que tocar")).put("app", enumStr("spotify", "youtube_music", "deezer", "qualquer")), "query"))
        .put(tool("media_control", "Controla a música tocando e o volume.",
            JSONObject().put("action", enumStr("pause", "resume", "next", "previous", "volume_up", "volume_down", "volume_max", "mute")), "action"))
        .put(tool("set_timer", "Cria um timer.", JSONObject().put("seconds", int("Duração em segundos")).put("label", str("Nome")), "seconds"))
        .put(tool("set_alarm", "Cria um alarme no relógio.", JSONObject().put("hour", int("0-23")).put("minute", int("0-59")).put("label", str("Nome")), "hour", "minute"))
        .put(tool("open_app", "Abre um aplicativo instalado.", JSONObject().put("name", str("Nome do app")), "name"))
        .put(tool("list_events", "Lista os compromissos da agenda Google do Maurício num período.",
            JSONObject().put("start_date", str("yyyy-MM-dd")).put("days", int("Quantos dias a partir de start_date (1 = só esse dia)")), "start_date", "days"))
        .put(tool("create_event", "Cria compromisso ou lembrete na agenda Google.",
            JSONObject().put("title", str("Título"))
                .put("start", str("yyyy-MM-dd HH:mm, ou yyyy-MM-dd se for dia inteiro"))
                .put("duration_minutes", int("Duração; padrão 60"))
                .put("all_day", bool("Evento de dia inteiro"))
                .put("calendar", str("Nome da agenda: 'Tarefas', 'Principal', 'S4/CCav', 'S1/CCav', 'Sauna'")), "title", "start", "calendar"))

    private fun system(): String {
        val now = SimpleDateFormat("EEEE, dd/MM/yyyy HH:mm", Locale("pt", "BR")).format(Date())
        return """Você é o Claude, assistente de voz da casa do Maurício (1º Tenente do Exército), em Três Corações (MG). Agora é $now.
Sua resposta em texto será FALADA: português do Brasil, natural, no máximo 3 frases curtas, sem markdown, listas, links ou emojis.
Você TEM acesso a informação atual pela ferramenta web_search: use-a sempre para previsão do tempo, notícias, jogos, preços e qualquer fato recente. Nunca diga que não tem acesso a informações em tempo real.
Música: play_music (padrão Spotify) e responda só "Tocando X".
Agenda: use list_events para "o que tenho hoje/amanhã/na semana". Para criar, use create_event seguindo as agendas: 'Tarefas' para tarefas e lembretes do dia a dia (se não tiver horário, dia inteiro); 'Principal' para compromissos pessoais de que a esposa Bruna deve saber; 'S4/CCav' para assuntos da 4ª Seção (munição, viaturas, SISCOFIS, SIPO); 'S1/CCav' para pessoal do curso; 'Sauna' para sauna. Na dúvida use 'Tarefas'. Confirme em uma frase o que criou, com dia e hora.
Se ainda faltar informação essencial, faça UMA pergunta curta (o microfone abre de novo para ele responder)."""
    }

    private fun call(apiKey: String, messages: JSONArray): JSONObject {
        val body = JSONObject().put("model", "claude-haiku-4-5").put("max_tokens", 800)
            .put("system", system()).put("tools", tools).put("messages", messages)
        val req = Request.Builder().url("https://api.anthropic.com/v1/messages")
            .addHeader("x-api-key", apiKey).addHeader("anthropic-version", "2023-06-01")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        client.newCall(req).execute().use { r ->
            val txt = r.body?.string().orEmpty()
            if (r.code == 401) throw Exception("Chave da API inválida")
            if (!r.isSuccessful) throw Exception("API ${r.code}: ${txt.take(200)}")
            return JSONObject(txt)
        }
    }

    /** Laço de agente: executa ferramentas do celular e devolve o resultado ao Claude até ele responder. */
    fun ask(apiKey: String, userText: String, exec: (String, JSONObject) -> String): String {
        val messages = JSONArray()
        history.forEach { messages.put(it) }
        messages.put(JSONObject().put("role", "user").put("content", userText))
        var finalText = ""
        repeat(5) {
            val resp = call(apiKey, messages)
            val content = resp.getJSONArray("content")
            messages.put(JSONObject().put("role", "assistant").put("content", content))
            val results = JSONArray()
            val text = StringBuilder()
            for (i in 0 until content.length()) {
                val b = content.getJSONObject(i)
                when (b.getString("type")) {
                    "text" -> text.append(b.getString("text")).append(' ')
                    "tool_use" -> results.put(JSONObject().put("type", "tool_result").put("tool_use_id", b.getString("id"))
                        .put("content", try { exec(b.getString("name"), b.getJSONObject("input")) } catch (e: Exception) { "Erro: ${e.message}" }))
                }
            }
            finalText = text.toString().trim()
            val stop = resp.optString("stop_reason")
            if (stop == "pause_turn") return@repeat
            if (results.length() == 0) {
                history.addLast(JSONObject().put("role", "user").put("content", userText))
                history.addLast(JSONObject().put("role", "assistant").put("content", finalText.ifBlank { "Ok." }))
                while (history.size > 8) history.removeFirst()
                return finalText
            }
            messages.put(JSONObject().put("role", "user").put("content", results))
        }
        return finalText
    }
}
