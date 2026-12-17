package br.com.raevan.familialm.nucleo.assistente

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import br.com.raevan.familialm.apresentacao.assistente.EvAssistActivity

/**
 * Serviço oficial de Assistente Digital Padrão do Android (Botão Power/Lateral, Gesto de Canto e Fone Bluetooth).
 * Custo zero de bateria em repouso: o sistema Android só instancia a sessão quando o usuário aciona o atalho.
 */
class EvVoiceInteractionService : VoiceInteractionService()

class EvVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession {
        return EvVoiceInteractionSession(this)
    }
}

class EvVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {
    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        val intent = Intent(context, EvAssistActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(EvAssistActivity.EXTRA_ORIGEM_ACIONAMENTO, "assistente_padrao_android")
        }
        runCatching { context.startActivity(intent) }
        runCatching { hide() }
    }
}

/**
 * Serviço complementar exigido pelo descritor XML <voice-interaction-service> do Android 12-15
 * para listar a Ev em Configurações -> Apps padrão -> App de assistente digital.
 */
class EvRecognitionService : RecognitionService() {
    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        runCatching { listener?.endOfSpeech() }
    }

    override fun onCancel(listener: Callback?) = Unit

    override fun onStopListening(listener: Callback?) {
        runCatching { listener?.endOfSpeech() }
    }
}
