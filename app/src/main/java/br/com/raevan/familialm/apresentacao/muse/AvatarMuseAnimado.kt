package br.com.raevan.familialm.apresentacao.muse

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.raevan.familialm.dominio.modelos.ConfigAvatarMuse
import br.com.raevan.familialm.dominio.modelos.EscopoMuse
import br.com.raevan.familialm.dominio.modelos.EstadoAnimacaoAvatar
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

fun parseHexColorSeguro(hex: String, padrao: Color): Color {
    return try {
        val limpo = hex.trim().removePrefix("#")
        when (limpo.length) {
            6 -> Color(("FF$limpo").toLong(16))
            8 -> Color(limpo.toLong(16))
            else -> padrao
        }
    } catch (_: Exception) {
        padrao
    }
}

@Composable
fun AvatarMuseAnimado(
    config: ConfigAvatarMuse,
    estado: EstadoAnimacaoAvatar = EstadoAnimacaoAvatar.IDLE,
    tamanho: Dp = 110.dp,
    modifier: Modifier = Modifier
) {
    val corPrimaria = remember(config.corPrincipal) {
        parseHexColorSeguro(config.corPrincipal, Color(0xFF10B981))
    }
    val corSecundaria = remember(config.corSecundaria) {
        parseHexColorSeguro(config.corSecundaria, Color(0xFF3B82F6))
    }

    val transicao = rememberInfiniteTransition(label = "muse_avatar")
    val flutuacao by transicao.animateFloat(
        initialValue = -4f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "flutuacao"
    )
    val pulso by transicao.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.14f,
        animationSpec = infiniteRepeatable(
            animation = tween(850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulso"
    )
    val cicloPiscar by transicao.animateFloat(
        initialValue = 0f,
        targetValue = 100f,
        animationSpec = infiniteRepeatable(
            animation = tween(3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "piscar"
    )
    val bocaFala by transicao.animateFloat(
        initialValue = 0.2f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(220, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "boca"
    )

    val piscando = cicloPiscar > 93f && estado != EstadoAnimacaoAvatar.OUVINDO

    Canvas(modifier = modifier.size(tamanho)) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f + flutuacao
        val r = (minOf(w, h) * 0.33f)

        // Aura luminosa & Ondas de Voz quando ouvindo/falando
        val raioAura = if (estado == EstadoAnimacaoAvatar.OUVINDO || estado == EstadoAnimacaoAvatar.FALANDO) {
            r * 1.38f * pulso
        } else {
            r * 1.22f
        }
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(corPrimaria.copy(alpha = 0.30f), Color.Transparent),
                center = Offset(cx, cy),
                radius = raioAura
            ),
            radius = raioAura,
            center = Offset(cx, cy)
        )

        if (estado == EstadoAnimacaoAvatar.OUVINDO) {
            drawCircle(
                color = corSecundaria.copy(alpha = 0.45f),
                radius = r * 1.28f * pulso,
                center = Offset(cx, cy),
                style = Stroke(width = 3.dp.toPx())
            )
        }

        // Orelhinhas / Asinhas por Espécie
        when (config.especie) {
            "raposinha", "gatinho" -> {
                val orelhaEsq = Path().apply {
                    moveTo(cx - r * 0.78f, cy - r * 0.35f)
                    lineTo(cx - r * 0.92f, cy - r * 1.18f)
                    lineTo(cx - r * 0.22f, cy - r * 0.82f)
                    close()
                }
                val orelhaDir = Path().apply {
                    moveTo(cx + r * 0.78f, cy - r * 0.35f)
                    lineTo(cx + r * 0.92f, cy - r * 1.18f)
                    lineTo(cx + r * 0.22f, cy - r * 0.82f)
                    close()
                }
                drawPath(orelhaEsq, color = corPrimaria)
                drawPath(orelhaDir, color = corPrimaria)
                val corInterna = if (config.especie == "gatinho") Color(0xFFF9A8D4) else Color(0xFFFFEDD5)
                drawCircle(corInterna, radius = r * 0.16f, center = Offset(cx - r * 0.62f, cy - r * 0.78f))
                drawCircle(corInterna, radius = r * 0.16f, center = Offset(cx + r * 0.62f, cy - r * 0.78f))
            }
            "corujinha" -> {
                drawOval(
                    color = corSecundaria,
                    topLeft = Offset(cx - r * 1.18f, cy - r * 0.25f),
                    size = Size(r * 0.42f, r * 0.78f)
                )
                drawOval(
                    color = corSecundaria,
                    topLeft = Offset(cx + r * 0.76f, cy - r * 0.25f),
                    size = Size(r * 0.42f, r * 0.78f)
                )
            }
            "orbe_magico" -> {
                drawOval(
                    color = corSecundaria.copy(alpha = 0.65f),
                    topLeft = Offset(cx - r * 1.25f, cy - r * 0.35f),
                    size = Size(r * 2.5f, r * 0.7f),
                    style = Stroke(width = 2.5.dp.toPx())
                )
            }
        }

        // Corpo / Cabeça Principal
        val pincelCorpo = Brush.linearGradient(
            colors = listOf(corPrimaria, corSecundaria),
            start = Offset(cx - r, cy - r),
            end = Offset(cx + r, cy + r)
        )
        when (config.especie) {
            "robozinho" -> {
                drawRoundRect(
                    brush = pincelCorpo,
                    topLeft = Offset(cx - r, cy - r * 0.88f),
                    size = Size(r * 2f, r * 1.76f),
                    cornerRadius = CornerRadius(r * 0.55f, r * 0.55f)
                )
                drawRoundRect(
                    color = Color(0xFF0F172A),
                    topLeft = Offset(cx - r * 0.74f, cy - r * 0.48f),
                    size = Size(r * 1.48f, r * 0.92f),
                    cornerRadius = CornerRadius(r * 0.32f, r * 0.32f)
                )
            }
            "fantasminha" -> {
                drawRoundRect(
                    brush = pincelCorpo,
                    topLeft = Offset(cx - r * 0.88f, cy - r * 0.95f),
                    size = Size(r * 1.76f, r * 1.85f),
                    cornerRadius = CornerRadius(r * 0.88f, r * 0.88f)
                )
            }
            else -> {
                drawCircle(brush = pincelCorpo, radius = r, center = Offset(cx, cy))
                if (config.especie == "corujinha" || config.especie == "raposinha") {
                    drawCircle(
                        color = Color.White.copy(alpha = 0.22f),
                        radius = r * 0.62f,
                        center = Offset(cx, cy + r * 0.22f)
                    )
                }
            }
        }

        // Bochechas fofinhas rosadas
        drawCircle(
            color = Color(0xFFF472B6).copy(alpha = 0.55f),
            radius = r * 0.14f,
            center = Offset(cx - r * 0.52f, cy + r * 0.16f)
        )
        drawCircle(
            color = Color(0xFFF472B6).copy(alpha = 0.55f),
            radius = r * 0.14f,
            center = Offset(cx + r * 0.52f, cy + r * 0.16f)
        )

        // Olhinhos expressivos
        val olhoY = if (estado == EstadoAnimacaoAvatar.PENSANDO) cy - r * 0.20f else cy - r * 0.10f
        val olhoXOffset = r * 0.36f
        val corOlhoBase = if (config.especie == "robozinho") Color(0xFF38BDF8) else Color(0xFF1E293B)

        if (piscando || estado == EstadoAnimacaoAvatar.COMEMORANDO || config.olhos == "felizes") {
            drawArc(
                color = if (config.especie == "robozinho") Color(0xFF38BDF8) else Color.White,
                startAngle = 200f,
                sweepAngle = 140f,
                useCenter = false,
                topLeft = Offset(cx - olhoXOffset - r * 0.16f, olhoY - r * 0.12f),
                size = Size(r * 0.32f, r * 0.26f),
                style = Stroke(width = 3.dp.toPx())
            )
            drawArc(
                color = if (config.especie == "robozinho") Color(0xFF38BDF8) else Color.White,
                startAngle = 200f,
                sweepAngle = 140f,
                useCenter = false,
                topLeft = Offset(cx + olhoXOffset - r * 0.16f, olhoY - r * 0.12f),
                size = Size(r * 0.32f, r * 0.26f),
                style = Stroke(width = 3.dp.toPx())
            )
        } else {
            val raioOlho = if (estado == EstadoAnimacaoAvatar.OUVINDO) r * 0.20f else r * 0.17f
            listOf(cx - olhoXOffset, cx + olhoXOffset).forEach { ox ->
                drawCircle(color = Color.White, radius = raioOlho * 1.15f, center = Offset(ox, olhoY))
                drawCircle(color = corOlhoBase, radius = raioOlho, center = Offset(ox, olhoY))
                // Duplo brilhinho kawaii
                drawCircle(
                    color = Color.White,
                    radius = raioOlho * 0.38f,
                    center = Offset(ox - raioOlho * 0.28f, olhoY - raioOlho * 0.28f)
                )
                if (config.olhos == "estrelinhas") {
                    drawCircle(
                        color = Color(0xFFFBBF24),
                        radius = raioOlho * 0.26f,
                        center = Offset(ox + raioOlho * 0.25f, olhoY + raioOlho * 0.22f)
                    )
                }
            }
        }

        // Bico de corujinha / Bigodinhos de gatinho / Boquinha animada
        if (config.especie == "corujinha") {
            val bico = Path().apply {
                moveTo(cx - r * 0.12f, cy + r * 0.05f)
                lineTo(cx + r * 0.12f, cy + r * 0.05f)
                lineTo(cx, cy + r * 0.24f)
                close()
            }
            drawPath(bico, color = Color(0xFFF59E0B))
        }

        if (config.especie == "gatinho") {
            val corBigode = Color.White.copy(alpha = 0.8f)
            drawLine(corBigode, Offset(cx - r * 0.55f, cy + r * 0.12f), Offset(cx - r * 0.92f, cy + r * 0.06f), 2f)
            drawLine(corBigode, Offset(cx - r * 0.55f, cy + r * 0.22f), Offset(cx - r * 0.92f, cy + r * 0.26f), 2f)
            drawLine(corBigode, Offset(cx + r * 0.55f, cy + r * 0.12f), Offset(cx + r * 0.92f, cy + r * 0.06f), 2f)
            drawLine(corBigode, Offset(cx + r * 0.55f, cy + r * 0.22f), Offset(cx + r * 0.92f, cy + r * 0.26f), 2f)
        }

        val bocaY = cy + r * 0.28f
        if (estado == EstadoAnimacaoAvatar.FALANDO) {
            val altBoca = r * 0.14f + (r * 0.18f * bocaFala)
            drawOval(
                color = Color.White,
                topLeft = Offset(cx - r * 0.18f, bocaY - altBoca / 2f),
                size = Size(r * 0.36f, altBoca)
            )
        } else {
            drawArc(
                color = Color.White,
                startAngle = 20f,
                sweepAngle = 140f,
                useCenter = false,
                topLeft = Offset(cx - r * 0.20f, bocaY - r * 0.10f),
                size = Size(r * 0.40f, r * 0.22f),
                style = Stroke(width = 2.8.dp.toPx())
            )
        }

        // Acessórios personalizáveis
        when (config.acessorio) {
            "oculos_nerd" -> {
                val corAro = Color(0xFF0F172A)
                drawCircle(corAro, radius = r * 0.26f, center = Offset(cx - olhoXOffset, olhoY), style = Stroke(width = 2.8.dp.toPx()))
                drawCircle(corAro, radius = r * 0.26f, center = Offset(cx + olhoXOffset, olhoY), style = Stroke(width = 2.8.dp.toPx()))
                drawLine(corAro, Offset(cx - olhoXOffset + r * 0.26f, olhoY), Offset(cx + olhoXOffset - r * 0.26f, olhoY), strokeWidth = 2.8.dp.toPx())
            }
            "coroa" -> {
                val coroa = Path().apply {
                    moveTo(cx - r * 0.48f, cy - r * 0.92f)
                    lineTo(cx - r * 0.38f, cy - r * 1.32f)
                    lineTo(cx - r * 0.12f, cy - r * 1.06f)
                    lineTo(cx, cy - r * 1.40f)
                    lineTo(cx + r * 0.12f, cy - r * 1.06f)
                    lineTo(cx + r * 0.38f, cy - r * 1.32f)
                    lineTo(cx + r * 0.48f, cy - r * 0.92f)
                    close()
                }
                drawPath(coroa, color = Color(0xFFFBBF24))
            }
            "fones_ouvido" -> {
                drawArc(
                    color = Color(0xFF1E293B),
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(cx - r * 1.08f, cy - r * 1.08f),
                    size = Size(r * 2.16f, r * 2.0f),
                    style = Stroke(width = 4.dp.toPx())
                )
                drawRoundRect(
                    color = corSecundaria,
                    topLeft = Offset(cx - r * 1.22f, cy - r * 0.25f),
                    size = Size(r * 0.28f, r * 0.56f),
                    cornerRadius = CornerRadius(8f, 8f)
                )
                drawRoundRect(
                    color = corSecundaria,
                    topLeft = Offset(cx + r * 0.94f, cy - r * 0.25f),
                    size = Size(r * 0.28f, r * 0.56f),
                    cornerRadius = CornerRadius(8f, 8f)
                )
            }
            "chapeu_mago" -> {
                val chapeu = Path().apply {
                    moveTo(cx - r * 0.65f, cy - r * 0.85f)
                    lineTo(cx, cy - r * 1.58f)
                    lineTo(cx + r * 0.65f, cy - r * 0.85f)
                    close()
                }
                drawPath(chapeu, color = Color(0xFF6D28D9))
            }
            "lacinho" -> {
                drawCircle(Color(0xFFEC4899), radius = r * 0.16f, center = Offset(cx + r * 0.36f, cy - r * 0.92f))
                drawCircle(Color(0xFFEC4899), radius = r * 0.16f, center = Offset(cx + r * 0.64f, cy - r * 0.92f))
                drawCircle(Color(0xFFF9A8D4), radius = r * 0.08f, center = Offset(cx + r * 0.50f, cy - r * 0.92f))
            }
            "antena_luminosa" -> {
                drawLine(Color(0xFF94A3B8), Offset(cx, cy - r * 0.90f), Offset(cx, cy - r * 1.28f), strokeWidth = 3.dp.toPx())
                drawCircle(Color(0xFF38BDF8), radius = r * 0.14f * pulso, center = Offset(cx, cy - r * 1.32f))
            }
        }

        // Estrelinhas orbitando ao pensar ou comemorar
        if (estado == EstadoAnimacaoAvatar.PENSANDO || estado == EstadoAnimacaoAvatar.COMEMORANDO) {
            for (i in 0..2) {
                val ang = ((cicloPiscar / 100f) * 2f * PI + i * 2.1).toFloat()
                val sx = cx + cos(ang) * r * 1.22f
                val sy = cy + sin(ang) * r * 1.22f
                drawCircle(color = Color(0xFFFBBF24), radius = r * 0.09f, center = Offset(sx, sy))
            }
        }
    }
}

@Composable
fun PersonalizadorAvatarMuse(
    escopo: EscopoMuse,
    nomeAtual: String,
    avatarAtual: ConfigAvatarMuse,
    salvando: Boolean,
    aoSalvar: (novoNome: String, novoAvatar: ConfigAvatarMuse) -> Unit
) {
    var nome by remember(escopo, nomeAtual) { mutableStateOf(nomeAtual) }
    var cfg by remember(escopo, avatarAtual) { mutableStateOf(avatarAtual) }
    var estadoPreview by remember { mutableStateOf(EstadoAnimacaoAvatar.IDLE) }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (escopo == EscopoMuse.PESSOAL) "🎨 Personalizar Meu Muse Pessoal" else "🎨 Personalizar Mascote da Casa",
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    AvatarMuseAnimado(config = cfg, estado = estadoPreview, tamanho = 130.dp)
                    Spacer(Modifier.height(6.dp))
                    Text(nome.ifBlank { "Muse" }, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        EstadoAnimacaoAvatar.entries.forEach { st ->
                            FilterChip(
                                selected = estadoPreview == st,
                                onClick = { estadoPreview = st },
                                label = { Text(st.name.lowercase(), fontSize = 11.sp) }
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = nome,
                onValueChange = { nome = it },
                label = { Text("Nome do Mascote Muse") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Text("Espécie Fofinha", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ConfigAvatarMuse.ESPECIES_DISPONIVEIS.forEach { (id, rotulo) ->
                    FilterChip(
                        selected = cfg.especie == id,
                        onClick = { cfg = cfg.copy(especie = id) },
                        label = { Text(rotulo) }
                    )
                }
            }

            Text("Paleta de Cores", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ConfigAvatarMuse.PALETAS_CORES.forEach { (_, c1, c2) ->
                    val selecionada = cfg.corPrincipal.equals(c1, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        parseHexColorSeguro(c1, Color.Green),
                                        parseHexColorSeguro(c2, Color.Blue)
                                    )
                                )
                            )
                            .border(
                                width = if (selecionada) 3.dp else 1.dp,
                                color = if (selecionada) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                shape = CircleShape
                            )
                            .clickable { cfg = cfg.copy(corPrincipal = c1, corSecundaria = c2) }
                    )
                }
            }

            Text("Olhinhos", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ConfigAvatarMuse.OLHOS_DISPONIVEIS.forEach { (id, rotulo) ->
                    FilterChip(
                        selected = cfg.olhos == id,
                        onClick = { cfg = cfg.copy(olhos = id) },
                        label = { Text(rotulo) }
                    )
                }
            }

            Text("Acessório", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ConfigAvatarMuse.ACESSORIOS_DISPONIVEIS.forEach { (id, rotulo) ->
                    FilterChip(
                        selected = cfg.acessorio == id,
                        onClick = { cfg = cfg.copy(acessorio = id) },
                        label = { Text(rotulo) }
                    )
                }
            }

            Button(
                onClick = { aoSalvar(nome.trim().ifBlank { "Muse" }, cfg) },
                enabled = !salvando,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (salvando) "Salvando..." else "💾 Salvar Avatar Personalizado")
            }
        }
    }
}
