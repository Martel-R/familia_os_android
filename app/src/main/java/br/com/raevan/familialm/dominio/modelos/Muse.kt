package br.com.raevan.familialm.dominio.modelos

import br.com.raevan.familialm.nucleo.seguranca.CriptografiaZeroKnowledge
import kotlinx.serialization.Serializable

enum class EscopoMuse(val valorApi: String, val rotuloCurto: String, val rotuloCompleto: String) {
    PESSOAL("pessoal", "👤 Pessoal 🔒", "👤 Meu Muse Pessoal 🔒"),
    FAMILIA("familia", "🏠 Família", "🏠 Muse da Casa");

    companion object {
        fun deValor(valor: String?): EscopoMuse {
            return if (valor.equals("pessoal", ignoreCase = true)) PESSOAL else FAMILIA
        }
    }
}

enum class EstadoAnimacaoAvatar {
    IDLE,
    OUVINDO,
    PENSANDO,
    FALANDO,
    COMEMORANDO
}

@Serializable
data class ConfigAvatarMuse(
    val especie: String = "corujinha",
    val corPrincipal: String = "#10b981",
    val corSecundaria: String = "#3b82f6",
    val olhos: String = "fofos_brilhantes",
    val acessorio: String = "oculos_nerd",
    val expressaoPadrao: String = "sorridente"
) {
    companion object {
        val PADRAO_PESSOAL = ConfigAvatarMuse(
            especie = "raposinha",
            corPrincipal = "#6366f1",
            corSecundaria = "#ec4899",
            olhos = "fofos_brilhantes",
            acessorio = "fones_ouvido",
            expressaoPadrao = "sorridente"
        )

        val PADRAO_FAMILIA = ConfigAvatarMuse(
            especie = "corujinha",
            corPrincipal = "#10b981",
            corSecundaria = "#3b82f6",
            olhos = "fofos_brilhantes",
            acessorio = "oculos_nerd",
            expressaoPadrao = "sorridente"
        )

        val ESPECIES_DISPONIVEIS = listOf(
            "corujinha" to "🦉 Corujinha",
            "raposinha" to "🦊 Raposinha",
            "robozinho" to "🤖 Robozinho",
            "gatinho" to "🐱 Gatinho",
            "fantasminha" to "👻 Fantasminha",
            "orbe_magico" to "🔮 Orbe Mágico"
        )

        val OLHOS_DISPONIVEIS = listOf(
            "fofos_brilhantes" to "✨ Fofos Kawaii",
            "felizes" to "😊 Felizes",
            "inteligentes" to "🧐 Inteligentes",
            "estrelinhas" to "🌟 Estrelinhas"
        )

        val ACESSORIOS_DISPONIVEIS = listOf(
            "nenhum" to "Sem acessório",
            "oculos_nerd" to "👓 Óculos Nerd",
            "fones_ouvido" to "🎧 Fones",
            "coroa" to "👑 Coroa",
            "chapeu_mago" to "🧙 Chapéu Mago",
            "lacinho" to "🎀 Lacinho",
            "antena_luminosa" to "📡 Antena"
        )

        val PALETAS_CORES = listOf(
            Triple("Esmeralda & Azul", "#10b981", "#3b82f6"),
            Triple("Índigo & Rosa", "#6366f1", "#ec4899"),
            Triple("Raposa Laranja", "#f97316", "#fbbf24"),
            Triple("Violeta Mágico", "#8b5cf6", "#06b6d4"),
            Triple("Cereja & Coral", "#f43f5e", "#fb7185"),
            Triple("Céu & Menta", "#0ea5e9", "#2dd4bf")
        )
    }
}

