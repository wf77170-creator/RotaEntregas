package com.example.rotaentregas

import android.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline

@Composable
internal fun MapaRota(
    localizacao: Coordenada?,
    rota: RotaCalculada?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var mapView by remember { mutableStateOf<MapView?>(null) }
    var rotaCentralizada by remember { mutableStateOf<RotaCalculada?>(null) }
    var centralizouLocalizacao by remember { mutableStateOf(false) }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView?.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView?.onPause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            mapView?.onDetach()
            mapView = null
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { viewContext ->
            Configuration.getInstance().userAgentValue =
                "RotaEntregasAndroid/1.0 (Android app de teste)"
            MapView(viewContext).apply {
                setTileSource(TileSourceFactory.MAPNIK)
                setMultiTouchControls(true)
                controller.setCenter(GeoPoint(-14.2350, -51.9253))
                controller.setZoom(4.0)
                onResume()
                mapView = this
            }
        },
        update = { map ->
            map.overlays.clear()
            rota?.let { calculada ->
                if (calculada.geometria.isNotEmpty()) {
                    map.overlays.add(
                        Polyline(map).apply {
                            setPoints(calculada.geometria.map {
                                GeoPoint(it.latitude, it.longitude)
                            })
                            outlinePaint.color = Color.rgb(25, 118, 210)
                            outlinePaint.strokeWidth = 12f
                        },
                    )
                }
            }

            localizacao?.let { posicao ->
                map.overlays.add(
                    Marker(map).apply {
                        position = GeoPoint(posicao.latitude, posicao.longitude)
                        title = "Sua localização"
                        icon = ContextCompat.getDrawable(context, R.drawable.ic_motorcycle)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    },
                )
            }

            rota?.paradas?.forEachIndexed { index, parada ->
                map.overlays.add(
                    Marker(map).apply {
                        position = GeoPoint(
                            parada.coordenada.latitude,
                            parada.coordenada.longitude,
                        )
                        title = "${index + 1}. ${parada.parada.nome.ifBlank { "Parada" }}"
                        snippet = parada.parada.enderecoCompleto()
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    },
                )
            }

            if (rota != null && rota !== rotaCentralizada) {
                val norte = rota.geometria.maxOfOrNull(Coordenada::latitude)
                    ?: rota.origem.latitude
                val sul = rota.geometria.minOfOrNull(Coordenada::latitude)
                    ?: rota.origem.latitude
                val leste = rota.geometria.maxOfOrNull(Coordenada::longitude)
                    ?: rota.origem.longitude
                val oeste = rota.geometria.minOfOrNull(Coordenada::longitude)
                    ?: rota.origem.longitude
                val centroLatitude = (norte + sul) / 2
                val centroLongitude = (leste + oeste) / 2
                val extensao = maxOf(norte - sul, leste - oeste)
                val zoom = when {
                    extensao < 0.01 -> 16.0
                    extensao < 0.03 -> 15.0
                    extensao < 0.07 -> 14.0
                    extensao < 0.15 -> 13.0
                    extensao < 0.3 -> 12.0
                    extensao < 0.6 -> 11.0
                    extensao < 1.2 -> 10.0
                    extensao < 2.5 -> 9.0
                    extensao < 5 -> 8.0
                    else -> 6.0
                }
                map.controller.setCenter(GeoPoint(centroLatitude, centroLongitude))
                map.controller.setZoom(zoom)
                rotaCentralizada = rota
            } else if (!centralizouLocalizacao && localizacao != null) {
                map.controller.setCenter(GeoPoint(localizacao.latitude, localizacao.longitude))
                map.controller.setZoom(15.0)
                centralizouLocalizacao = true
            }
            map.invalidate()
        },
    )
}
