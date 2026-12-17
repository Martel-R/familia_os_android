package br.com.raevan.familialm.nucleo.auto

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import br.com.raevan.familialm.R
import br.com.raevan.familialm.dados.remoto.ClienteMuseApi
import br.com.raevan.familialm.dados.sessao.CacheConversaEv
import br.com.raevan.familialm.dados.sessao.GerenciadorSessao
import br.com.raevan.familialm.dominio.modelos.EscopoMuse
import br.com.raevan.familialm.dominio.modelos.MensagemMuse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Integração Oficial de Mensagens de Voz da Ev no Android Auto (MessagingStyle + RemoteInput).
 * Funciona 100% em carros reais como pop-up sobre o Waze/Google Maps: o próprio Android Auto
 * lê a fala da Ev e permite responder ditando pelo microfone do volante!
 */
object NotificadorAutoEv {
    private const val CHANNEL_ID = "ev_android_auto_chat"
    private const val NOTIFICATION_ID = 7742
    const val ACTION_RESPONDER_AUTO = "br.com.raevan.familialm.ACTION_RESPONDER_AUTO_EV"
    const val ACTION_LIDA_AUTO = "br.com.raevan.familialm.ACTION_MARCAR_LIDA_AUTO_EV"
    const val KEY_TEXTO_VOZ = "key_texto_voz_ev_auto"

    private fun garantirCanal(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val canal = NotificationChannel(
                CHANNEL_ID,
                "Ev no Android Auto (Conversa por Voz)",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Permite conversar com a Ev por voz diretamente na tela do Android Auto."
            }
            nm.createNotificationChannel(canal)
        }
    }

    fun enviarMensagemParaCarro(
        context: Context,
        textoEv: String,
        perguntaAnteriorUsuario: String? = null
    ) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        garantirCanal(context)

        val pessoaEv = Person.Builder()
            .setName("Ev • Familia OS")
            .setKey("ev_soberana")
            .setIcon(IconCompat.createWithResource(context, R.drawable.ic_ev_mic_tile))
            .build()

        val pessoaMotorista = Person.Builder()
            .setName("Você")
            .setKey("motorista_familia")
            .build()

        val agora = System.currentTimeMillis()
        val estilo = NotificationCompat.MessagingStyle(pessoaMotorista)
            .setConversationTitle("Ev Soberana")
            .setGroupConversation(false)

        if (!perguntaAnteriorUsuario.isNullOrBlank()) {
            estilo.addMessage(perguntaAnteriorUsuario, agora - 1500L, pessoaMotorista)
        }
        estilo.addMessage(textoEv, agora, pessoaEv)

        // 1. Action obrigatória do Android Auto: Marcar como Lida
        val intentLida = Intent(context, ReceptorMensagemAutoEv::class.java).apply {
            action = ACTION_LIDA_AUTO
        }
        val piLida = PendingIntent.getBroadcast(
            context,
            7743,
            intentLida,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val acaoLida = NotificationCompat.Action.Builder(
            R.drawable.ic_ev_mic_tile,
            "Marcar como lida",
            piLida
        )
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)
            .setShowsUserInterface(false)
            .build()

        // 2. Action obrigatória do Android Auto: Responder por Voz (RemoteInput precisa de FLAG_MUTABLE!)
        val remoteInput = RemoteInput.Builder(KEY_TEXTO_VOZ)
            .setLabel("Fale com a Ev...")
            .build()
        val intentResp = Intent(context, ReceptorMensagemAutoEv::class.java).apply {
            action = ACTION_RESPONDER_AUTO
        }
        val piResp = PendingIntent.getBroadcast(
            context,
            7744,
            intentResp,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
        val acaoResponder = NotificationCompat.Action.Builder(
            R.drawable.ic_ev_mic_tile,
            "Responder por voz",
            piResp
        )
            .addRemoteInput(remoteInput)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .setShowsUserInterface(false)
            .build()

        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_ev_mic_tile)
            .setStyle(estilo)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .addAction(acaoResponder)
            .addAction(acaoLida)
            .build()

        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notif)
    }

    fun cancelar(context: Context) {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }
}

class ReceptorMensagemAutoEv : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            NotificadorAutoEv.ACTION_LIDA_AUTO -> {
                NotificadorAutoEv.cancelar(context)
            }
            NotificadorAutoEv.ACTION_RESPONDER_AUTO -> {
                val bundle = RemoteInput.getResultsFromIntent(intent)
                val falaMotorista = bundle?.getCharSequence(NotificadorAutoEv.KEY_TEXTO_VOZ)
                    ?.toString()
                    ?.trim()
                if (falaMotorista.isNullOrBlank()) return

                val pending = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        GerenciadorSessao.inicializar(context.applicationContext)
                        val gs = runCatching { GerenciadorSessao.obterInstancia() }.getOrNull()
                        val familiaId = gs?.obterFamiliaIdAtiva()?.ifBlank { GerenciadorSessao.DEFAULT_FAMILIA_ID }
                            ?: GerenciadorSessao.DEFAULT_FAMILIA_ID
                        val uid = gs?.obterUsuarioIdAtivo()
                        val unome = gs?.obterUsuarioNomeAtivo()?.ifBlank { "Motorista" } ?: "Motorista"
                        val uperfil = gs?.obterUsuarioPerfilAtivo()?.ifBlank { "pai_admin" } ?: "pai_admin"

                        val resp = ClienteMuseApi.conversarComMuse(
                            mensagem = falaMotorista,
                            familiaId = familiaId,
                            usuarioId = uid,
                            usuarioNome = unome,
                            usuarioPerfil = uperfil,
                            escopo = EscopoMuse.FAMILIA,
                            superficie = "android_auto_voz",
                            incluirAudioTts = false
                        )

                        runCatching {
                            CacheConversaEv.adicionarMensagem(
                                familiaId = familiaId,
                                escopo = EscopoMuse.FAMILIA,
                                usuarioId = uid,
                                mensagem = MensagemMuse(
                                    id = "aa-msg-u-${System.currentTimeMillis()}",
                                    escopo = EscopoMuse.FAMILIA.valorApi,
                                    superficie = "android_auto_voz",
                                    papel = "user",
                                    conteudo = falaMotorista
                                )
                            )
                            CacheConversaEv.adicionarMensagem(
                                familiaId = familiaId,
                                escopo = EscopoMuse.FAMILIA,
                                usuarioId = uid,
                                mensagem = MensagemMuse(
                                    id = "aa-msg-a-${System.currentTimeMillis()}",
                                    escopo = EscopoMuse.FAMILIA.valorApi,
                                    superficie = "android_auto_voz",
                                    papel = "assistant",
                                    conteudo = resp.resposta,
                                    provedorIa = resp.provedorIa
                                )
                            )
                        }

                        // Envia a resposta da Ev de volta para o Android Auto ler no carro!
                        NotificadorAutoEv.enviarMensagemParaCarro(
                            context = context.applicationContext,
                            textoEv = resp.resposta,
                            perguntaAnteriorUsuario = falaMotorista
                        )
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }
}
