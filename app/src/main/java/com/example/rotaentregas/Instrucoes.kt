package com.example.rotaentregas

import org.osmdroid.util.GeoPoint
import java.util.Locale

data class Passo(
    val instrucao: String,
    val ponto: GeoPoint,
    val distanciaM: Double,
)

object Instrucoes {
    private fun lado(modificador: String?): String? = when (modificador) {
        "left" -> "à esquerda"
        "right" -> "à direita"
        "slight left" -> "levemente à esquerda"
        "slight right" -> "levemente à direita"
        "sharp left" -> "fechado à esquerda"
        "sharp right" -> "fechado à direita"
        "straight" -> "em frente"
        else -> null
    }

    private fun em(rua: String): String {
        if (rua.isBlank()) return ""
        val primeira = rua.trim().substringBefore(' ').lowercase(Locale("pt", "BR"))
        val prep = when (primeira) {
            "rua", "avenida", "alameda", "travessa", "estrada", "rodovia", "praça",
            "ladeira", "via", "marginal", "passarela", "ponte" -> "na"
            "largo", "beco", "viaduto", "túnel", "acesso", "corredor", "elevado" -> "no"
            else -> "em"
        }
        return " $prep $rua"
    }

    fun montar(tipo: String, modificador: String?, rua: String, saida: Int?): String {
        if (modificador == "uturn" && tipo != "arrive") return "Faça o retorno"
        val nomeRua = em(rua)
        val lado = lado(modificador)
        return when (tipo) {
            "depart" -> "Siga$nameRua"
            "arrive" -> "Você chegou ao destino"
            "turn", "end of road" -> when {
                lado != null -> "Vire $lado$nomeRua"
                nomeRua.isNotEmpty() -> "Continue$nomeRua"
                else -> "Continue pelo caminho"
            }
            "new name", "continue" -> "Continue$nameRua"
            "merge" -> "Acesse$nameRua"
            "on ramp" -> "Entre na rampa$nameRua"
            "off ramp" -> "Saia da via$nameRua"
            "fork" -> if (lado != null) "Mantenha-se $lado$nameRua" else "Siga pela bifurcação$nameRua"
            "roundabout", "rotary", "roundabout turn" -> {
                val numeroSaida = saida?.let { " na ${it}ª saída" }.orEmpty()
                "Na rotatória$numeroSaida, siga$nameRua"
            }
            "exit rotary" -> "Saia da rotatória$nameRua"
            "notification" -> "Atenção$nameRua"
            "stop", "yield" -> "Pare e dê preferência$nameRua"
            else -> if (lado != null) "Siga $lado$nameRua" else "Continue$nameRua"
        }
    }
}
