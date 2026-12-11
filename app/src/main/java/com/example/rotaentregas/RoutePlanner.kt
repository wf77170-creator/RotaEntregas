package com.example.rotaentregas

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

internal data class Coordenada(
    val latitude: Double,
    val longitude: Double,
)

internal data class ParadaRoteirizada(
    val parada: Parada,
    val coordenada: Coordenada,
)

internal data class RotaCalculada(
    val origem: Coordenada,
    val paradas: List<ParadaRoteirizada>,
    val geometria: List<Coordenada>,
    val distanciaKm: Double,
    val duracaoMinutos: Double,
    val voltarAOrigem: Boolean,
)

@Throws(IOException::class, JSONException::class, IllegalArgumentException::class)
internal fun calcularRota(
    origem: Coordenada,
    paradas: List<Parada>,
    voltarAOrigem: Boolean,
): RotaCalculada {
    require(paradas.isNotEmpty()) { "Adicione ao menos uma parada para otimizar a rota." }

    val coordenadas = mutableListOf<Coordenada>()
    paradas.forEachIndexed { indice, parada ->
        if (indice > 0) {
            try {
                Thread.sleep(1_100)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                throw IOException("A consulta de endereços foi interrompida.")
            }
        }
        coordenadas.add(buscarCoordenada(parada))
    }

    val pontos = listOf(origem) + coordenadas
    val listaPontos = pontos.joinToString(";") { "${it.longitude},${it.latitude}" }
    val url = URL(
        "https://router.project-osrm.org/trip/v1/driving/$listaPontos" +
            "?source=first&roundtrip=$voltarAOrigem&overview=full&geometries=geojson",
    )
    val resposta = obterObjetoJson(url)
    if (resposta.optString("code") != "Ok") {
        throw IllegalArgumentException("O serviço não encontrou uma rota para esses endereços.")
    }

    val waypoints = resposta.getJSONArray("waypoints")
    if (waypoints.length() != paradas.size + 1) {
        throw JSONException("O serviço retornou uma quantidade inesperada de pontos.")
    }
    val ordem = (1 until waypoints.length())
        .sortedBy { waypoints.getJSONObject(it).getInt("waypoint_index") }
    val paradasOrdenadas = ordem.map { indiceOriginal ->
        ParadaRoteirizada(
            parada = paradas[indiceOriginal - 1],
            coordenada = coordenadas[indiceOriginal - 1],
        )
    }

    val rota = resposta.getJSONArray("trips").getJSONObject(0)
    val coordenadasRota = rota.getJSONObject("geometry").getJSONArray("coordinates")
    if (coordenadasRota.length() < 2) {
        throw JSONException("O serviço retornou uma rota sem geometria válida.")
    }
    val geometria = List(coordenadasRota.length()) { indice ->
        val ponto = coordenadasRota.getJSONArray(indice)
        Coordenada(
            latitude = ponto.getDouble(1),
            longitude = ponto.getDouble(0),
        )
    }

    return RotaCalculada(
        origem = origem,
        paradas = paradasOrdenadas,
        geometria = geometria,
        distanciaKm = rota.getDouble("distance") / 1_000.0,
        duracaoMinutos = rota.getDouble("duration") / 60.0,
        voltarAOrigem = voltarAOrigem,
    )
}

@Throws(IOException::class, JSONException::class, IllegalArgumentException::class)
internal fun recalcularRotaNaOrdem(
    rotaAtual: RotaCalculada,
    paradasOrdenadas: List<ParadaRoteirizada>,
): RotaCalculada {
    val pontos = listOf(rotaAtual.origem) +
        paradasOrdenadas.map(ParadaRoteirizada::coordenada) +
        (if (rotaAtual.voltarAOrigem) listOf(rotaAtual.origem) else emptyList())
    val listaPontos = pontos.joinToString(";") { "${it.longitude},${it.latitude}" }
    val resposta = obterObjetoJson(
        URL("https://router.project-osrm.org/route/v1/driving/$listaPontos?overview=full&geometries=geojson"),
    )
    if (resposta.optString("code") != "Ok") {
        throw IllegalArgumentException("Não foi possível recalcular essa ordem de paradas.")
    }

    val rota = resposta.getJSONArray("routes").getJSONObject(0)
    val pontosRota = rota.getJSONObject("geometry").getJSONArray("coordinates")
    val geometria = List(pontosRota.length()) { indice ->
        val ponto = pontosRota.getJSONArray(indice)
        Coordenada(ponto.getDouble(1), ponto.getDouble(0))
    }
    if (geometria.size < 2) {
        throw JSONException("O serviço retornou uma rota sem geometria válida.")
    }

    return rotaAtual.copy(
        paradas = paradasOrdenadas,
        geometria = geometria,
        distanciaKm = rota.getDouble("distance") / 1_000.0,
        duracaoMinutos = rota.getDouble("duration") / 60.0,
    )
}

@Throws(IOException::class, JSONException::class, IllegalArgumentException::class)
private fun buscarCoordenada(parada: Parada): Coordenada {
    val endereco = listOf(
        parada.rua,
        parada.numero,
        parada.bairro,
        parada.cidade,
        parada.estado,
        parada.cep,
        "Brasil",
    ).filter(String::isNotBlank).joinToString(", ")
    if (endereco.isBlank()) {
        throw IllegalArgumentException("Preencha o endereço da parada antes de otimizar a rota.")
    }

    val consulta = URLEncoder.encode(endereco, StandardCharsets.UTF_8.name())
    val resposta = obterArrayJson(
        URL("https://nominatim.openstreetmap.org/search?format=jsonv2&limit=1&q=$consulta"),
    )
    if (resposta.length() == 0) {
        throw IllegalArgumentException("Não encontrei o endereço: $endereco")
    }

    val local = resposta.getJSONObject(0)
    val coordenada = Coordenada(
        latitude = local.getString("lat").toDouble(),
        longitude = local.getString("lon").toDouble(),
    )
    if (coordenada.latitude !in -90.0..90.0 || coordenada.longitude !in -180.0..180.0) {
        throw JSONException("O serviço de endereços retornou coordenadas inválidas.")
    }
    return coordenada
}

@Throws(IOException::class, JSONException::class)
private fun obterArrayJson(url: URL): JSONArray {
    val conexao = abrirConexao(url)
    try {
        val corpo = conexao.inputStream.bufferedReader().use { it.readText() }
        return JSONArray(corpo)
    } finally {
        conexao.disconnect()
    }
}

@Throws(IOException::class, JSONException::class)
private fun obterObjetoJson(url: URL): JSONObject {
    val conexao = abrirConexao(url)
    try {
        val corpo = conexao.inputStream.bufferedReader().use { it.readText() }
        return JSONObject(corpo)
    } finally {
        conexao.disconnect()
    }
}

private fun abrirConexao(url: URL): HttpURLConnection {
    val conexao = url.openConnection() as HttpURLConnection
    conexao.requestMethod = "GET"
    conexao.connectTimeout = 12_000
    conexao.readTimeout = 20_000
    conexao.setRequestProperty("Accept", "application/json")
    conexao.setRequestProperty("Accept-Language", "pt-BR")
    conexao.setRequestProperty("User-Agent", "RotaEntregasAndroid/1.0 (Android app de teste)")
    if (conexao.responseCode != HttpURLConnection.HTTP_OK) {
        conexao.disconnect()
        throw IOException("Serviço de mapa ou rotas indisponível.")
    }
    return conexao
}
