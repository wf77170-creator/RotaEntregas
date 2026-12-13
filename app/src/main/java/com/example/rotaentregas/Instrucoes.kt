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
            "depart" -> "Siga$nomeRua"
            "arrive" -> "Você chegou ao destino"
            "turn", "end of road" -> when {
                lado != null -> "Vire $lado$nomeRua"
                nomeRua.isNotEmpty() -> "Continue$nomeRua"
                else -> "Continue pelo caminho"
            }
            "new name", "continue" -> "Continue$nomeRua"
            "merge" -> "Acesse$nomeRua"
            "on ramp" -> "Entre na rampa$nomeRua"
            "off ramp" -> "Saia da via$nomeRua"
            "fork" -> if (lado != null) "Mantenha-se $lado$nomeRua" else "Siga pela bifurcação$nomeRua"
            "roundabout", "rotary", "roundabout turn" -> {
                val numeroSaida = saida?.let { " na ${it}ª saída" }.orEmpty()
                "Na rotatória$numeroSaida, siga$nomeRua"
            }
            "exit rotary" -> "Saia da rotatória$nomeRua"
            "notification" -> "Atenção$nomeRua"
            "stop", "yield" -> "Pare e dê preferência$nomeRua"
            else -> if (lado != null) "Siga $lado$nomeRua" else "Continue$nomeRua"
        }
    }
}
