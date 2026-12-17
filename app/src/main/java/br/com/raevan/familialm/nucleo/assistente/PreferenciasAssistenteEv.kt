package br.com.raevan.familialm.nucleo.assistente

import android.content.Context
import br.com.raevan.familialm.dominio.modelos.EscopoMuse
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ConfigAssistenteEv(
    val wakeWordManualAtivo: Boolean = false,
    val autoAtivarNoCarregador: Boolean = false,
    val autoAtivarNoBluetooth: Boolean = false,
    val preferirWhisperPrivado: Boolean = true,
    val responderPorVoz: Boolean = true,
    val escopoPadrao: EscopoMuse = EscopoMuse.FAMILIA,
    val servicoEscutaRodando: Boolean = false,
    val overlayAbertoAgora: Boolean = false
)

object PreferenciasAssistenteEv {
    private const val PREFS_NAME = "ev_assistente_nativo_prefs"
    private const val KEY_WAKE_MANUAL = "wake_word_manual_ativo"
    private const val KEY_AUTO_CARREGADOR = "auto_ativar_carregador"
    private const val KEY_AUTO_BLUETOOTH = "auto_ativar_bluetooth"
    private const val KEY_WHISPER_PRIVADO = "preferir_whisper_privado"
    private const val KEY_RESPONDER_VOZ = "responder_por_voz"
    private const val KEY_ESCOPO_PADRAO = "escopo_padrao"

    private val _estado = MutableStateFlow(ConfigAssistenteEv())
    val estado: StateFlow<ConfigAssistenteEv> = _estado.asStateFlow()

    @Volatile
    private var inicializado = false

    fun inicializar(context: Context): ConfigAssistenteEv {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val escopoSalvo = EscopoMuse.deValor(prefs.getString(KEY_ESCOPO_PADRAO, "familia"))
        val atual = _estado.value
        val carregado = atual.copy(
            wakeWordManualAtivo = prefs.getBoolean(KEY_WAKE_MANUAL, false),
            autoAtivarNoCarregador = prefs.getBoolean(KEY_AUTO_CARREGADOR, false),
            autoAtivarNoBluetooth = prefs.getBoolean(KEY_AUTO_BLUETOOTH, false),
            preferirWhisperPrivado = prefs.getBoolean(KEY_WHISPER_PRIVADO, true),
            responderPorVoz = prefs.getBoolean(KEY_RESPONDER_VOZ, true),
            escopoPadrao = escopoSalvo
        )
        _estado.value = carregado
        inicializado = true
        return carregado
    }

    fun obter(context: Context): ConfigAssistenteEv {
        return if (inicializado) _estado.value else inicializar(context)
    }

    fun definirWakeWordManual(context: Context, ativo: Boolean) {
        salvarBoolean(context, KEY_WAKE_MANUAL, ativo) { copy(wakeWordManualAtivo = ativo) }
    }

    fun definirAutoCarregador(context: Context, ativo: Boolean) {
        salvarBoolean(context, KEY_AUTO_CARREGADOR, ativo) { copy(autoAtivarNoCarregador = ativo) }
    }

    fun definirAutoBluetooth(context: Context, ativo: Boolean) {
        salvarBoolean(context, KEY_AUTO_BLUETOOTH, ativo) { copy(autoAtivarNoBluetooth = ativo) }
    }

    fun definirPreferirWhisperPrivado(context: Context, ativo: Boolean) {
        salvarBoolean(context, KEY_WHISPER_PRIVADO, ativo) { copy(preferirWhisperPrivado = ativo) }
    }

    fun definirResponderPorVoz(context: Context, ativo: Boolean) {
        salvarBoolean(context, KEY_RESPONDER_VOZ, ativo) { copy(responderPorVoz = ativo) }
    }

    fun definirEscopoPadrao(context: Context, escopo: EscopoMuse) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_ESCOPO_PADRAO, escopo.valorApi).apply()
        _estado.value = obter(context).copy(escopoPadrao = escopo)
    }

    fun atualizarStatusServico(rodando: Boolean) {
        _estado.value = _estado.value.copy(servicoEscutaRodando = rodando)
    }

    fun atualizarStatusOverlay(aberto: Boolean) {
        _estado.value = _estado.value.copy(overlayAbertoAgora = aberto)
    }

    private fun salvarBoolean(
        context: Context,
        chave: String,
        valor: Boolean,
        transformar: ConfigAssistenteEv.() -> ConfigAssistenteEv
    ) {
        val base = obter(context)
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(chave, valor).apply()
        _estado.value = base.transformar()
    }
}
