package com.example.rotaentregas

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

internal data class EnderecoCep(
    val rua: String,
    val bairro: String,
    val cidade: String,
    val estado: String,
)

@Throws(IOException::class, JSONException::class, IllegalArgumentException::class)
internal fun consultarViaCep(cep: String): EnderecoCep {
    val conexao = URL("https://viacep.com.br/ws/$cep/json/").openConnection() as HttpURLConnection
    try {
        conexao.requestMethod = "GET"
        conexao.connectTimeout = 8_000
        conexao.readTimeout = 8_000

        if (conexao.responseCode != HttpURLConnection.HTTP_OK) {
            throw IOException("Serviço de CEP indisponível.")
        }

        val resposta = conexao.inputStream.bufferedReader().use { it.readText() }
        val json = JSONObject(resposta)
        if (json.optBoolean("erro")) {
            throw IllegalArgumentException("CEP não encontrado. Digite o endereço manualmente.")
        }

        return EnderecoCep(
            rua = json.optString("logradouro"),
            bairro = json.optString("bairro"),
            cidade = json.optString("localidade"),
            estado = json.optString("uf"),
        )
    } finally {
        conexao.disconnect()
    }
}

object ViaCep {
    suspend fun buscar(cep: String): EnderecoCep? = withContext(Dispatchers.IO) {
        val limpo = cep.filter { it.isDigit() }
        if (limpo.length != 8) return@withContext null

        try {
            consultarViaCep(limpo)
        } catch (e: Exception) {
            null
        }
    }
}
