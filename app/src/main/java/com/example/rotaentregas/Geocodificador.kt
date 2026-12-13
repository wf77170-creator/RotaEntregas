package com.example.rotaentregas

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.osmdroid.util.GeoPoint
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

// Transforma o endereço de uma parada em latitude e longitude, usando o Nominatim (OpenStreetMap).
// Regra do serviço gratuito: no máximo 1 consulta por segundo e um User-Agent que identifique o app.
object Geocodificador {

    suspend fun buscar(parada: Parada): GeoPoint? {
        val completo = listOf("${parada.rua} ${parada.numero}".trim(), parada.bairro, parada.cidade, parada.estado, "Brasil")
            .filter { it.isNotBlank() }.joinToString(", ")
        consultar(completo)?.let { return it }

        // Se não achou com o número, tenta só a rua.
        delay(1100)
        val semNumero = listOf(parada.rua, parada.cidade, parada.estado, "Brasil")
            .filter { it.isNotBlank() }.joinToString(", ")
        return consultar(semNumero)
    }

    private suspend fun consultar(texto: String): GeoPoint? = withContext(Dispatchers.IO) {
        try {
            val q = URLEncoder.encode(texto, "UTF-8")
            val url = URL("https://nominatim.openstreetmap.org/search?format=json&limit=1&countrycodes=br&q=$q")
            val conexao = url.openConnection() as HttpURLConnection
            conexao.setRequestProperty("User-Agent", "RotaEntregas/1.0 (app pessoal de entregas)")
            conexao.connectTimeout = 10000
            conexao.readTimeout = 10000
            val lista = JSONArray(conexao.inputStream.bufferedReader().use { it.readText() })
            if (lista.length() == 0) {
                null
            } else {
                val item = lista.getJSONObject(0)
                GeoPoint(item.getString("lat").toDouble(), item.getString("lon").toDouble())
            }
        } catch (e: Exception) {
            null
        }
    }
}
