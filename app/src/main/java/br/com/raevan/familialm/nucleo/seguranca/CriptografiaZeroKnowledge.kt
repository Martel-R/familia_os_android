package br.com.raevan.familialm.nucleo.seguranca

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.Normalizer
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class ConfiguracaoZeroKnowledge(
    val saltB64: String,
    val iteracoes: Int = CriptografiaZeroKnowledge.ITERACOES_PADRAO,
    val verificadorZk: String,
    val chave: SecretKey
)

/**
 * Motor Criptográfico Zero-Knowledge Client-Side (AES-256-GCM + PBKDF2-HMAC-SHA256)
 * 100% compatível bit-a-bit com a WebCrypto API (`enc:v1:<iv_b64>:<ciphertext_tag_b64>`).
 * Utiliza exclusivamente APIs padrão da JVM (`javax.crypto` / `java.util.Base64`),
 * funcionando identicamente no Android Runtime e em testes unitários JUnit locais.
 */
object CriptografiaZeroKnowledge {
    const val PREFIXO_E2EE = "enc:v1:"
    const val VERIFICADOR_ZK_CONSTANTE = "FAMILIA_OS_ZK_VALID_V1"
    const val ITERACOES_PADRAO = 310_000
    const val TAMANHO_SALT_BYTES = 16
    const val TAMANHO_IV_BYTES = 12
    const val TAMANHO_CHAVE_BITS = 256
    const val TAMANHO_TAG_GCM_BITS = 128

    private const val ALGORITMO_KDF = "PBKDF2WithHmacSHA256"
    private const val ALGORITMO_CIFRA = "AES/GCM/NoPadding"
    private const val ALGORITMO_AES = "AES"

    private val secureRandom = SecureRandom()

    fun ehCriptografado(texto: String?): Boolean {
        return texto != null && texto.startsWith(PREFIXO_E2EE)
    }

    fun codificarBase64(bytes: ByteArray): String {
        return Base64.getEncoder().encodeToString(bytes)
    }

    fun decodificarBase64(b64: String): ByteArray {
        val limpo = b64.trim()
            .replace('-', '+')
            .replace('_', '/')
        val resto = limpo.length % 4
        val comPadding = if (resto == 0) limpo else limpo + "=".repeat(4 - resto)
        return Base64.getDecoder().decode(comPadding)
    }

    fun gerarSaltBase64(tamanhoBytes: Int = TAMANHO_SALT_BYTES): String {
        val salt = ByteArray(tamanhoBytes)
        secureRandom.nextBytes(salt)
        return codificarBase64(salt)
    }

    fun derivarChave(
        passphrase: String,
        saltB64: String,
        iteracoes: Int = ITERACOES_PADRAO
    ): SecretKey {
        require(passphrase.isNotEmpty()) { "A Chave Mestra não pode ser vazia." }
        val saltBytes = decodificarBase64(saltB64)
        require(saltBytes.size >= 8) { "Salt criptográfico inválido (mínimo 8 bytes)." }

        val iteracoesEfetivas = if (iteracoes > 0) iteracoes else ITERACOES_PADRAO
        val normalizadaUtf8 = Normalizer.normalize(passphrase, Normalizer.Form.NFC)
            .toByteArray(Charsets.UTF_8)
        val charsNormalizados = String(normalizadaUtf8, Charsets.UTF_8).toCharArray()
        val spec = PBEKeySpec(charsNormalizados, saltBytes, iteracoesEfetivas, TAMANHO_CHAVE_BITS)

        return try {
            val factory = SecretKeyFactory.getInstance(ALGORITMO_KDF)
            val bytesChave = factory.generateSecret(spec).encoded
            try {
                SecretKeySpec(bytesChave, ALGORITMO_AES)
            } finally {
                bytesChave.fill(0)
            }
        } finally {
            spec.clearPassword()
            charsNormalizados.fill('\u0000')
            normalizadaUtf8.fill(0)
        }
    }

    fun exportarChaveBase64(chave: SecretKey): String {
        return codificarBase64(chave.encoded)
    }

