package br.com.raevan.familialm.nucleo.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import br.com.raevan.familialm.MainActivity
import br.com.raevan.familialm.R
import br.com.raevan.familialm.apresentacao.assistente.EvAssistActivity

/**
 * Widget da Tela Inicial "✨ Ev • Assistente Soberana Criptografada".
 * Permite acionar o Overlay de Voz da Ev em 1 toque (Escopo Casa ou Escopo Pessoal E2EE).
 */
class WidgetEvAssistenteProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            atualizarWidget(context, appWidgetManager, appWidgetId)
        }
    }

    private fun atualizarWidget(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int
    ) {
        val views = RemoteViews(context.packageName, R.layout.widget_ev_assistente)

        // Botão principal: Falar com Ev (Casa)
        val intentVozCasa = Intent(context, EvAssistActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(EvAssistActivity.EXTRA_ORIGEM_ACIONAMENTO, "widget_ev_casa")
            putExtra(EvAssistActivity.EXTRA_ESCOPO_INICIAL, "familia")
        }
        val piVozCasa = PendingIntent.getActivity(
            context,
            appWidgetId * 10 + 1,
            intentVozCasa,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.btn_widget_ev_falar, piVozCasa)

        // Botão modo Pessoal E2EE
        val intentVozPessoal = Intent(context, EvAssistActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(EvAssistActivity.EXTRA_ORIGEM_ACIONAMENTO, "widget_ev_pessoal")
            putExtra(EvAssistActivity.EXTRA_ESCOPO_INICIAL, "pessoal")
        }
        val piVozPessoal = PendingIntent.getActivity(
            context,
            appWidgetId * 10 + 2,
            intentVozPessoal,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.btn_widget_ev_pessoal, piVozPessoal)

        // Cabeçalho abre Central completa da Ev
        val intentAbrirCentral = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra("EXTRA_ABRIR_ABA", "muse")
        }
        val piAbrirCentral = PendingIntent.getActivity(
            context,
            appWidgetId * 10 + 3,
            intentAbrirCentral,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.box_widget_ev_titulo, piAbrirCentral)

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }
}