data class ConfigSegurancaMuse(
    val familiaId: String = "",
    val saltB64: String = "",
    val iteracoes: Int = CriptografiaZeroKnowledge.ITERACOES_PADRAO,
    val verificadorZk: String = "",
    val modoIaSoberana: String = "hibrido_blindado", // "local_ollama", "hibrido_blindado", "nuvem_zero_treino"
    val ollamaBaseUrl: String = "https://ollama.raevan.com.br/v1",
    val ollamaModelo: String = "qwen3:8b",
    val mascararPii: Boolean = true,
    val exigirAprovacaoAcoes: Boolean = true,
    val limiteAprovacaoFinanceira: Double = 100.0,
    val nomeAgenteFamilia: String = "Muse da Casa",
    val personalidadeAgente: String = "estrategista_acolhedor",
    val vozPreferidaFamilia: String = "pt-BR-Francisca",
    val avatarFamilia: ConfigAvatarMuse = ConfigAvatarMuse.PADRAO_FAMILIA,
    val nomeMusePessoal: String = "Meu Muse",
    val vozMusePessoal: String = "pt-BR-Francisca",
    val avatarMusePessoal: ConfigAvatarMuse = ConfigAvatarMuse.PADRAO_PESSOAL
) {
    val zkConfigurado: Boolean
        get() = saltB64.isNotBlank() && verificadorZk.isNotBlank()
}

data class MensagemMuse(
    val id: String,
    val escopo: String = "familia",
    val superficie: String = "android",
    val papel: String, // "user" ou "assistant"
    val conteudo: String,
    val criptografadoE2ee: Boolean = false,
    val sqlGerado: String? = null,
    val provedorIa: String? = null,
    val piiMascarado: Boolean = false,
    val criadoEm: String = ""
)

data class AprovacaoMuse(
    val id: String,
    val escopo: String = "familia",
    val solicitanteNome: String = "Membro",
    val solicitantePerfil: String = "filho_membro",
    val tipoAcao: String = "acao_agente",
    val tituloAcao: String,
    val descricaoImpacto: String,
    val nivelRisco: String = "medio",
    val status: String = "pendente",
    val decididoPor: String? = null,
    val resultadoExecucao: String? = null,
    val criadoEm: String = ""
)

data class PassoMissaoMuse(
    val titulo: String,
    val concluido: Boolean = false,
    val detalhe: String? = null
)

data class MissaoMuse(
    val id: String,
    val escopo: String = "familia",
    val criadoPorNome: String = "Família",
    val titulo: String,
    val objetivo: String,
    val status: String = "em_andamento",
    val tipoMissao: String = "plano_acao",
    val passos: List<PassoMissaoMuse> = emptyList(),
    val resultadoFinal: String? = null,
    val criadoEm: String = ""
)

data class ItemChecklistEspaco(
    val texto: String,
    val concluido: Boolean = false
)

data class EspacoMuse(
    val id: String,
    val escopo: String = "familia",
    val titulo: String,
    val icone: String = "✨",
    val corTema: String = "#10b981",
    val descricao: String = "",
    val promptOrigem: String? = null,
    val criptografadoE2ee: Boolean = false,
    val conteudoE2ee: String? = null,
    val notasTexto: String = "",
    val checklist: List<ItemChecklistEspaco> = emptyList(),
    val atualizadoEm: String = ""
)

data class MemoriaMuse(
    val id: String,
    val escopo: String = "familia",
    val categoria: String = "preferencia",
    val conteudo: String,
    val criptografadoE2ee: Boolean = false,
    val origem: String = "chat",
    val criadoEm: String = ""
)

data class RegistroAuditoriaMuse(
    val id: String,
    val sequencia: Long = 0L,
    val escopo: String = "familia",
    val evento: String,
    val ator: String = "muse_agent",
    val resumo: String,
    val hashAnterior: String = "",
    val hashAtual: String = "",
    val criadoEm: String = ""
)

data class StatusAuditoriaChain(
    val integra: Boolean = true,
    val totalEventos: Int = 0,
    val ultimoHash: String = "",
    val mensagem: String = "Cadeia SHA-256 íntegra e verificada"
)

data class VisaoGeralMuse(
    val config: ConfigSegurancaMuse = ConfigSegurancaMuse(),
    val conversas: List<MensagemMuse> = emptyList(),
    val aprovacoes: List<AprovacaoMuse> = emptyList(),
    val missoes: List<MissaoMuse> = emptyList(),
    val espacos: List<EspacoMuse> = emptyList(),
    val memorias: List<MemoriaMuse> = emptyList(),
    val auditoria: List<RegistroAuditoriaMuse> = emptyList(),
    val statusAuditoria: StatusAuditoriaChain = StatusAuditoriaChain()
)
