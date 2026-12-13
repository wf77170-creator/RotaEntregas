package com.example.rotaentregas

import android.content.Context
import java.util.UUID
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal data class Parada(
    val id: String = UUID.randomUUID().toString(),
    val nome: String = "",
    val cep: String = "",
    val rua: String = "",
    val numero: String = "",
    val complemento: String = "",
    val bairro: String = "",
    val cidade: String = "",
    val estado: String = "",
    val observacoes: String = "",
    val lat: Double? = null,
    val lon: Double? = null,
) {
    fun enderecoCompleto(): String = listOfNotNull(
        rua.takeIf(String::isNotBlank),
        numero.takeIf(String::isNotBlank),
        complemento.takeIf(String::isNotBlank),
        bairro.takeIf(String::isNotBlank),
        listOf(cidade, estado).filter(String::isNotBlank).joinToString(" - ")
            .takeIf(String::isNotBlank),
        cep.takeIf(String::isNotBlank),
    ).joinToString(" · ")
}

private val regexCep = Regex("""\b(\d{5})-?(\d{3})\b""")
private val regexNumero = Regex("""(?:,|\bn[ºo°.]?)\s*(\d{1,5})\b""", RegexOption.IGNORE_CASE)

// Lê um texto copiado (WhatsApp, e-mail etc.) e separa nome, CEP, número e observações.
internal fun interpretarTexto(texto: String): Parada {
    val linhas = texto.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val cep = regexCep.find(texto)?.let { it.groupValues[1] + it.groupValues[2] } ?: ""
    val numero = regexNumero.find(texto)?.groupValues?.get(1) ?: ""
    val nome = linhas.firstOrNull { linha -> linha.none { it.isDigit() } } ?: ""
    val observacoes = linhas.filter { it != nome }.joinToString("\n")
    return Parada(nome = nome, cep = cep, numero = numero, observacoes = observacoes)
}

private const val PREFERENCIAS_PARADAS = "rota_entregas_paradas"
private const val CHAVE_PARADAS = "paradas"

@Throws(JSONException::class)
internal fun carregarParadas(context: Context): List<Parada> {
    val texto = context.getSharedPreferences(PREFERENCIAS_PARADAS, Context.MODE_PRIVATE)
        .getString(CHAVE_PARADAS, null) ?: return emptyList()
    val json = JSONArray(texto)
    return List(json.length()) { indice ->
        val item = json.getJSONObject(indice)
        Parada(
            id = item.getString("id"),
            nome = item.optString("nome"),
            cep = item.optString("cep"),
            rua = item.optString("rua"),
            numero = item.optString("numero"),
            complemento = item.optString("complemento"),
            bairro = item.optString("bairro"),
            cidade = item.optString("cidade"),
            estado = item.optString("estado"),
            observacoes = item.optString("observacoes"),
            lat = item.opt("lat").takeUnless { it == JSONObject.NULL } as? Double,
            lon = item.opt("lon").takeUnless { it == JSONObject.NULL } as? Double,
        )
    }
}

internal fun salvarParadas(context: Context, paradas: List<Parada>) {
    val json = JSONArray()
    paradas.forEach { parada ->
        json.put(
            JSONObject()
                .put("id", parada.id)
                .put("nome", parada.nome)
                .put("cep", parada.cep)
                .put("rua", parada.rua)
                .put("numero", parada.numero)
                .put("complemento", parada.complemento)
                .put("bairro", parada.bairro)
                .put("cidade", parada.cidade)
                .put("estado", parada.estado)
                .put("observacoes", parada.observacoes)
                .put("lat", parada.lat)
                .put("lon", parada.lon),
        )
    }
    context.getSharedPreferences(PREFERENCIAS_PARADAS, Context.MODE_PRIVATE)
        .edit()
        .putString(CHAVE_PARADAS, json.toString())
        .apply()
}
