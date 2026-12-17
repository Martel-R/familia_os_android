package br.com.raevan.familialm.dados.sessao

import br.com.raevan.familialm.dominio.modelos.EscopoMuse
import br.com.raevan.familialm.dominio.modelos.MensagemMuse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CacheConversaEvTest {

    private val familiaId = "fam-teste-cache"

    @Before
    fun limpar() {
        CacheConversaEv.limparEscopo(familiaId, EscopoMuse.FAMILIA, null)
        CacheConversaEv.limparEscopo(familiaId, EscopoMuse.PESSOAL, "user-1")
    }

    @Test
    fun preservaConversaLocalQuandoServidorRetornaListaVazia() {
        val msgUser = MensagemMuse(id = "u-1", papel = "user", conteudo = "Oi Ev, apaga a luz")
        val msgBot = MensagemMuse(id = "a-1", papel = "assistant", conteudo = "Luz da sala desligada!")

        CacheConversaEv.adicionarMensagem(familiaId, EscopoMuse.FAMILIA, null, msgUser)
        CacheConversaEv.adicionarMensagem(familiaId, EscopoMuse.FAMILIA, null, msgBot)

        val resultado = CacheConversaEv.mesclarComServidor(
            familiaId = familiaId,
            escopo = EscopoMuse.FAMILIA,
            usuarioId = null,
            remotas = emptyList()
        )

        assertEquals(2, resultado.size)
        assertEquals("Oi Ev, apaga a luz", resultado[0].conteudo)
        assertEquals("Luz da sala desligada!", resultado[1].conteudo)
    }

    @Test
    fun isolaEscopoPessoalDoEscopoFamiliaEPersisteRascunho() {
        CacheConversaEv.adicionarMensagem(
            familiaId,
            EscopoMuse.FAMILIA,
            null,
            MensagemMuse(id = "u-fam", papel = "user", conteudo = "Mensagem da casa")
        )
        CacheConversaEv.adicionarMensagem(
            familiaId,
            EscopoMuse.PESSOAL,
            "user-1",
            MensagemMuse(id = "u-pes", papel = "user", conteudo = "Segredo pessoal")
        )
        CacheConversaEv.salvarRascunho(familiaId, EscopoMuse.FAMILIA, null, "Rascunho em andamento")

        val convFamilia = CacheConversaEv.obterConversas(familiaId, EscopoMuse.FAMILIA, null)
        val convPessoal = CacheConversaEv.obterConversas(familiaId, EscopoMuse.PESSOAL, "user-1")

        assertEquals(1, convFamilia.size)
        assertEquals("Mensagem da casa", convFamilia.first().conteudo)
        assertEquals(1, convPessoal.size)
        assertEquals("Segredo pessoal", convPessoal.first().conteudo)
        assertEquals("Rascunho em andamento", CacheConversaEv.obterRascunho(familiaId, EscopoMuse.FAMILIA, null))
        assertTrue(CacheConversaEv.obterRascunho(familiaId, EscopoMuse.PESSOAL, "user-1").isEmpty())
    }
}
