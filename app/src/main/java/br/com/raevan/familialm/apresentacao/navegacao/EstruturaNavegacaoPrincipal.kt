package br.com.raevan.familialm.apresentacao.navegacao

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import br.com.raevan.familialm.apresentacao.chat.BotaoChatFlutuanteIa
import br.com.raevan.familialm.apresentacao.login.LoginViewModel
import br.com.raevan.familialm.apresentacao.login.TelaDesbloqueioBiometrico
import br.com.raevan.familialm.apresentacao.login.TelaLogin
import br.com.raevan.familialm.dados.rede.ClienteSupabase
import br.com.raevan.familialm.dados.sessao.GerenciadorSessao
import io.github.jan.supabase.auth.auth
import br.com.raevan.familialm.apresentacao.automacao.AutomacaoViewModel
import br.com.raevan.familialm.apresentacao.automacao.TelaAutomacaoSeguranca
import br.com.raevan.familialm.apresentacao.cofre.CofreViewModel
import br.com.raevan.familialm.apresentacao.cofre.TelaCofreSenhas
import br.com.raevan.familialm.apresentacao.compras.ComprasViewModel
import br.com.raevan.familialm.apresentacao.compras.TelaComprasInteligentes
import br.com.raevan.familialm.apresentacao.contatos.ContatosViewModel
import br.com.raevan.familialm.apresentacao.contatos.TelaContatos
import br.com.raevan.familialm.apresentacao.eventos.EventosViewModel
import br.com.raevan.familialm.apresentacao.eventos.TelaEventos
import br.com.raevan.familialm.apresentacao.financas.FinancasViewModel
import br.com.raevan.familialm.apresentacao.financas.TelaFinancas
import br.com.raevan.familialm.apresentacao.inventario.InventarioViewModel
import br.com.raevan.familialm.apresentacao.inventario.TelaInventario
import br.com.raevan.familialm.apresentacao.mural.MuralViewModel
import br.com.raevan.familialm.apresentacao.mural.TelaMuralConquistas
import br.com.raevan.familialm.apresentacao.muse.MuseViewModel
import br.com.raevan.familialm.apresentacao.muse.TelaMuseSoberano
import br.com.raevan.familialm.apresentacao.painel.PainelViewModel
import br.com.raevan.familialm.apresentacao.vinculos.TelaVinculosContasAdmin
import br.com.raevan.familialm.apresentacao.painel.TelaMaisModulos
import br.com.raevan.familialm.apresentacao.painel.TelaPainelPrincipal
import br.com.raevan.familialm.apresentacao.rotinas.RotinasViewModel
import br.com.raevan.familialm.apresentacao.rotinas.TelaRotinas
import br.com.raevan.familialm.apresentacao.saude.SaudeViewModel
import br.com.raevan.familialm.apresentacao.saude.TelaSaude
import br.com.raevan.familialm.apresentacao.usuarios.TelaUsuarios
import br.com.raevan.familialm.apresentacao.usuarios.UsuariosViewModel
import br.com.raevan.familialm.nucleo.atualizacao.DialogoAtualizacaoApp
import br.com.raevan.familialm.nucleo.atualizacao.GerenciadorAtualizacaoApp
import br.com.raevan.familialm.nucleo.atualizacao.InfoVersaoRemota
import br.com.raevan.familialm.nucleo.tema.AzulPrimario
import br.com.raevan.familialm.nucleo.tema.AzulPrimarioClaro
import br.com.raevan.familialm.nucleo.tema.BordaClara
import br.com.raevan.familialm.nucleo.tema.SuperficieClara
import br.com.raevan.familialm.nucleo.tema.TextoSecundarioClaro
import br.com.raevan.familialm.nucleo.tema.VerdeEsmeralda
import br.com.raevan.familialm.nucleo.tema.VerdeEsmeraldaClaro

