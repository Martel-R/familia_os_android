package br.com.raevan.familialm.apresentacao.login

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.raevan.familialm.dados.sessao.GerenciadorSessao
import br.com.raevan.familialm.nucleo.tema.AzulPrimario

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelaLogin(
    viewModel: LoginViewModel,
    aoLoginSucesso: () -> Unit
) {
    var email by remember {
        val salvo = try { GerenciadorSessao.obterInstancia().obterUltimoEmail() } catch (_: Exception) { "" }
        mutableStateOf(salvo)
    }
    var senha by remember { mutableStateOf("") }
    var senhaVisivel by remember { mutableStateOf(false) }
    var modoCadastro by remember { mutableStateOf(false) }
    var modoConvite by remember { mutableStateOf(false) }
    var nomeUsuario by remember { mutableStateOf("") }
    var nomeFamilia by remember { mutableStateOf("") }
    var codigoConvite by remember { mutableStateOf("") }

    val carregando by viewModel.carregando.collectAsStateWithLifecycle()
    val mensagemErro by viewModel.mensagemErro.collectAsStateWithLifecycle()
    val usuarioAutenticado by viewModel.usuarioAutenticado.collectAsStateWithLifecycle()

    // Se já estiver autenticado, avança automaticamente
    LaunchedEffect(usuarioAutenticado) {
        if (usuarioAutenticado) {
            aoLoginSucesso()
        }
    }

    Scaffold(
        containerColor = br.com.raevan.familialm.nucleo.tema.FundoClaro
    ) { preenchimento ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(preenchimento)
                .padding(18.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = br.com.raevan.familialm.nucleo.tema.SuperficieClara,
                border = androidx.compose.foundation.BorderStroke(1.dp, br.com.raevan.familialm.nucleo.tema.BordaClara),
                shadowElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                // Logotipo / Ícone do App
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .clip(CircleShape)
                        .background(AzulPrimario.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "🏠", fontSize = 40.sp)
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "Familia OS",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = AzulPrimario
                )

                Text(
                    text = "Plataforma de Gestão da Família",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(32.dp))

                // Mensagem de Erro
                mensagemErro?.let { erro ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp)
                            .clickable { viewModel.limparErro() }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = erro,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Campos extras para Cadastro Multi-Tenant (Nova Família ou Convite)
                if (modoCadastro) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = !modoConvite,
                            onClick = { modoConvite = false },
                            label = { Text("🏠 Nova Família") },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = modoConvite,
                            onClick = { modoConvite = true },
                            label = { Text("🔑 Tenho Código") },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    OutlinedTextField(
                        value = nomeUsuario,
                        onValueChange = { nomeUsuario = it },
                        label = { Text("Seu Nome") },
                        leadingIcon = {
                            Icon(imageVector = Icons.Default.Person, contentDescription = null)
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    if (!modoConvite) {
                        OutlinedTextField(
                            value = nomeFamilia,
                            onValueChange = { nomeFamilia = it },
                            label = { Text("Nome da Família / Casa") },
                            leadingIcon = {
                                Icon(imageVector = Icons.Default.Home, contentDescription = null)
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        OutlinedTextField(
                            value = codigoConvite,
                            onValueChange = { codigoConvite = it.uppercase() },
                            label = { Text("Código de Convite da Família") },
                            leadingIcon = {
                                Icon(imageVector = Icons.Default.VpnKey, contentDescription = null)
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                }

                // Campo de E-mail
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("E-mail de Acesso") },
                    leadingIcon = {
                        Icon(imageVector = Icons.Default.Email, contentDescription = null)
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next
                    ),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Campo de Senha
                OutlinedTextField(
                    value = senha,
                    onValueChange = { senha = it },
                    label = { Text("Senha") },
                    leadingIcon = {
                        Icon(imageVector = Icons.Default.Lock, contentDescription = null)
                    },
                    trailingIcon = {
                        IconButton(onClick = { senhaVisivel = !senhaVisivel }) {
                            Icon(
                                imageVector = if (senhaVisivel) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (senhaVisivel) "Ocultar senha" else "Mostrar senha"
                            )
                        }
                    },
                    visualTransformation = if (senhaVisivel) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (!carregando) {
                                viewModel.fazerLogin(email, senha)
                            }
                        }
                    ),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(24.dp))

                // Botão de Login / Cadastro Multi-Tenant
                Button(
                    onClick = {
                        if (modoCadastro) {
                            viewModel.registrarFamiliaOuConvite(
                                nomeUsuario = nomeUsuario,
                                emailDigitado = email,
                                senhaDigitada = senha,
                                nomeFamilia = nomeFamilia,
                                codigoConvite = codigoConvite,
                                modoConvite = modoConvite
                            )
                        } else {
                            viewModel.fazerLogin(email, senha)
                        }
                    },
                    enabled = !carregando,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AzulPrimario),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    if (carregando) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text(
                            text = if (modoCadastro) {
                                if (modoConvite) "Entrar na Família" else "Criar Família & Entrar"
                            } else {
                                "Entrar no Sistema"
                            },
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                TextButton(
                    onClick = {
                        modoCadastro = !modoCadastro
                        viewModel.limparErro()
                    }
                ) {
                    Text(
                        text = if (modoCadastro) {
                            "Já possui conta? Faça login"
                        } else {
                            "Nova família ou membro convidado? Cadastre-se"
                        },
                        color = AzulPrimario,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(modifier = Modifier.height(28.dp))

                // Atalhos de e-mail rápido para os membros da casa
                Text(
                    text = "Acesso Rápido de Membros:",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AssistChip(
                        onClick = { email = "martel.r@outlook.com" },
                        label = { Text("👨 Enrique") },
                        modifier = Modifier.padding(end = 8.dp)
                    )

                    AssistChip(
                        onClick = { email = "rayanne.cordeiro@gmail.com" },
                        label = { Text("👩 Rayanne") }
                    )
                }
            }
            }
        }
    }
}
