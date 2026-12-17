package br.com.raevan.familialm.nucleo.assistente

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Automação inteligente de bateria para o modo mãos-livres "Oi Ev":
 * liga/desliga automaticamente ao conectar no carregador ou no Bluetooth (carro/fone),
 * respeitando as preferências do usuário.
 */
class ReceptorContextoEnergiaEv : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val cfg = PreferenciasAssistenteEv.inicializar(context)
        when (intent.action) {
            Intent.ACTION_POWER_CONNECTED -> {
                if (cfg.autoAtivarNoCarregador) {
                    ServicoWakeWordEv.iniciar(context)
                }
            }
            Intent.ACTION_POWER_DISCONNECTED -> {
                if (cfg.autoAtivarNoCarregador && !cfg.wakeWordManualAtivo) {
                    ServicoWakeWordEv.parar(context)
                }
            }
            BluetoothDevice.ACTION_ACL_CONNECTED -> {
                if (cfg.autoAtivarNoBluetooth) {
                    ServicoWakeWordEv.iniciar(context)
                }
            }
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                if (cfg.autoAtivarNoBluetooth && !cfg.wakeWordManualAtivo) {
                    ServicoWakeWordEv.parar(context)
                }
            }
        }
    }
}