    fun importarChaveBase64(chaveB64: String): SecretKey {
        val bytes = decodificarBase64(chaveB64)
        require(bytes.size == TAMANHO_CHAVE_BITS / 8) {
            "Tamanho de chave AES-256 inválido: esperado 32 bytes, recebido ${bytes.size}."
        }
        return try {
            SecretKeySpec(bytes, ALGORITMO_AES)
        } finally {
            bytes.fill(0)
        }
    }

    fun criptografar(textoPlano: String, chave: SecretKey): String {
        val iv = ByteArray(TAMANHO_IV_BYTES)
        secureRandom.nextBytes(iv)

        val cipher = Cipher.getInstance(ALGORITMO_CIFRA)
        val gcmSpec = GCMParameterSpec(TAMANHO_TAG_GCM_BITS, iv)
        cipher.init(Cipher.ENCRYPT_MODE, chave, gcmSpec)

        val ciphertextWithTag = cipher.doFinal(textoPlano.toByteArray(Charsets.UTF_8))
        val ivB64 = codificarBase64(iv)
        val ctB64 = codificarBase64(ciphertextWithTag)
        return "$PREFIXO_E2EE$ivB64:$ctB64"
    }

    fun criptografarSeNecessario(texto: String, chave: SecretKey): String {
        if (texto.isEmpty() || ehCriptografado(texto)) return texto
        return criptografar(texto, chave)
    }

    fun descriptografar(payload: String, chave: SecretKey): String {
        require(ehCriptografado(payload)) { "Payload não possui prefixo $PREFIXO_E2EE" }

        val corpo = payload.removePrefix(PREFIXO_E2EE)
        val idxSeparador = corpo.indexOf(':')
        require(idxSeparador > 0 && idxSeparador < corpo.length - 1) {
            "Formato E2EE enc:v1: inválido ou corrompido."
        }

        val ivB64 = corpo.substring(0, idxSeparador)
        val cipherB64 = corpo.substring(idxSeparador + 1)

        val iv = decodificarBase64(ivB64)
        require(iv.size == TAMANHO_IV_BYTES) {
            "Tamanho de IV AES-GCM inválido: esperado $TAMANHO_IV_BYTES bytes, recebido ${iv.size}."
        }
        val ciphertextWithTag = decodificarBase64(cipherB64)
        require(ciphertextWithTag.size >= TAMANHO_TAG_GCM_BITS / 8) {
            "Ciphertext AES-GCM menor que a tag de autenticação de 128 bits."
        }

        val cipher = Cipher.getInstance(ALGORITMO_CIFRA)
        val gcmSpec = GCMParameterSpec(TAMANHO_TAG_GCM_BITS, iv)
        cipher.init(Cipher.DECRYPT_MODE, chave, gcmSpec)

        val bytesPlanos = cipher.doFinal(ciphertextWithTag)
        return String(bytesPlanos, Charsets.UTF_8)
    }

    /**
     * Se o texto não começar com "enc:v1:", retorna o texto original sem alterações
     * (100% retrocompatível com senhas, notas e espaços legados em texto plano).
     */
    fun descriptografarSeNecessario(textoOuPayload: String, chave: SecretKey): String {
        if (!ehCriptografado(textoOuPayload)) return textoOuPayload
        return descriptografar(textoOuPayload, chave)
    }

    fun criarConfiguracaoInicial(
        passphrase: String,
        iteracoes: Int = ITERACOES_PADRAO
    ): ConfiguracaoZeroKnowledge {
        val saltB64 = gerarSaltBase64(TAMANHO_SALT_BYTES)
        val chave = derivarChave(passphrase, saltB64, iteracoes)
        val verificadorZk = criptografar(VERIFICADOR_ZK_CONSTANTE, chave)
        return ConfiguracaoZeroKnowledge(
            saltB64 = saltB64,
            iteracoes = iteracoes,
            verificadorZk = verificadorZk,
            chave = chave
        )
    }

    fun validarChaveComVerificador(chave: SecretKey, verificadorZk: String): Boolean {
        if (verificadorZk.isBlank() || !ehCriptografado(verificadorZk)) return false
        return try {
            descriptografar(verificadorZk, chave) == VERIFICADOR_ZK_CONSTANTE
        } catch (_: Exception) {
            false
        }
    }

