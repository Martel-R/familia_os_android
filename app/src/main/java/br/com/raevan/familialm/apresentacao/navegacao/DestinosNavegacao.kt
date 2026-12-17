package br.com.raevan.familialm.apresentacao.navegacao

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector

sealed class DestinoNavegacao(
    val rota: String,
    val titulo: String,
    val icone: ImageVector
) {
    object Login : DestinoNavegacao("login", "Login", Icons.Default.Lock)
    object DesbloqueioBiometrico : DestinoNavegacao("desbloqueio_biometrico", "Desbloqueio", Icons.Default.Fingerprint)
    object Painel : DestinoNavegacao("painel", "Início", Icons.Default.Home)
    object Muse : DestinoNavegacao("muse", "Ev IA", Icons.Default.AutoAwesome)
    object Financas : DestinoNavegacao("financas", "Finanças", Icons.Default.AccountBalanceWallet)
    object Rotinas : DestinoNavegacao("rotinas", "Rotinas", Icons.Default.Checklist)
    object Saude : DestinoNavegacao("saude", "Saúde", Icons.Default.Favorite)
    object Cofre : DestinoNavegacao("cofre", "Cofre", Icons.Default.Lock)
    object Eventos : DestinoNavegacao("eventos", "Eventos", Icons.Default.Celebration)
    object Inventario : DestinoNavegacao("inventario", "Inventário", Icons.Default.Inventory2)
    object Mural : DestinoNavegacao("mural", "Mural", Icons.Default.EmojiEvents)
    object Automacao : DestinoNavegacao("automacao", "Automação", Icons.Default.Sensors)
    object Compras : DestinoNavegacao("compras", "Compras", Icons.AutoMirrored.Filled.ReceiptLong)
    object Contatos : DestinoNavegacao("contatos", "Contatos", Icons.Default.Call)
    object Usuarios : DestinoNavegacao("usuarios", "Membros", Icons.Default.People)
    object VinculosContas : DestinoNavegacao("vinculos_contas", "Vínculos", Icons.Default.Link)
    object OnboardingVinculosAdmin : DestinoNavegacao("onboarding_vinculos_admin", "Vincular Contas", Icons.Default.Link)
    object MaisModulos : DestinoNavegacao("mais_modulos", "Mais", Icons.Default.Widgets)

    companion object {
        val itensBarraInferior = listOf(
            Painel,
            Muse,
            Financas,
            Rotinas,
            Cofre,
            MaisModulos
        )
    }
}
