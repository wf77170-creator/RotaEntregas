package com.example.rotaentregas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import org.osmdroid.util.GeoPoint
import java.util.Locale

data class Fix(val ponto: GeoPoint, val rumo: Float?)

// Acompanha a posição do GPS enquanto a tela está aberta.
@Composable
fun rememberLocalizacao(temPermissao: Boolean): State<Fix?> {
    val context = LocalContext.current
    val estado = remember { mutableStateOf<Fix?>(null) }

    DisposableEffect(temPermissao) {
        if (!temPermissao) return@DisposableEffect onDispose { }
        val gerente = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val ouvinte = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                val rumo = if (location.hasBearing() && location.speed > 1f) location.bearing else null
                estado.value = Fix(GeoPoint(location.latitude, location.longitude), rumo)
            }
        }
        try {
            listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .mapNotNull { gerente.getLastKnownLocation(it) }
                .maxByOrNull { it.time }
                ?.let { estado.value = Fix(GeoPoint(it.latitude, it.longitude), null) }
            gerente.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000L, 3f, ouvinte)
        } catch (e: Exception) {
            // sem GPS disponível
        }
        onDispose { gerente.removeUpdates(ouvinte) }
    }
    return estado
}

// Voz em português do Brasil para as instruções.
class Falador(context: Context) {
    private var tts: TextToSpeech? = null
    private var pronto = false
    var ligado = true

    init {
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.setLanguage(Locale("pt", "BR"))
                pronto = true
            }
        }
    }

    fun falar(texto: String) {
        if (ligado && pronto) tts?.speak(texto, TextToSpeech.QUEUE_FLUSH, null, "nav")
    }

    fun liberar() {
        tts?.stop()
        tts?.shutdown()
    }
}

// Moto virada para a direita ou, espelhada, para a esquerda.
fun iconeMoto(context: Context, espelhar: Boolean): Drawable {
    val original = ContextCompat.getDrawable(context, R.drawable.ic_motorcycle)!!
    val tamanho = (48 * context.resources.displayMetrics.density).toInt()
    val bitmap = original.toBitmap(tamanho, tamanho)
    val final = if (espelhar) {
        Bitmap.createBitmap(
            bitmap, 0, 0, bitmap.width, bitmap.height,
            Matrix().apply { preScale(-1f, 1f) }, true
        )
    } else bitmap
    return BitmapDrawable(context.resources, final)
}