    fun verificarEDerivarChave(
        passphrase: String,
        saltB64: String,
        verificadorZk: String,
        iteracoes: Int = ITERACOES_PADRAO
    ): SecretKey {
        val chave = derivarChave(passphrase, saltB64, iteracoes)
        val valido = validarChaveComVerificador(chave, verificadorZk)
        if (!valido) {
            throw SecurityException("Chave Mestra incorreta para o Cofre Zero-Knowledge desta família.")
        }
        return chave
    }

    fun sha256Hex(entrada: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(entrada.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}

/**
 * Gerenciador de Sessão da Chave Zero-Knowledge em memória RAM,
 * com suporte a cofre local blindado por Hardware AndroidKeyStore + GerenciadorBiometria.
 */
object GerenciadorChaveZeroKnowledge {
    private const val PREFS_ZK_BIOMETRIA = "familia_os_zk_keystore_prefs"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val ALIAS_KEYSTORE = "familia_os_zk_master_wrap_v1"
    private const val CHAVE_PADRAO = "default"

    private val chavesEmMemoria = ConcurrentHashMap<String, SecretKey>()

    private val _versaoSessao = MutableStateFlow(0L)
    val versaoSessao: StateFlow<Long> = _versaoSessao.asStateFlow()

    private fun normalizarFamiliaId(familiaId: String?): String {
        return familiaId?.trim()?.takeIf { it.isNotBlank() } ?: CHAVE_PADRAO
    }

    private fun notificarMudanca() {
        _versaoSessao.value = _versaoSessao.value + 1L
    }

    fun definirChaveSessao(chave: SecretKey, familiaId: String? = null) {
        chavesEmMemoria[normalizarFamiliaId(familiaId)] = chave
        notificarMudanca()
    }

    fun obterChaveSessao(familiaId: String? = null): SecretKey? {
        val id = normalizarFamiliaId(familiaId)
        return chavesEmMemoria[id] ?: chavesEmMemoria[CHAVE_PADRAO]
    }

    fun temChaveAtiva(familiaId: String? = null): Boolean {
        return obterChaveSessao(familiaId) != null
    }

    fun limparChaveSessao(familiaId: String? = null) {
        if (familiaId.isNullOrBlank()) {
            chavesEmMemoria.clear()
        } else {
            chavesEmMemoria.remove(normalizarFamiliaId(familiaId))
        }
        notificarMudanca()
    }

    fun criptografarSeAtiva(textoPlano: String, familiaId: String? = null): String {
        if (textoPlano.isEmpty() || CriptografiaZeroKnowledge.ehCriptografado(textoPlano)) {
            return textoPlano
        }
        val chave = obterChaveSessao(familiaId) ?: return textoPlano
        return CriptografiaZeroKnowledge.criptografar(textoPlano, chave)
    }

    /**
     * Se não começar com "enc:v1:", retorna o texto original.
     * Se começar com "enc:v1:" e a chave estiver em memória, descriptografa.
     * Caso o cofre esteja bloqueado ou a chave não bata, retorna [fallbackBloqueado] (ou o payload original se null).
     */
    fun descriptografarSeNecessario(
        textoOuPayload: String,
        familiaId: String? = null,
        fallbackBloqueado: String? = null
    ): String {
        if (!CriptografiaZeroKnowledge.ehCriptografado(textoOuPayload)) {
            return textoOuPayload
        }
        val chave = obterChaveSessao(familiaId) ?: return (fallbackBloqueado ?: textoOuPayload)
        return try {
            CriptografiaZeroKnowledge.descriptografar(textoOuPayload, chave)
        } catch (_: Exception) {
            fallbackBloqueado ?: textoOuPayload
        }
    }

    private fun obterOuCriarChaveKeyStore(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existente = keyStore.getKey(ALIAS_KEYSTORE, null) as? SecretKey
        if (existente != null) return existente

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            ALIAS_KEYSTORE,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    fun salvarChaveProtegidaPorBiometria(
        context: Context,
        familiaId: String,
        chave: SecretKey
    ): Boolean {
        return try {
            val wrapKey = obterOuCriarChaveKeyStore()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, wrapKey)
            val ivB64 = CriptografiaZeroKnowledge.codificarBase64(cipher.iv)
            val rawB64 = CriptografiaZeroKnowledge.exportarChaveBase64(chave)
            val cifrado = cipher.doFinal(rawB64.toByteArray(Charsets.UTF_8))
            val cifradoB64 = CriptografiaZeroKnowledge.codificarBase64(cifrado)

            val prefs = context.getSharedPreferences(PREFS_ZK_BIOMETRIA, Context.MODE_PRIVATE)
            prefs.edit()
                .putString("zk_wrap_${normalizarFamiliaId(familiaId)}", "$ivB64:$cifradoB64")
                .apply()
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun temChaveSalvaComBiometria(context: Context, familiaId: String): Boolean {
        return try {
            val prefs = context.getSharedPreferences(PREFS_ZK_BIOMETRIA, Context.MODE_PRIVATE)
            !prefs.getString("zk_wrap_${normalizarFamiliaId(familiaId)}", null).isNullOrBlank()
        } catch (_: Throwable) {
            false
        }
    }

    fun removerChaveSalvaComBiometria(context: Context, familiaId: String) {
        try {
            val prefs = context.getSharedPreferences(PREFS_ZK_BIOMETRIA, Context.MODE_PRIVATE)
            prefs.edit().remove("zk_wrap_${normalizarFamiliaId(familiaId)}").apply()
        } catch (_: Throwable) {}
    }

    private fun recuperarChaveDoKeyStoreInterno(context: Context, familiaId: String): SecretKey? {
        return try {
            val prefs = context.getSharedPreferences(PREFS_ZK_BIOMETRIA, Context.MODE_PRIVATE)
            val envelope = prefs.getString("zk_wrap_${normalizarFamiliaId(familiaId)}", null) ?: return null
            val idx = envelope.indexOf(':')
            if (idx <= 0) return null
            val iv = CriptografiaZeroKnowledge.decodificarBase64(envelope.substring(0, idx))
            val cifrado = CriptografiaZeroKnowledge.decodificarBase64(envelope.substring(idx + 1))

            val wrapKey = obterOuCriarChaveKeyStore()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, wrapKey, GCMParameterSpec(128, iv))
            val rawB64 = String(cipher.doFinal(cifrado), Charsets.UTF_8)
            CriptografiaZeroKnowledge.importarChaveBase64(rawB64)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Desbloqueia a chave AES-256-GCM salva localmente exigindo autenticação real
     * via [GerenciadorBiometria] (impressão digital, face ou credencial do dispositivo).
     */
    fun desbloquearComBiometria(
        activity: FragmentActivity,
        familiaId: String,
        verificadorZkRemoto: String? = null,
        aoSucesso: (SecretKey) -> Unit,
        aoErro: (String) -> Unit
    ) {
        if (!temChaveSalvaComBiometria(activity, familiaId)) {
            aoErro("Nenhuma Chave Mestra salva com biometria neste aparelho.")
            return
        }
        if (!GerenciadorBiometria.podeAutenticarComBiometria(activity)) {
            aoErro("Biometria indisponível neste aparelho. Digite sua Chave Mestra.")
            return
        }

        GerenciadorBiometria.solicitarAutenticacao(
            activity = activity,
            titulo = "Desbloquear Cofre Zero-Knowledge",
            subtitulo = "Autentique com biometria para ativar a criptografia AES-256-GCM",
            aoSucesso = {
                val chave = recuperarChaveDoKeyStoreInterno(activity, familiaId)
                if (chave == null) {
                    removerChaveSalvaComBiometria(activity, familiaId)
                    aoErro("Chave local expirada. Informe a Chave Mestra para reativar a biometria.")
                    return@solicitarAutenticacao
                }
                if (!verificadorZkRemoto.isNullOrBlank() &&
                    !CriptografiaZeroKnowledge.validarChaveComVerificador(chave, verificadorZkRemoto)
                ) {
                    removerChaveSalvaComBiometria(activity, familiaId)
                    aoErro("A Chave Mestra da família foi alterada. Digite a nova Chave Mestra.")
                    return@solicitarAutenticacao
                }
                definirChaveSessao(chave, familiaId)
                aoSucesso(chave)
            },
            aoErro = { msg -> aoErro(msg) }
        )
    }
}
