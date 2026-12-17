package br.com.raevan.familialm.nucleo.assistente

import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import br.com.raevan.familialm.R
import br.com.raevan.familialm.apresentacao.assistente.EvAssistActivity

/**
 * Bloco na Barra Rápida / Central de Controle do Android ("✨ Ev IA").
 * Permite chamar o Overlay Flutuante de Voz da Ev com 1 toque de cima de qualquer aplicativo.
 */
class EvQuickSettingsTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            val escutaAtiva = PreferenciasAssistenteEv.obter(this@EvQuickSettingsTileService).servicoEscutaRodando
            label = "Ev IA"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = if (escutaAtiva) "Oi Ev ativo" else "Toque p/ falar"
            }
            state = if (escutaAtiva) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val intent = Intent(this, EvAssistActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(EvAssistActivity.EXTRA_ORIGEM_ACIONAMENTO, "quick_settings_tile")
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                4101,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        fun solicitarFixarNaBarraRapida(context: Context, aoResultado: (String) -> Unit) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val sbm = context.getSystemService(StatusBarManager::class.java)
                if (sbm == null) {
                    aoResultado("Abra a Barra Rápida do Android e adicione o bloco 'Ev IA'.")
                    return
                }
                sbm.requestAddTileService(
                    ComponentName(context, EvQuickSettingsTileService::class.java),
                    "Ev IA",
                    Icon.createWithResource(context, R.drawable.ic_ev_mic_tile),
                    context.mainExecutor
                ) { codigo ->
                    val msg = when (codigo) {
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                            "✨ Bloco 'Ev IA' adicionado na Barra Rápida do Android!"
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                            "✅ O bloco 'Ev IA' já está na sua Barra Rápida!"
                        else ->
                            "Você também pode editar a Barra Rápida do Android e arrastar o bloco 'Ev IA'."
                    }
                    aoResultado(msg)
                }
            } else {
                aoResultado("Deslize a barra de notificações do Android, toque no lápis (Editar) e arraste o bloco 'Ev IA'!")
            }
        }
    }
}
