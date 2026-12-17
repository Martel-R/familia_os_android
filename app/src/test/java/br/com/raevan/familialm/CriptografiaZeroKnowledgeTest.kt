package br.com.raevan.familialm

import br.com.raevan.familialm.nucleo.seguranca.CriptografiaZeroKnowledge
import org.junit.Assert.*
import org.junit.Test

class CriptografiaZeroKnowledgeTest {

    @Test
    fun `roundtrip PBKDF2 310k e AES-256-GCM compativel com formato enc_v1`() {
        val setup = CriptografiaZeroKnowledge.criarConfiguracaoInicial("SenhaMestraFamilia2026!")
        assertTrue(setup.verificadorZk.startsWith("enc:v1:"))

        val chaveValidada = CriptografiaZeroKnowledge.verificarEDerivarChave(
            passphrase = "SenhaMestraFamilia2026!",
            saltB64 = setup.saltB64,
            verificadorZk = setup.verificadorZk,
            iteracoes = setup.iteracoes
        )

        val segredoOriginal = "MinhaSenhaSuperSecreta#Wifi2026"
        val cifrado = CriptografiaZeroKnowledge.criptografar(segredoOriginal, chaveValidada)
        assertTrue(cifrado.startsWith("enc:v1:"))
        assertFalse(cifrado.contains(segredoOriginal))

        val decifrado = CriptografiaZeroKnowledge.descriptografar(cifrado, chaveValidada)
        assertEquals(segredoOriginal, decifrado)
    }

    @Test(expected = SecurityException::class)
    fun `rejeita chave incorreta ou ciphertext adulterado`() {
        val setup = CriptografiaZeroKnowledge.criarConfiguracaoInicial("ChaveCorreta#1")
        CriptografiaZeroKnowledge.verificarEDerivarChave(
            passphrase = "ChaveInvasor#2",
            saltB64 = setup.saltB64,
            verificadorZk = setup.verificadorZk,
            iteracoes = setup.iteracoes
        )
    }
}
