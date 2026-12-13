package com.example.rotaentregas

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.osmdroid.util.GeoPoint
import java.util.Locale
import kotlin.math.roundToInt

fun falarDistancia(metros: Double): String {
    val distanciaMetros = metros.roundToInt()
    return if (distanciaMetros >= 1000) {
        val quilometros = distanciaMetros / 1000.0
        String.format(Locale("pt", "BR"), "%.1f quilômetros", quilometros)
    } else {
        "$distanciaMetros metros"
    }
}

class NavegacaoViewModel : ViewModel() {
    var passos by mutableStateOf<List<Passo>>(emptyList())
    var proximo by mutableIntStateOf(1)
    var linha by mutableStateOf<List<GeoPoint>>(emptyList())
    var distAteManobraM by mutableStateOf(0.0)
    var totalM by mutableStateOf(0.0)
    var totalS by mutableStateOf(0.0)
    var mensagem by mutableStateOf("")
    var calculando by mutableStateOf(false)
    var chegou by mutableStateOf(false)
    var kmRodados by mutableStateOf(0.0)

    private var trabalho: Job? = null
    private var ultimoPonto: GeoPoint? = null
    private var ultimoRecalculo = 0L
    private var foraDaRota = 0
    private val anunciados = mutableSetOf<String>()

    fun reiniciarResumo() {
        kmRodados = 0.0
        ultimoPonto = null
    }

    // Calcula o caminho curva a curva até a parada atual.
    fun calcularCaminho(
        origem: GeoPoint?,
        destino: Parada?,
        vm: ParadasViewModel,
        falar: (String) -> Unit,
        novoDestino: Boolean
    ) {
        if (destino == null) {
            passos = emptyList()
            linha = emptyList()
            return
        }
        if (origem == null) {
            mensagem = "Procurando o sinal de GPS..."
            return
        }
        trabalho?.cancel()
        trabalho = viewModelScope.launch {
            calculando = true
            mensagem = ""
            if (novoDestino) {
                passos = emptyList()
                linha = emptyList()
                chegou = false
            }

            var alvo = destino
            if (alvo.lat == null || alvo.lon == null) {
                mensagem = "Localizando ${alvo.nome}..."
                val ponto = Geocodificador.buscar(alvo)
                if (ponto == null) {
                    mensagem = "Não achei o endereço de ${alvo.nome}. Dê baixa, exclua a parada ou tente de novo."
                    calculando = false
                    return@launch
                }
                alvo = alvo.copy(lat = ponto.latitude, lon = ponto.longitude)
                vm.atualizarParada(alvo)
            }

            val caminho = RotaOsrm.caminho(origem, GeoPoint(alvo.lat!!, alvo.lon!!))
            if (caminho == null) {
                mensagem = "Não consegui traçar o caminho agora. Verifique a internet."
                calculando = false
                return@launch
            }

            passos = caminho.passos
            linha = caminho.pontos
            totalM = caminho.distanciaM
            totalS = caminho.duracaoS
            proximo = if (caminho.passos.size > 1) 1 else 0
            anunciados.clear()
            foraDaRota = 0
            ultimoRecalculo = System.currentTimeMillis()
            calculando = false

            if (novoDestino) {
                falar(
                    "Siga para ${alvo.nome}. " +
                        (caminho.passos.firstOrNull()?.instrucao ?: "") + "."
                )
            }
        }
    }

    // Chamada a cada nova posição do GPS: avança as manobras, avisa por voz e confere se saiu da rota.
    fun aoMover(ponto: GeoPoint, destino: Parada?, vm: ParadasViewModel, falar: (String) -> Unit) {
        val anterior = ultimoPonto
        if (anterior == null) {
            ultimoPonto = ponto
        } else {
            val d = anterior.distanceToAsDouble(ponto)
            if (d > 8) {
                kmRodados += d / 1000
                ultimoPonto = ponto
            }
        }

        if (destino == null || passos.isEmpty()) return

        // Chegada
        val lat = destino.lat
        val lon = destino.lon
        if (lat != null && lon != null && !chegou) {
            if (ponto.distanceToAsDouble(GeoPoint(lat, lon)) < 40) {
                chegou = true
                val obs = if (destino.observacoes.isNotBlank())
                    " Observações: " + destino.observacoes.replace('\n', '.') else ""
                falar("Você chegou em ${destino.nome}.$obs")
            }
        }
        if (chegou) return

        // Avança para a próxima manobra quando passar por ela
        while (proximo < passos.size - 1 && ponto.distanceToAsDouble(passos[proximo].ponto) < 25) {
            proximo++
        }
        val alvo = passos.getOrNull(proximo) ?: return
        distAteManobraM = ponto.distanceToAsDouble(alvo.ponto)
        val ehUltimo = proximo == passos.size - 1

        if (distAteManobraM < 220 && anunciados.add("$proximo-aviso")) {
            if (ehUltimo) {
                falar("Seu destino fica a ${falarDistancia(distAteManobraM)}.")
            } else {
                falar("Em ${falarDistancia(distAteManobraM)}, ${alvo.instrucao.replaceFirstChar { it.lowercase() }}.")
            }
        }
        if (distAteManobraM < 40 && !ehUltimo && anunciados.add("$proximo-agora")) {
            falar(alvo.instrucao)
        }

        // Saiu da rota? Recalcula.
        val desvio = linha.minOfOrNull { it.distanceToAsDouble(ponto) } ?: 0.0
        foraDaRota = if (desvio > 70) foraDaRota + 1 else 0
        val agora = System.currentTimeMillis()
        if (foraDaRota >= 3 && !calculando && agora - ultimoRecalculo > 15000) {
            ultimoRecalculo = agora
            falar("Recalculando a rota.")
            calcularCaminho(ponto, destino, vm, falar, false)
        }
    }
}
