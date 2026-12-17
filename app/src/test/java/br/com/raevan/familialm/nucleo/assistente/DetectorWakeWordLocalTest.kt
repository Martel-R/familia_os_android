package br.com.raevan.familialm.nucleo.assistente

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DetectorWakeWordLocalTest {

    @Test
    fun `detecta Oi Ev e Ei Ev isolados e com variacoes foneticas`() {
        assertTrue(DetectorWakeWordLocal.analisar("Oi Ev").detectado)
        assertTrue(DetectorWakeWordLocal.analisar("Ok Ev").detectado)
        assertTrue(DetectorWakeWordLocal.analisar("ok e v").detectado)
        assertTrue(DetectorWakeWordLocal.analisar("Oquei Ev").detectado)
        assertTrue(DetectorWakeWordLocal.analisar("o que e v").detectado)
        assertTrue(DetectorWakeWordLocal.analisar("Ok Hebi").detectado)
        assertTrue(DetectorWakeWordLocal.analisar("Ei Ev!").detectado)
        assertTrue(DetectorWakeWordLocal.analisar("Ok Eve").detectado)
        assertTrue(DetectorWakeWordLocal.analisar("Olá Evi").detectado)
        assertTrue(DetectorWakeWordLocal.analisar("Fala Eva").detectado)
        assertTrue(DetectorWakeWordLocal.analisar("Ok é ver.").detectado)
        assertTrue(DetectorWakeWordLocal.analisar("Oi, é ver.").detectado)
        assertTrue(DetectorWakeWordLocal.analisar("Ok, Ev!").detectado)
    }

    @Test
    fun `extrai comando direto de desligar luz falado na mesma frase`() {
        val r1 = DetectorWakeWordLocal.analisar("Oi Ev, desliga a luz da lateral")
        assertTrue(r1.detectado)
        assertEquals("desliga a luz da lateral", r1.comandoDireto)

        val r2 = DetectorWakeWordLocal.analisar("Ei Eve apaga a luz do escritório!")
        assertTrue(r2.detectado)
        assertEquals("apaga a luz do escritório", r2.comandoDireto)

        val r3 = DetectorWakeWordLocal.analisar("Ok Ev qual o resumo dos nossos gastos?")
        assertTrue(r3.detectado)
        assertEquals("qual o resumo dos nossos gastos", r3.comandoDireto)

        val r4 = DetectorWakeWordLocal.analisar("OK EV. Apaga a luz da sala.")
        assertTrue(r4.detectado)
        assertEquals("Apaga a luz da sala", r4.comandoDireto)
    }

    @Test
    fun `ignora conversas normais sem palavra de ativacao`() {
        assertFalse(DetectorWakeWordLocal.analisar("bom dia pessoal vamos almoçar").detectado)
        assertFalse(DetectorWakeWordLocal.analisar("o evento começa às oito horas").detectado)
        assertFalse(DetectorWakeWordLocal.analisar("").detectado)
    }
}
