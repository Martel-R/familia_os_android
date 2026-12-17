package br.com.raevan.familialm.dados.sessao

import android.content.Context
import android.content.SharedPreferences
import io.github.jan.supabase.auth.SessionManager
import io.github.jan.supabase.auth.user.UserSession
import kotlinx.serialization.json.Json

class GerenciadorSessao private constructor(context: Context) : SessionManager {

    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override suspend fun saveSession(session: UserSession) {
        val jsonStr = json.encodeToString(UserSession.serializer(), session)
        prefs.edit().putString(KEY_SESSION, jsonStr).apply()
    }

    override suspend fun loadSession(): UserSession? {
        val jsonStr = prefs.getString(KEY_SESSION, null) ?: return null
        return try {
            json.decodeFromString(UserSession.serializer(), jsonStr)
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun deleteSession() {
        prefs.edit().remove(KEY_SESSION).apply()
    }

    fun temSessaoSalva(): Boolean {
        val sessionStr = prefs.getString(KEY_SESSION, null)
        return !sessionStr.isNullOrBlank()
    }

    fun salvarUltimoEmail(email: String) {
        prefs.edit().putString(KEY_ULTIMO_EMAIL, email.trim()).apply()
    }

    fun obterUltimoEmail(): String {
        return prefs.getString(KEY_ULTIMO_EMAIL, "") ?: ""
    }

    fun isBiometriaAtivada(): Boolean {
        return prefs.getBoolean(KEY_BIOMETRIA_ATIVADA, true)
    }

    fun definirBiometriaAtivada(ativada: Boolean) {
        prefs.edit().putBoolean(KEY_BIOMETRIA_ATIVADA, ativada).apply()
    }

    fun salvarFamiliaAtiva(familiaId: String, nomeFamilia: String, codigoConvite: String = "") {
        prefs.edit()
            .putString(KEY_FAMILIA_ID, familiaId)
            .putString(KEY_FAMILIA_NOME, nomeFamilia)
            .putString(KEY_FAMILIA_CODIGO, codigoConvite)
            .apply()
    }

    fun obterFamiliaIdAtiva(): String {
        return prefs.getString(KEY_FAMILIA_ID, DEFAULT_FAMILIA_ID) ?: DEFAULT_FAMILIA_ID
    }

    fun obterNomeFamiliaAtiva(): String {
        return prefs.getString(KEY_FAMILIA_NOME, "Família Martel") ?: "Família Martel"
    }

    fun obterCodigoConviteAtivo(): String {
        return prefs.getString(KEY_FAMILIA_CODIGO, "MARTEL") ?: "MARTEL"
    }

    fun salvarUsuarioAtivo(usuarioId: String, nome: String, perfil: String) {
        prefs.edit()
            .putString(KEY_USUARIO_ID, usuarioId.trim())
            .putString(KEY_USUARIO_NOME, nome.trim().ifBlank { "Membro da Família" })
            .putString(KEY_USUARIO_PERFIL, perfil.trim().lowercase().ifBlank { "pai_admin" })
            .apply()
    }

    fun obterUsuarioIdAtivo(): String {
        return prefs.getString(KEY_USUARIO_ID, "") ?: ""
    }

    fun obterUsuarioNomeAtivo(): String {
        val salvo = prefs.getString(KEY_USUARIO_NOME, "") ?: ""
        if (salvo.isNotBlank()) return salvo
        val email = obterUltimoEmail()
        return email.substringBefore("@").ifBlank { "Membro da Família" }
    }

    fun obterUsuarioPerfilAtivo(): String {
        return prefs.getString(KEY_USUARIO_PERFIL, "pai_admin")?.ifBlank { "pai_admin" } ?: "pai_admin"
    }

    companion object {
        const val DEFAULT_FAMILIA_ID = "00000000-0000-0000-0000-000000000001"
        private const val PREFS_NAME = "familia_os_sessao_prefs"
        private const val KEY_SESSION = "supabase_user_session"
        private const val KEY_ULTIMO_EMAIL = "ultimo_email_logado"
        private const val KEY_BIOMETRIA_ATIVADA = "biometria_ativada"
        private const val KEY_FAMILIA_ID = "familia_id_ativa"
        private const val KEY_FAMILIA_NOME = "familia_nome_ativa"
        private const val KEY_FAMILIA_CODIGO = "familia_codigo_convite"
        private const val KEY_USUARIO_ID = "usuario_id_ativo"
        private const val KEY_USUARIO_NOME = "usuario_nome_ativo"
        private const val KEY_USUARIO_PERFIL = "usuario_perfil_ativo"

        @Volatile
        private var INSTANCIA: GerenciadorSessao? = null

        fun inicializar(context: Context): GerenciadorSessao {
            return INSTANCIA ?: synchronized(this) {
                INSTANCIA ?: GerenciadorSessao(context.applicationContext).also { INSTANCIA = it }
            }
        }

        fun obterInstancia(): GerenciadorSessao {
            return INSTANCIA ?: throw IllegalStateException("GerenciadorSessao não foi inicializado com Context!")
        }
    }
}
