package com.example.rotaentregas

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONException
import java.io.IOException
import java.text.NumberFormat
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors

private enum class EstadoRota {
    PARADA,
    EM_ANDAMENTO,
    PAUSADA,
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    TelaInicial()
                }
            }
        }
    }
}

@Composable
private fun TelaInicial() {
    val context = LocalContext.current.applicationContext
    val paradas = remember { mutableStateListOf<Parada>() }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val executorRota = remember { Executors.newSingleThreadExecutor() }
    val handlerPrincipal = remember { Handler(Looper.getMainLooper()) }
    var estadoRota by remember { mutableStateOf(EstadoRota.PARADA) }
    var carregandoParadas by remember { mutableStateOf(true) }
    var erroArmazenamento by remember { mutableStateOf<String?>(null) }
    var formularioAberto by remember { mutableStateOf(false) }
    var paradaEditada by remember { mutableStateOf<Parada?>(null) }
    var paradaParaExcluir by remember { mutableStateOf<Parada?>(null) }
    var localizacaoPermitida by remember { mutableStateOf(temPermissaoLocalizacao(context)) }
    var localizacaoAtual by remember { mutableStateOf<Coordenada?>(null) }
    var precisaoGps by remember { mutableStateOf<Float?>(null) }
    var rotaCalculada by remember { mutableStateOf<RotaCalculada?>(null) }
    var calculandoRota by remember { mutableStateOf(false) }
    var erroRota by remember { mutableStateOf<String?>(null) }
    var voltarAOrigem by remember { mutableStateOf(false) }
    var dialogoPrivacidade by remember { mutableStateOf(false) }
    var autorizouServicosExternos by remember {
        mutableStateOf(preferencias.getBoolean("autorizou_servicos_rota", false))
    }
    var versaoParadas by remember { mutableStateOf(0) }
    val preferencias = remember(context) {
        context.getSharedPreferences("rota_entregas_configuracoes", Context.MODE_PRIVATE)
    }
    var consumoKmPorLitro by remember {
        mutableStateOf(preferencias.getString("consumo_km_litro", "").orEmpty())
    }
    var precoPorLitro by remember {
        mutableStateOf(preferencias.getString("preco_litro", "").orEmpty())
    }
    val permissaoLocalizacao = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { resultado ->
        localizacaoPermitida =
            resultado[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                resultado[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (!localizacaoPermitida) {
            scope.launch {
                snackbarHostState.showSnackbar("Permita o acesso à localização para calcular a rota.")
            }
        }
    }

    DisposableEffect(executorRota) {
        onDispose { executorRota.shutdownNow() }
    }

    LaunchedEffect(context) {
        try {
            paradas.addAll(carregarParadas(context))
        } catch (_: JSONException) {
            erroArmazenamento = "Não foi possível ler as paradas salvas neste celular."
        } finally {
            carregandoParadas = false
        }
    }

    DisposableEffect(localizacaoPermitida) {
        if (!localizacaoPermitida) {
            onDispose { }
        } else {
            val gerenciador =
                context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val temPrecisao = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
            val provedor = if (temPrecisao) {
                LocationManager.GPS_PROVIDER
            } else {
                LocationManager.NETWORK_PROVIDER
            }
            var atualizacoesRegistradas = false
            val ouvinte = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    localizacaoAtual = Coordenada(location.latitude, location.longitude)
                    precisaoGps = location.accuracy
                }

                @Deprecated("Deprecated in Android")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

                override fun onProviderEnabled(provider: String) = Unit

                override fun onProviderDisabled(provider: String) = Unit
            }

            try {
                gerenciador.getLastKnownLocation(provedor)?.let { location ->
                    if (System.currentTimeMillis() - location.time < 5 * 60 * 1_000L) {
                        localizacaoAtual = Coordenada(location.latitude, location.longitude)
                        precisaoGps = location.accuracy
                    }
                }
                gerenciador.requestLocationUpdates(
                    provedor,
                    5_000L,
                    10f,
                    ouvinte,
                    Looper.getMainLooper(),
                )
                atualizacoesRegistradas = true
            } catch (_: SecurityException) {
                localizacaoPermitida = false
            } catch (_: IllegalArgumentException) {
                erroRota = "O provedor de localização não está disponível neste aparelho."
            }

            onDispose {
                if (atualizacoesRegistradas) {
                    try {
                        gerenciador.removeUpdates(ouvinte)
                    } catch (_: SecurityException) {
                        localizacaoPermitida = false
                    }
                }
            }
        }
    }

    fun avisar(mensagem: String) {
        scope.launch { snackbarHostState.showSnackbar(mensagem) }
    }

    fun salvarAlteracoes() {
        salvarParadas(context, paradas.toList())
        versaoParadas += 1
        rotaCalculada = null
    }

    fun otimizarRota() {
        val origem = localizacaoAtual
        if (origem == null) {
            avisar("Aguardando uma localização GPS válida. Ative a localização e tente novamente.")
            return
        }
        if (paradas.isEmpty()) {
            avisar("Adicione ao menos uma parada antes de otimizar a rota.")
            return
        }

        val versaoSolicitada = versaoParadas
        val paradasSolicitadas = paradas.toList()
        val voltarSolicitado = voltarAOrigem
        calculandoRota = true
        erroRota = null
        rotaCalculada = null
        executorRota.execute {
            try {
                val resultado = calcularRota(origem, paradasSolicitadas, voltarSolicitado)
                handlerPrincipal.post {
                    if (versaoParadas == versaoSolicitada) {
                        rotaCalculada = resultado
                    }
                    calculandoRota = false
                }
            } catch (erro: IOException) {
                handlerPrincipal.post {
                    if (versaoParadas == versaoSolicitada) {
                        erroRota = erro.message ?: "Não foi possível acessar o serviço de rotas."
                    }
                    calculandoRota = false
                }
            } catch (erro: JSONException) {
                handlerPrincipal.post {
                    if (versaoParadas == versaoSolicitada) {
                        erroRota = "A resposta do serviço de rotas é inválida."
                    }
                    calculandoRota = false
                }
            } catch (erro: IllegalArgumentException) {
                handlerPrincipal.post {
                    if (versaoParadas == versaoSolicitada) {
                        erroRota = erro.message ?: "Não foi possível calcular a rota."
                    }
                    calculandoRota = false
                }
            }

            fun solicitarOtimizacao() {
                if (autorizouServicosExternos) {
                    otimizarRota()
                } else {
                    dialogoPrivacidade = true
                }
            }

            fun moverParadaRoteirizada(indice: Int, deslocamento: Int) {
                val rotaAtual = rotaCalculada ?: return
                val novoIndice = indice + deslocamento
                if (novoIndice !in rotaAtual.paradas.indices || calculandoRota) return

                val novaOrdem = rotaAtual.paradas.toMutableList().apply {
                    add(novoIndice, removeAt(indice))
                }
                val versaoSolicitada = versaoParadas
                calculandoRota = true
                erroRota = null
                executorRota.execute {
                    try {
                        val recalculada = recalcularRotaNaOrdem(rotaAtual, novaOrdem)
                        handlerPrincipal.post {
                            if (versaoParadas == versaoSolicitada) {
                                rotaCalculada = recalculada
                            }
                            calculandoRota = false
                        }
                    } catch (erro: IOException) {
                        handlerPrincipal.post {
                            if (versaoParadas == versaoSolicitada) {
                                erroRota = erro.message ?: "Não foi possível recalcular a rota."
                            }
                            calculandoRota = false
                        }
                    } catch (erro: JSONException) {
                        handlerPrincipal.post {
                            if (versaoParadas == versaoSolicitada) {
                                erroRota = "A resposta do serviço de rotas é inválida."
                            }
                            calculandoRota = false
                        }
                    } catch (erro: IllegalArgumentException) {
                        handlerPrincipal.post {
                            if (versaoParadas == versaoSolicitada) {
                                erroRota = erro.message ?: "Não foi possível recalcular a rota."
                            }
                            calculandoRota = false
                        }
                    }
                }
            }
        }
    }

    fun importarListaColada() {
        val texto = obterTextoDaAreaDeTransferencia(context)
        if (texto.isNullOrBlank()) {
            avisar("Copie uma lista de endereços antes de importar.")
            return
        }

        val enderecos = texto.lineSequence()
            .map(String::trim)
            .filter(String::isNotEmpty)
            .map { linha ->
                linha.replace(Regex("^(endereço|endereco|rua)\\s*:\\s*", RegexOption.IGNORE_CASE), "")
            }
            .filter(String::isNotBlank)
            .toList()

        if (enderecos.isEmpty()) {
            avisar("Nenhum endereço foi encontrado no texto copiado.")
            return
        }

        enderecos.forEach { endereco ->
            paradas.add(
                Parada(
                    id = UUID.randomUUID().toString(),
                    rua = endereco,
                ),
            )
        }
        salvarAlteracoes()
        avisar("${enderecos.size} ${if (enderecos.size == 1) "parada importada" else "paradas importadas"}.")
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            Surface(shadowElevation = 6.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = {
                            estadoRota = when (estadoRota) {
                                EstadoRota.PARADA -> EstadoRota.EM_ANDAMENTO
                                EstadoRota.EM_ANDAMENTO -> EstadoRota.PAUSADA
                                EstadoRota.PAUSADA -> EstadoRota.EM_ANDAMENTO
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                    ) {
                        Text(
                            when (estadoRota) {
                                EstadoRota.PARADA -> "Iniciar rota"
                                EstadoRota.EM_ANDAMENTO -> "Pausar"
                                EstadoRota.PAUSADA -> "Continuar"
                            },
                        )
                    }

                    if (estadoRota != EstadoRota.PARADA) {
                        OutlinedButton(
                            onClick = { estadoRota = EstadoRota.PARADA },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Finalizar")
                        }
                    }
                }
            }
        },
    ) { contentPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = 16.dp,
                end = 16.dp,
                bottom = 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Rota de Entregas",
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    Text(
                        text = when (estadoRota) {
                            EstadoRota.PARADA -> "Nenhuma rota em andamento"
                            EstadoRota.EM_ANDAMENTO -> "Rota em andamento"
                            EstadoRota.PAUSADA -> "Rota pausada"
                        },
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            item {
                Box(modifier = Modifier.fillMaxWidth().height(260.dp)) {
                    MapaRota(localizacaoAtual, rotaCalculada, Modifier.fillMaxSize())
                }
            }
            item {
                Text(
                    "© OpenStreetMap contributors · roteamento OSRM (versão de teste)",
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            item {
                if (!localizacaoPermitida) {
                    OutlinedButton(
                        onClick = {
                            permissaoLocalizacao.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION,
                                ),
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Ativar localização do celular")
                    }
                } else {
                    Text(
                        text = if (localizacaoAtual == null) {
                            "Aguardando sinal de GPS..."
                        } else {
                            "Localização ativa · precisão aproximada de " +
                                "${formatarNumero(precisaoGps?.toDouble() ?: 0.0, 0)} m"
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = voltarAOrigem,
                        onCheckedChange = { voltarAOrigem = it },
                    )
                    Text("Voltar ao ponto de saída")
                }
            }
            item {
                OutlinedTextField(
                    value = consumoKmPorLitro,
                    onValueChange = {
                        consumoKmPorLitro = it.filter { char ->
                            char.isDigit() || char == ',' || char == '.'
                        }.take(8)
                        preferencias.edit().putString("consumo_km_litro", consumoKmPorLitro).apply()
                    },
                    label = { Text("Consumo do veículo (km/L)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                OutlinedTextField(
                    value = precoPorLitro,
                    onValueChange = {
                        precoPorLitro = it.filter { char ->
                            char.isDigit() || char == ',' || char == '.'
                        }.take(8)
                        preferencias.edit().putString("preco_litro", precoPorLitro).apply()
                    },
                    label = { Text("Preço do combustível (R$/L)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Button(
                    onClick = ::solicitarOtimizacao,
                    enabled = !calculandoRota && paradas.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (calculandoRota) "Calculando melhor ordem..." else "Otimizar rota")
                }
            }
            item {
                Text(
                    text = "Nesta versão de teste, endereços e localização são consultados " +
                        "em serviços públicos do OpenStreetMap e OSRM.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            erroRota?.let { mensagem ->
                item {
                    Text(
                        text = mensagem,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            rotaCalculada?.let { rota ->
                item {
                    ResumoRota(
                        rota = rota,
                        consumoKmPorLitro = consumoKmPorLitro,
                        precoPorLitro = precoPorLitro,
                        movimentoAtivo = calculandoRota,
                        onMoverParada = ::moverParadaRoteirizada,
                    )
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Paradas (${paradas.size})", style = MaterialTheme.typography.titleLarge)
                    TextButton(
                        onClick = {
                            paradaEditada = null
                            formularioAberto = true
                        },
                    ) {
                        Text("Adicionar")
                    }
                }
            }
            item {
                OutlinedButton(
                    onClick = ::importarListaColada,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Colar lista de endereços")
                }
            }
            when {
                carregandoParadas -> item { Text("Carregando paradas...") }
                erroArmazenamento != null -> item {
                    Text(
                        text = erroArmazenamento.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                paradas.isEmpty() -> item {
                    Text(
                        text = "Nenhuma parada adicionada. Cadastre um endereço ou cole uma lista.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                else -> items(paradas, key = Parada::id) { parada ->
                    CartaoParada(
                        parada = parada,
                        onEditar = {
                            paradaEditada = parada
                            formularioAberto = true
                        },
                        onExcluir = { paradaParaExcluir = parada },
                    )
                }
            }
        }
    }

    if (formularioAberto) {
        FormularioParada(
            parada = paradaEditada,
            onFechar = {
                formularioAberto = false
                paradaEditada = null
            },
            onSalvar = { parada ->
                val indice = paradas.indexOfFirst { it.id == parada.id }
                if (indice == -1) {
                    paradas.add(parada)
                } else {
                    paradas[indice] = parada
                }
                salvarAlteracoes()
                formularioAberto = false
                paradaEditada = null
                avisar("Parada salva.")
            },
        )
    }

    if (dialogoPrivacidade) {
        AlertDialog(
            onDismissRequest = { dialogoPrivacidade = false },
            title = { Text("Uso de serviços externos") },
            text = {
                Text(
                    "Para calcular a rota, os endereços das paradas e a localização atual " +
                        "serão consultados pela internet: os endereços pelo Nominatim e as " +
                        "coordenadas pelo OSRM. " +
                        "São serviços públicos de teste; use apenas se concordar com esse compartilhamento.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        autorizouServicosExternos = true
                        preferencias.edit().putBoolean("autorizou_servicos_rota", true).apply()
                        dialogoPrivacidade = false
                        otimizarRota()
                    },
                ) {
                    Text("Concordar e otimizar")
                }
            },
            dismissButton = {
                TextButton(onClick = { dialogoPrivacidade = false }) {
                    Text("Cancelar")
                }
            },
        )
    }

    paradaParaExcluir?.let { parada ->
        AlertDialog(
            onDismissRequest = { paradaParaExcluir = null },
            title = { Text("Excluir parada?") },
            text = {
                Text("A parada ${parada.nome.ifBlank { "sem nome" }} será removida da lista.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        paradas.removeAll { it.id == parada.id }
                        salvarAlteracoes()
                        paradaParaExcluir = null
                        avisar("Parada excluída.")
                    },
                ) {
                    Text("Excluir")
                }
            },
            dismissButton = {
                TextButton(onClick = { paradaParaExcluir = null }) {
                    Text("Cancelar")
                }
            },
        )
    }
}

@Composable
private fun CartaoParada(
    parada: Parada,
    onEditar: () -> Unit,
    onExcluir: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = parada.nome.ifBlank { "Cliente sem nome" },
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = parada.enderecoCompleto(),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (parada.cep.isNotBlank()) {
                Text("CEP ${parada.cep}", style = MaterialTheme.typography.bodySmall)
            }
            if (parada.observacoes.isNotBlank()) {
                Text(
                    text = "Observações: ${parada.observacoes}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onEditar) { Text("Editar") }
                TextButton(onClick = onExcluir) { Text("Excluir") }
            }
        }
    }
}

@Composable
private fun ResumoRota(
    rota: RotaCalculada,
    consumoKmPorLitro: String,
    precoPorLitro: String,
    movimentoAtivo: Boolean,
    onMoverParada: (Int, Int) -> Unit,
) {
    val consumo = consumoKmPorLitro.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }
    val preco = precoPorLitro.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }
    val custo = if (consumo != null && preco != null) {
        rota.distanciaKm / consumo * preco
    } else {
        null
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Rota otimizada", style = MaterialTheme.typography.titleLarge)
            Text("Distância total: ${formatarNumero(rota.distanciaKm)} km")
            Text("Tempo estimado: ${formatarTempo(rota.duracaoMinutos)}")
            Text(
                text = custo?.let {
                    "Combustível estimado: ${NumberFormat.getCurrencyInstance(Locale("pt", "BR")).format(it)}"
                } ?: "Informe consumo e preço por litro para estimar o combustível.",
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text("Ordem sugerida", style = MaterialTheme.typography.titleMedium)
            rota.paradas.forEachIndexed { index, parada ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${index + 1}. ${parada.parada.nome.ifBlank { "Cliente sem nome" }} — " +
                            parada.parada.enderecoCompleto(),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = { onMoverParada(index, -1) },
                        enabled = index > 0 && !movimentoAtivo,
                    ) {
                        Text("↑")
                    }
                    TextButton(
                        onClick = { onMoverParada(index, 1) },
                        enabled = index < rota.paradas.lastIndex && !movimentoAtivo,
                    ) {
                        Text("↓")
                    }
                }
            }
        }
    }
}

@Composable
private fun FormularioParada(
    parada: Parada?,
    onFechar: () -> Unit,
    onSalvar: (Parada) -> Unit,
) {
    val context = LocalContext.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    val handler = remember { Handler(Looper.getMainLooper()) }
    var nome by remember(parada?.id) { mutableStateOf(parada?.nome.orEmpty()) }
    var cep by remember(parada?.id) { mutableStateOf(parada?.cep.orEmpty()) }
    var rua by remember(parada?.id) { mutableStateOf(parada?.rua.orEmpty()) }
    var numero by remember(parada?.id) { mutableStateOf(parada?.numero.orEmpty()) }
    var complemento by remember(parada?.id) { mutableStateOf(parada?.complemento.orEmpty()) }
    var bairro by remember(parada?.id) { mutableStateOf(parada?.bairro.orEmpty()) }
    var cidade by remember(parada?.id) { mutableStateOf(parada?.cidade.orEmpty()) }
    var estado by remember(parada?.id) { mutableStateOf(parada?.estado.orEmpty()) }
    var observacoes by remember(parada?.id) { mutableStateOf(parada?.observacoes.orEmpty()) }
    var consultandoCep by remember { mutableStateOf(false) }
    var cepConsultado by remember { mutableStateOf("") }
    var mensagemFormulario by remember { mutableStateOf<String?>(null) }

    DisposableEffect(executor) {
        onDispose { executor.shutdownNow() }
    }

    fun consultarCep() {
        val cepLimpo = cep.filter(Char::isDigit)
        if (cepLimpo.length != 8) {
            mensagemFormulario = "Digite um CEP com 8 números."
            return
        }

        cepConsultado = cepLimpo
        consultandoCep = true
        mensagemFormulario = null
        executor.execute {
            try {
                val endereco = consultarViaCep(cepLimpo)
                handler.post {
                    rua = endereco.rua
                    bairro = endereco.bairro
                    cidade = endereco.cidade
                    estado = endereco.estado
                    consultandoCep = false
                }
            } catch (_: IOException) {
                handler.post {
                    mensagemFormulario = "Não foi possível consultar o CEP. Verifique a internet ou digite o endereço."
                    consultandoCep = false
                }
            } catch (_: JSONException) {
                handler.post {
                    mensagemFormulario = "A resposta do serviço de CEP está inválida. Digite o endereço manualmente."
                    consultandoCep = false
                }
            } catch (erro: IllegalArgumentException) {
                handler.post {
                    mensagemFormulario = erro.message ?: "CEP não encontrado. Digite o endereço manualmente."
                    consultandoCep = false
                }
            }
        }
    }

    LaunchedEffect(cep) {
        val cepLimpo = cep.filter(Char::isDigit)
        if (cepLimpo.length == 8 && cepLimpo != cepConsultado) {
            delay(500)
            if (!consultandoCep) consultarCep()
        }
    }

    fun colarDados(context: Context) {
        val texto = obterTextoDaAreaDeTransferencia(context)
        if (texto.isNullOrBlank()) {
            mensagemFormulario = "A área de transferência está vazia."
            return
        }

        val dados = interpretarDadosColados(texto)
        if (!dados.encontrouDados) {
            mensagemFormulario = "Não reconheci os campos. Confira o texto e preencha manualmente."
            return
        }

        nome = dados.nome.ifBlank { nome }
        cep = dados.cep.ifBlank { cep }
        rua = dados.rua.ifBlank { rua }
        numero = dados.numero.ifBlank { numero }
        complemento = dados.complemento.ifBlank { complemento }
        bairro = dados.bairro.ifBlank { bairro }
        cidade = dados.cidade.ifBlank { cidade }
        estado = dados.estado.ifBlank { estado }
        observacoes = dados.observacoes.ifBlank { observacoes }
        mensagemFormulario = "Dados preenchidos. Revise antes de salvar."
    }

    AlertDialog(
        onDismissRequest = onFechar,
        title = { Text(if (parada == null) "Nova parada" else "Editar parada") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = { colarDados(context) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Colar dados")
                }
                CampoParada("Nome do cliente", nome, { nome = it })
                OutlinedTextField(
                    value = cep,
                    onValueChange = { cep = it.filter(Char::isDigit).take(8) },
                    label = { Text("CEP") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
                    onClick = ::consultarCep,
                    enabled = !consultandoCep,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (consultandoCep) "Consultando CEP..." else "Buscar endereço pelo CEP")
                }
                Text(
                    "O CEP digitado é consultado no serviço ViaCEP pela internet.",
                    style = MaterialTheme.typography.bodySmall,
                )
                CampoParada("Rua", rua, { rua = it })
                CampoParada("Número", numero, { numero = it })
                CampoParada("Complemento", complemento, { complemento = it })
                CampoParada("Bairro", bairro, { bairro = it })
                CampoParada("Cidade", cidade, { cidade = it })
                CampoParada("Estado (UF)", estado, { estado = it })
                CampoParada("Observações", observacoes, { observacoes = it }, singleLine = false)
                mensagemFormulario?.let { mensagem ->
                    Text(
                        text = mensagem,
                        color = if (mensagem.startsWith("Não") || mensagem.startsWith("A área")) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = rua.isNotBlank(),
                onClick = {
                    onSalvar(
                        Parada(
                            id = parada?.id ?: UUID.randomUUID().toString(),
                            nome = nome.trim(),
                            cep = cep.trim(),
                            rua = rua.trim(),
                            numero = numero.trim(),
                            complemento = complemento.trim(),
                            bairro = bairro.trim(),
                            cidade = cidade.trim(),
                            estado = estado.trim().uppercase(),
                            observacoes = observacoes.trim(),
                        ),
                    )
                },
            ) {
                Text("Salvar")
            }
        },
        dismissButton = {
            TextButton(onClick = onFechar) { Text("Cancelar") }
        },
    )
}

@Composable
private fun CampoParada(
    rotulo: String,
    valor: String,
    aoAlterar: (String) -> Unit,
    singleLine: Boolean = true,
) {
    OutlinedTextField(
        value = valor,
        onValueChange = aoAlterar,
        label = { Text(rotulo) },
        singleLine = singleLine,
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun obterTextoDaAreaDeTransferencia(context: Context): String? {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip: ClipData = clipboard.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    return clip.getItemAt(0).coerceToText(context)?.toString()
}

private fun temPermissaoLocalizacao(context: Context): Boolean =
    ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED

private fun formatarNumero(valor: Double, casasDecimais: Int = 1): String =
    NumberFormat.getNumberInstance(Locale("pt", "BR")).apply {
        maximumFractionDigits = casasDecimais
        minimumFractionDigits = 0
    }.format(valor)

private fun formatarTempo(minutos: Double): String {
    val total = minutos.toInt()
    val horas = total / 60
    val minutosRestantes = total % 60
    return if (horas > 0) {
        "$horas h $minutosRestantes min"
    } else {
        "${total.coerceAtLeast(1)} min"
    }
}

private data class DadosColados(
    val nome: String = "",
    val cep: String = "",
    val rua: String = "",
    val numero: String = "",
    val complemento: String = "",
    val bairro: String = "",
    val cidade: String = "",
    val estado: String = "",
    val observacoes: String = "",
    val encontrouDados: Boolean = false,
)

private fun interpretarDadosColados(texto: String): DadosColados {
    val campos = mutableMapOf<String, String>()
    texto.lineSequence().forEach { linha ->
        val separador = linha.indexOf(':')
        if (separador > 0) {
            val chave = linha.substring(0, separador).trim().lowercase()
            val valor = linha.substring(separador + 1).trim()
            campos[chave] = valor
        }
    }

    fun campo(vararg chaves: String): String =
        chaves.firstNotNullOfOrNull { campos[it] }.orEmpty()

    val cep = campo("cep").ifBlank {
        Regex("\\b\\d{5}-?\\d{3}\\b").find(texto)?.value.orEmpty()
    }
    val rua = campo("rua", "endereço", "endereco", "logradouro").ifBlank {
        if (campos.isEmpty()) texto.trim() else ""
    }

    return DadosColados(
        nome = campo("nome", "cliente", "nome do cliente"),
        cep = cep.filter(Char::isDigit).take(8),
        rua = rua,
        numero = campo("número", "numero"),
        complemento = campo("complemento"),
        bairro = campo("bairro"),
        cidade = campo("cidade", "município", "municipio"),
        estado = campo("estado", "uf"),
        observacoes = campo("observações", "observacoes", "obs"),
        encontrouDados = campos.isNotEmpty() || texto.isNotBlank(),
    )
}
