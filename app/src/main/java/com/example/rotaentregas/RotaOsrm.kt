package com.example.rotaentregas

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.osmdroid.util.GeoPoint
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class ResultadoRota(
    val ordem: List<Int>,
    val distanciaM: Double,
    val duracaoS: Double,
    val pontos: List<GeoPoint>
)

data class Caminho(
    val passos: List<Passo>,
    val pontos: List<GeoPoint>,
    val distanciaM: Double,
    val duracaoS: Double
)

// Usa o OSRM (servidor de demonstração gratuito). Ele calcula rota de carro e serve para testes;
// no app final o ideal é um servidor próprio ou pago.
object RotaOsrm {

    private fun abrir(url: String): JSONObject {
        val conexao = URL(url).openConnection() as HttpURLConnection
        conexao.setRequestProperty("User-Agent", "RotaEntregas/1.0 (app pessoal de entregas)")
        conexao.connectTimeout = 15000
        conexao.readTimeout = 15000
        return JSONObject(conexao.inputStream.bufferedReader().use { it.readText() })
    }

    private fun coord(p: GeoPoint) = String.format(Locale.US, "%.6f,%.6f", p.longitude, p.latitude)

    // Melhor ordem das paradas, partindo da origem e sem voltar ao início.
    suspend fun otimizar(origem: GeoPoint, paradas: List<Parada>): ResultadoRota? = withContext(Dispatchers.IO) {
        try {
            val pontos = listOf(origem) + paradas.map { GeoPoint(it.lat!!, it.lon!!) }
            val coordenadas = pontos.joinToString(";") { coord(it) }
            val json = abrir(
                "https://router.project-osrm.org/trip/v1/driving/$coordenadas" +
                    "?source=first&roundtrip=false&overview=full&geometries=geojson"
            )
            if (json.optString("code") != "Ok") return@withContext null

            val viagem = json.getJSONArray("trips").getJSONObject(0)
            val coords = viagem.getJSONObject("geometry").getJSONArray("coordinates")
            val linha = (0 until coords.length()).map {
                val c = coords.getJSONArray(it)
                GeoPoint(c.getDouble(1), c.getDouble(0))
            }

            val waypoints = json.getJSONArray("waypoints")
            val ordem = (1 until waypoints.length())
                .sortedBy { waypoints.getJSONObject(it).getInt("waypoint_index") }
                .map { it - 1 }

            ResultadoRota(ordem, viagem.getDouble("distance"), viagem.getDouble("duration"), linha)
        } catch (e: Exception) {
            null
        }
    }

    // Caminho curva a curva de um ponto até outro, com as instruções em português.
    suspend fun caminho(origem: GeoPoint, destino: GeoPoint): Caminho? = withContext(Dispatchers.IO) {
        try {
            val json = abrir(
                "https://router.project-osrm.org/route/v1/driving/${coord(origem)};${coord(destino)}" +
                    "?steps=true&overview=full&geometries=geojson"
            )
            if (json.optString("code") != "Ok") return@withContext null

            val rota = json.getJSONArray("routes").getJSONObject(0)
            val coords = rota.getJSONObject("geometry").getJSONArray("coordinates")
            val linha = (0 until coords.length()).map {
                val c = coords.getJSONArray(it)
                GeoPoint(c.getDouble(1), c.getDouble(0))
            }

            val passosJson = rota.getJSONArray("legs").getJSONObject(0).getJSONArray("steps")
            val passos = (0 until passosJson.length()).map { i ->
                val s = passosJson.getJSONObject(i)
                val m = s.getJSONObject("maneuver")
                val loc = m.getJSONArray("location")
                Passo(
                    instrucao = Instrucoes.montar(
                        tipo = m.getString("type"),
                        modificador = m.optString("modifier").takeIf { it.isNotEmpty() },
                        rua = s.optString("name"),
                        saida = if (m.has("exit")) m.getInt("exit") else null
                    ),
                    ponto = GeoPoint(loc.getDouble(1), loc.getDouble(0)),
                    distanciaM = s.getDouble("distance")
                )
            }

            Caminho(passos, linha, rota.getDouble("distance"), rota.getDouble("duration"))
        } catch (e: Exception) {
            null
        }
    }
}