@Composable
fun EstruturaNavegacaoPrincipal() {
    val controladorNavegacao = rememberNavController()
    val entradaPilhaAtual by controladorNavegacao.currentBackStackEntryAsState()
    val rotaAtual = entradaPilhaAtual?.destination?.route

    val contexto = androidx.compose.ui.platform.LocalContext.current
    val (versaoInstaladaCodigo, versaoInstaladaNome) = remember {
        GerenciadorAtualizacaoApp.obterVersaoInstalada(contexto)
    }
    var infoAtualizacaoPendente by remember { mutableStateOf<InfoVersaoRemota?>(null) }

    LaunchedEffect(Unit) {
        try {
            val disponivel = GerenciadorAtualizacaoApp.verificarAtualizacaoDisponivel(contexto)
            if (disponivel != null) {
                infoAtualizacaoPendente = disponivel
            }
        } catch (_: Throwable) {}
    }

    if (infoAtualizacaoPendente != null) {
        DialogoAtualizacaoApp(
            infoRemota = infoAtualizacaoPendente!!,
            versaoInstaladaNome = versaoInstaladaNome,
            versaoInstaladaCodigo = versaoInstaladaCodigo,
            aoFechar = { infoAtualizacaoPendente = null }
        )
    }
    val loginViewModel: LoginViewModel = viewModel()
    // MuseViewModel escopado à Activity principal: conversa, áudio/envio em andamento e rascunho nunca se perdem ao trocar de tela!
    val museViewModel: MuseViewModel = viewModel()

    fun navegarAbaPrincipal(rotaDestino: String) {
        if (rotaAtual != rotaDestino) {
            controladorNavegacao.navigate(rotaDestino) {
                popUpTo(DestinoNavegacao.Painel.rota) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    val sessaoExiste = remember {
        try {
            GerenciadorSessao.obterInstancia().temSessaoSalva() || ClienteSupabase.client.auth.currentSessionOrNull() != null
        } catch (_: Throwable) {
            false
        }
    }
    val rotaExtra = remember {
        try {
            val actIntent = (contexto as? android.app.Activity)?.intent
            actIntent?.getStringExtra("rota_inicial") ?: actIntent?.getStringExtra("EXTRA_ABRIR_ABA")
        } catch (_: Throwable) {
            null
        }
    }
    val rotaInicial = when {
        !rotaExtra.isNullOrBlank() -> rotaExtra
        sessaoExiste -> DestinoNavegacao.DesbloqueioBiometrico.rota
        else -> DestinoNavegacao.Login.rota
    }

    val densidade = LocalDensity.current
    val tecladoVisivel = WindowInsets.ime.getBottom(densidade) > 0

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.systemBars,
        bottomBar = {
            if (!tecladoVisivel &&
                rotaAtual != DestinoNavegacao.Login.rota &&
                rotaAtual != DestinoNavegacao.DesbloqueioBiometrico.rota &&
                rotaAtual != DestinoNavegacao.OnboardingVinculosAdmin.rota
            ) {
                Column {
                    HorizontalDivider(thickness = 1.dp, color = BordaClara)
                    NavigationBar(
                        containerColor = SuperficieClara,
                        tonalElevation = 0.dp
                    ) {
                        DestinoNavegacao.itensBarraInferior.forEach { destino ->
                            val estaSelecionado = rotaAtual == destino.rota
                            val ehEv = destino.rota == DestinoNavegacao.Muse.rota
                            val corAtiva = if (ehEv) VerdeEsmeralda else AzulPrimario
                            val corIndicador = if (ehEv) VerdeEsmeraldaClaro.copy(alpha = 0.65f) else AzulPrimarioClaro.copy(alpha = 0.75f)
                            NavigationBarItem(
                                selected = estaSelecionado,
                                onClick = { navegarAbaPrincipal(destino.rota) },
                                icon = {
                                    Icon(
                                        imageVector = destino.icone,
                                        contentDescription = destino.titulo
                                    )
                                },
                                label = {
                                    Text(
                                        text = destino.titulo,
                                        fontSize = 11.sp,
                                        fontWeight = if (estaSelecionado) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = corAtiva,
                                    selectedTextColor = corAtiva,
                                    unselectedIconColor = TextoSecundarioClaro,
                                    unselectedTextColor = TextoSecundarioClaro,
                                    indicatorColor = corIndicador
                                )
                            )
                        }
                    }
                }
            }
        }
    ) { preenchimento ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = preenchimento.calculateTopPadding(),
                    bottom = if (tecladoVisivel) 0.dp else preenchimento.calculateBottomPadding()
                )
                .imePadding()
        ) {
        NavHost(
            navController = controladorNavegacao,
            startDestination = rotaInicial,
            modifier = Modifier.fillMaxSize()
        ) {
            composable(DestinoNavegacao.DesbloqueioBiometrico.rota) {
                TelaDesbloqueioBiometrico(
                    aoDesbloquearComSucesso = {
                        val mostrarVinculos = runCatching {
                            GerenciadorSessao.obterInstancia().deveExibirOnboardingVinculosAdmin()
                        }.getOrDefault(false)
                        val destino = if (mostrarVinculos) {
                            DestinoNavegacao.OnboardingVinculosAdmin.rota
                        } else {
                            DestinoNavegacao.Painel.rota
                        }
                        controladorNavegacao.navigate(destino) {
                            popUpTo(DestinoNavegacao.DesbloqueioBiometrico.rota) { inclusive = true }
                        }
                    },
                    aoEntrarComSenha = {
                        controladorNavegacao.navigate(DestinoNavegacao.Login.rota) {
                            popUpTo(DestinoNavegacao.DesbloqueioBiometrico.rota) { inclusive = true }
                        }
                    }
                )
            }

            composable(DestinoNavegacao.Login.rota) {
                TelaLogin(
                    viewModel = loginViewModel,
                    aoLoginSucesso = {
                        val mostrarVinculos = runCatching {
                            GerenciadorSessao.obterInstancia().deveExibirOnboardingVinculosAdmin()
                        }.getOrDefault(false)
                        val destino = if (mostrarVinculos) {
                            DestinoNavegacao.OnboardingVinculosAdmin.rota
                        } else {
                            DestinoNavegacao.Painel.rota
                        }
                        controladorNavegacao.navigate(destino) {
                            popUpTo(DestinoNavegacao.Login.rota) { inclusive = true }
                        }
                    }
                )
            }

            composable(DestinoNavegacao.OnboardingVinculosAdmin.rota) {
                TelaVinculosContasAdmin(
                    modoPrimeiroAcesso = true,
                    aoConcluirOuVoltar = {
                        controladorNavegacao.navigate(DestinoNavegacao.Painel.rota) {
                            popUpTo(DestinoNavegacao.OnboardingVinculosAdmin.rota) { inclusive = true }
                        }
                    },
                    aoAbrirAutomacao = {
                        GerenciadorSessao.obterInstancia().marcarOnboardingVinculosConcluido()
                        controladorNavegacao.navigate(DestinoNavegacao.Automacao.rota)
                    },
                    aoAbrirCofre = {
                        GerenciadorSessao.obterInstancia().marcarOnboardingVinculosConcluido()
                        navegarAbaPrincipal(DestinoNavegacao.Cofre.rota)
                    }
                )
            }

            composable(DestinoNavegacao.VinculosContas.rota) {
                TelaVinculosContasAdmin(
                    modoPrimeiroAcesso = false,
                    aoConcluirOuVoltar = { controladorNavegacao.popBackStack() },
                    aoAbrirAutomacao = { controladorNavegacao.navigate(DestinoNavegacao.Automacao.rota) },
                    aoAbrirCofre = { navegarAbaPrincipal(DestinoNavegacao.Cofre.rota) }
                )
            }

            composable(DestinoNavegacao.Painel.rota) {
                val viewModel: PainelViewModel = viewModel()
                TelaPainelPrincipal(
                    viewModel = viewModel,
                    aoNavegarParaFinancas = { navegarAbaPrincipal(DestinoNavegacao.Financas.rota) },
                    aoNavegarParaRotinas = { navegarAbaPrincipal(DestinoNavegacao.Rotinas.rota) },
                    aoNavegarParaSaude = { controladorNavegacao.navigate(DestinoNavegacao.Saude.rota) },
                    aoNavegarParaCofre = { navegarAbaPrincipal(DestinoNavegacao.Cofre.rota) },
                    aoNavegarParaEventos = { controladorNavegacao.navigate(DestinoNavegacao.Eventos.rota) },
                    aoNavegarParaAutomacao = { controladorNavegacao.navigate(DestinoNavegacao.Automacao.rota) },
                    aoNavegarParaCompras = { controladorNavegacao.navigate(DestinoNavegacao.Compras.rota) },
                    aoNavegarParaMuse = { navegarAbaPrincipal(DestinoNavegacao.Muse.rota) }
                )
            }

            composable(DestinoNavegacao.Muse.rota) {
                TelaMuseSoberano(viewModel = museViewModel)
            }

            composable(DestinoNavegacao.Financas.rota) {
                val viewModel: FinancasViewModel = viewModel()
                TelaFinancas(viewModel = viewModel)
            }

            composable(DestinoNavegacao.Rotinas.rota) {
                val viewModel: RotinasViewModel = viewModel()
                TelaRotinas(viewModel = viewModel)
            }

            composable(DestinoNavegacao.Saude.rota) {
                val viewModel: SaudeViewModel = viewModel()
                TelaSaude(viewModel = viewModel)
            }

            composable(DestinoNavegacao.Cofre.rota) {
                val viewModel: CofreViewModel = viewModel()
                TelaCofreSenhas(viewModel = viewModel)
            }

            composable(DestinoNavegacao.MaisModulos.rota) {
                TelaMaisModulos(
                    aoNavegarParaMuse = { navegarAbaPrincipal(DestinoNavegacao.Muse.rota) },
                    aoNavegarParaVinculos = { controladorNavegacao.navigate(DestinoNavegacao.VinculosContas.rota) },
                    aoNavegarParaSaude = { controladorNavegacao.navigate(DestinoNavegacao.Saude.rota) },
                    aoNavegarParaUsuarios = { controladorNavegacao.navigate(DestinoNavegacao.Usuarios.rota) },
                    aoNavegarParaEventos = { controladorNavegacao.navigate(DestinoNavegacao.Eventos.rota) },
                    aoNavegarParaInventario = { controladorNavegacao.navigate(DestinoNavegacao.Inventario.rota) },
                    aoNavegarParaMural = { controladorNavegacao.navigate(DestinoNavegacao.Mural.rota) },
                    aoNavegarParaAutomacao = { controladorNavegacao.navigate(DestinoNavegacao.Automacao.rota) },
                    aoNavegarParaCompras = { controladorNavegacao.navigate(DestinoNavegacao.Compras.rota) },
                    aoNavegarParaContatos = { controladorNavegacao.navigate(DestinoNavegacao.Contatos.rota) },
                    aoFazerLogout = {
                        loginViewModel.fazerLogout()
                        controladorNavegacao.navigate(DestinoNavegacao.Login.rota) {
                            popUpTo(0) { inclusive = true }
                        }
                    }
                )
            }

            composable(DestinoNavegacao.Usuarios.rota) {
                val viewModel: UsuariosViewModel = viewModel()
                TelaUsuarios(viewModel = viewModel, aoVoltar = { controladorNavegacao.popBackStack() })
            }

            composable(DestinoNavegacao.Contatos.rota) {
                val viewModel: ContatosViewModel = viewModel()
                TelaContatos(viewModel = viewModel, aoVoltar = { controladorNavegacao.popBackStack() })
            }

            composable(DestinoNavegacao.Eventos.rota) {
                val viewModel: EventosViewModel = viewModel()
                TelaEventos(viewModel = viewModel, aoVoltar = { controladorNavegacao.popBackStack() })
            }

            composable(DestinoNavegacao.Inventario.rota) {
                val viewModel: InventarioViewModel = viewModel()
                TelaInventario(viewModel = viewModel, aoVoltar = { controladorNavegacao.popBackStack() })
            }

            composable(DestinoNavegacao.Mural.rota) {
                val viewModel: MuralViewModel = viewModel()
                TelaMuralConquistas(viewModel = viewModel, aoVoltar = { controladorNavegacao.popBackStack() })
            }

            composable(DestinoNavegacao.Automacao.rota) {
                val viewModel: AutomacaoViewModel = viewModel()
                TelaAutomacaoSeguranca(viewModel = viewModel, aoVoltar = { controladorNavegacao.popBackStack() })
            }

            composable(DestinoNavegacao.Compras.rota) {
                val viewModel: ComprasViewModel = viewModel()
                TelaComprasInteligentes(viewModel = viewModel, aoVoltar = { controladorNavegacao.popBackStack() })
            }
        }

        if (!tecladoVisivel &&
            rotaAtual != DestinoNavegacao.Login.rota &&
            rotaAtual != DestinoNavegacao.DesbloqueioBiometrico.rota &&
            rotaAtual != DestinoNavegacao.OnboardingVinculosAdmin.rota &&
            rotaAtual != DestinoNavegacao.Muse.rota
        ) {
            BotaoChatFlutuanteIa(
                viewModel = museViewModel,
                aoAbrirTelaCompleta = { navegarAbaPrincipal(DestinoNavegacao.Muse.rota) },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 16.dp, bottom = 16.dp)
            )
        }
        }
    }
}
