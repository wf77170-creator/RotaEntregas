package com.example.rotaentregas

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun TelaRota(vm: ParadasViewModel, onVoltar: () -> Unit) {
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

    var posicao by remember { mutableStateOf<GeoPoint?>(null) }
    DisposableEffect(temPermissao) {
        if (!temPermissao) return@DisposableEffect onDispose { }
        val gerente = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val ouvinte = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                posicao = GeoPoint(location.latitude, location.longitude)
            }
        }
        try {
            posicao = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .mapNotNull { gerente.getLastKnownLocation(it) }
                .maxByOrNull { it.time }
                ?.let { GeoPoint(it.latitude, it.longitude) }
            gerente.requestLocationUpdates(LocationManager.GPS_PROVIDER, 3000L, 5f, ouvinte)
        } catch (e: Exception) {
            // sem GPS disponível: o aviso aparece ao calcular a rota
        }
        onDispose { gerente.removeUpdates(ouvinte) }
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
            controller.setZoom(14.0)
            controller.setCenter(GeoPoint(-23.5505, -46.6333))
        }
    }
    DisposableEffect(Unit) {
        mapView.onResume()
        onDispose {
            mapView.onPause()
            mapView.onDetach()
        }
    }

    var centralizou by remember { mutableStateOf(false) }
    LaunchedEffect(posicao) {
        val p = posicao
        if (p != null && !centralizou && vm.resultado == null) {
            mapView.controller.setZoom(16.0)
            mapView.controller.setCenter(p)
            centralizou = true
        }
    }
    LaunchedEffect(vm.resultado) {
        vm.resultado?.let { r ->
            if (r.pontos.size > 1) {
                mapView.zoomToBoundingBox(BoundingBox.fromGeoPoints(r.pontos), true, 120)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TextButton(onClick = onVoltar, modifier = Modifier.padding(start = 8.dp)) { Text("Voltar") }

        AndroidView(
            factory = { mapView },
            modifier = Modifier.weight(1f).fillMaxWidth(),
            update = { map ->
                map.overlays.clear()

                vm.resultado?.let { r ->
                    val linha = Polyline(map).apply {
                        setPoints(r.pontos)
                        outlinePaint.strokeWidth = 12f
                        outlinePaint.color = android.graphics.Color.parseColor("#1565C0")
                    }
                    map.overlays.add(linha)
                }

                vm.paradas.forEachIndexed { i, p ->
                    val lat = p.lat
                    val lon = p.lon
                    if (lat != null && lon != null) {
                        map.overlays.add(Marker(map).apply {
                            position = GeoPoint(lat, lon)
                            title = "${i + 1}. ${p.nome}"
                            snippet = p.enderecoCompleto()
                            icon = marcadorNumerado(context, i + 1)
                            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        })
                    }
                }

                posicao?.let { pos ->
                    map.overlays.add(Marker(map).apply {
                        position = pos
                        title = "Você"
                        icon = ContextCompat.getDrawable(context, R.drawable.ic_motorcycle)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    })
                }
                map.invalidate()
            }
        )

        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = vm.consumoKmL,
                    onValueChange = { vm.consumoKmL = it },
                    label = { Text("Consumo (km/l)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = vm.precoLitro,
                    onValueChange = { vm.precoLitro = it },
                    label = { Text("Preço do litro (R$)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Button(
                onClick = { vm.calcularRota(posicao) },
                enabled = !vm.calculando,
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) { Text(if (vm.calculando) "Calculando..." else "Calcular melhor rota") }

            if (vm.mensagem.isNotBlank()) Text(vm.mensagem)

            vm.resultado?.let { r ->
                val km = r.distanciaM / 1000.0
                val minutos = (r.duracaoS / 60).roundToInt()
                val consumo = vm.consumoKmL.replace(',', '.').toDoubleOrNull()
                val preco = vm.precoLitro.replace(',', '.').toDoubleOrNull()

                Text(
                    String.format(Locale("pt", "BR"), "%.1f km · %d min", km, minutos),
                    style = MaterialTheme.typography.titleMedium
                )
                if (consumo != null && consumo > 0 && preco != null) {
                    val litros = km / consumo
                    Text(String.format(Locale("pt", "BR"), "Gasto estimado: %.2f L · R$ %.2f", litros, litros * preco))
                }
                Text(
                    "Sequência das entregas",
                    style = MaterialTheme.typography.titleSmall
                )
                Column(modifier = Modifier.heightIn(max = 110.dp).verticalScroll(rememberScrollState())) {
                    vm.paradas.forEachIndexed { i, p ->
                        Text("${i + 1}. ${p.nome.ifBlank { p.enderecoCompleto() }}")
                    }
                }
            }
        }
    }
}

private fun marcadorNumerado(context: Context, numero: Int): BitmapDrawable {
    val tamanho = (40 * context.resources.displayMetrics.density).toInt().coerceAtLeast(40)
    val bitmap = Bitmap.createBitmap(tamanho, tamanho, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val centro = tamanho / 2f
    val raio = tamanho * 0.46f
    val densidade = context.resources.displayMetrics.density
    val circulo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.parseColor("#1565C0")
        style = Paint.Style.FILL
    }
    canvas.drawCircle(centro, centro, raio, circulo)
    circulo.color = android.graphics.Color.WHITE
    circulo.style = Paint.Style.STROKE
    circulo.strokeWidth = 2.5f * densidade
    canvas.drawCircle(centro, centro, raio - circulo.strokeWidth / 2f, circulo)

    val texto = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textAlign = Paint.Align.CENTER
        textSize = tamanho * if (numero < 10) 0.52f else 0.4f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val baseline = centro - (texto.ascent() + texto.descent()) / 2f
    canvas.drawText(numero.toString(), centro, baseline, texto)
    return BitmapDrawable(context.resources, bitmap)
}
