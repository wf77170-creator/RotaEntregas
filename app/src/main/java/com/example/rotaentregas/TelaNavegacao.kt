package com.example.rotaentregas

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun TelaNavegacao(vm: ParadasViewModel, nav: NavegacaoViewModel, onVoltar: () -> Unit) {
    val context = LocalContext.current
    BackHandler(onBack = onVoltar)

    var temPermissao by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val pedirPermissao = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        temPermissao = it
    }
    LaunchedEffect(Unit) {
        if (!temPermissao) pedirPermissao.launch(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    val fix by rememberLocalizacao(temPermissao)
    val falador = remember { Falador(context) }
    var vozLigada by remember { mutableStateOf(true) }
    falador.ligado = vozLigada
    DisposableEffect(Unit) { onDispose { falador.liberar() } }

    val destino = vm.paradas.firstOrNull()
    LaunchedEffect(Unit) { vm.emAndamento = true }
    LaunchedEffect(destino?.id, fix != null) {
        nav.calcularCaminho(fix?.ponto, destino, vm, falador::falar, true)
    }
    LaunchedEffect(fix) {
        fix?.let { nav.aoMover(it.ponto, vm.paradas.firstOrNull(), vm, falador::falar) }
    }

    val mapView = remember {
        Configuration.getInstance().apply {
            userAgentValue = context.packageName
            osmdroidBasePath = File(context.cacheDir, "osmdroid")
            osmdroidTileCache = File(context.cacheDir, "osmdroid/tiles")
        }
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            keepScreenOn = true
            controller.setZoom(17.0)
            controller.setCenter(GeoPoint(-23.5505, -46.6333))
        }
    }
    DisposableEffect(mapView) {
        mapView.onResume()
        onDispose {
            mapView.onPause()
            mapView.onDetach()
        }
    }
    LaunchedEffect(fix?.ponto) {
        fix?.ponto?.let { mapView.controller.animateTo(it) }
    }

    Column(Modifier.fillMaxSize()) {
        TextButton(onClick = onVoltar, modifier = Modifier.padding(start = 8.dp)) {
            Text("Voltar")
        }
        AndroidView(
            factory = { mapView },
            modifier = Modifier.weight(1f).fillMaxWidth(),
            update = { map ->
                map.overlays.clear()
                if (nav.linha.size > 1) {
                    map.overlays.add(Polyline(map).apply {
                        setPoints(nav.linha)
                        outlinePaint.strokeWidth = 10f
                        outlinePaint.color = android.graphics.Color.parseColor("#1565C0")
                    })
                }
                destino?.let { parada ->
                    val lat = parada.lat
                    val lon = parada.lon
                    if (lat != null && lon != null) {
                        map.overlays.add(Marker(map).apply {
                            position = GeoPoint(lat, lon)
                            title = parada.nome
                            snippet = parada.enderecoCompleto()
                        })
                    }
                }
                fix?.let { localizacao ->
                    map.overlays.add(Marker(map).apply {
                        position = localizacao.ponto
                        title = "Você"
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    })
                }
                map.invalidate()
            }
        )

        ElevatedCard(Modifier.fillMaxWidth().padding(12.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    destino == null -> Text("Não há paradas pendentes.", style = MaterialTheme.typography.titleMedium)
                    nav.calculando -> Text(nav.mensagem.ifBlank { "Calculando caminho..." })
                    nav.mensagem.isNotBlank() -> Text(nav.mensagem)
                    else -> {
                        Text("Próxima parada: ${destino.nome}", style = MaterialTheme.typography.titleMedium)
                        nav.passos.getOrNull(nav.proximo)?.let { passo ->
                            Text(passo.instrucao, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                String.format(Locale("pt", "BR"), "A %.0f m", nav.distAteManobraM),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        Text(
                            String.format(
                                Locale("pt", "BR"),
                                "Rota: %.1f km · %d min",
                                nav.totalM / 1000.0,
                                (nav.totalS / 60).roundToInt()
                            ),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                OutlinedButton(onClick = { vozLigada = !vozLigada }) {
                    Text(if (vozLigada) "Desativar voz" else "Ativar voz")
                }
            }
        }
    }
}
