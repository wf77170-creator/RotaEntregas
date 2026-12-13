package com.example.rotaentregas

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import org.osmdroid.util.GeoPoint

class ParadasViewModel : ViewModel() {
    val paradas = mutableStateListOf<Parada>()

    var resultado by mutableStateOf<ResultadoRota?>(null)
        private set
    var calculando by mutableStateOf(false)
        private set
    var mensagem by mutableStateOf("")
        private set
    var emAndamento by mutableStateOf(false)
    var consumoKmL by mutableStateOf("30")
    var precoLitro by mutableStateOf("6,00")

    fun adicionar(parada: Parada) {
        paradas.add(parada)
        resultado = null
    }

    fun adicionarLista(texto: String) {
        texto.lineSequence()
            .map(String::trim)
            .filter(String::isNotEmpty)
            .forEach { adicionar(interpretarTexto(it)) }
    }

    fun remover(id: String) {
        paradas.removeAll { it.id == id }
        resultado = null
    }

    fun atualizarParada(parada: Parada) {
        val indice = paradas.indexOfFirst { it.id == parada.id }
        if (indice >= 0) {
            paradas[indice] = parada
            resultado = null
        }
    }

    fun calcularRota(origem: GeoPoint?) {
        if (origem == null) {
            mensagem = "Aguardando uma localização GPS válida."
            return
        }
        if (paradas.isEmpty()) {
            mensagem = "Adicione ao menos uma parada antes de calcular a rota."
            return
        }

        val paradasSolicitadas = paradas.toList()
        calculando = true
        mensagem = ""
        viewModelScope.launch {
            try {
                val geolocalizadas = paradasSolicitadas.map { parada ->
                    if (parada.lat != null && parada.lon != null) {
                        parada
                    } else {
                        val ponto = Geocodificador.buscar(parada)
                            ?: throw IllegalArgumentException("Não foi possível localizar ${parada.nome}.")
                        parada.copy(lat = ponto.latitude, lon = ponto.longitude).also(::atualizarParada)
                    }
                }
                val rota = RotaOsrm.otimizar(origem, geolocalizadas)
                if (rota == null) {
                    mensagem = "Não foi possível calcular a rota. Verifique a internet e os endereços."
                } else {
                    val ordem = rota.ordem.map(geolocalizadas::get)
                    paradas.clear()
                    paradas.addAll(ordem)
                    resultado = rota
                }
            } catch (erro: Exception) {
                mensagem = erro.message ?: "Não foi possível calcular a rota."
            } finally {
                calculando = false
            }
        }
    }
}
