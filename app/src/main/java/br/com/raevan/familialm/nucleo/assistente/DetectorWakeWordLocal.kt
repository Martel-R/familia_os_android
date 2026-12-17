package br.com.raevan.familialm.nucleo.assistente

import java.text.Normalizer

data class ResultadoWakeWord(
    val detectado: Boolean,
    val gatilhoDetectado: String = "",
    val comandoDireto: String = ""
)

/**
 * Detector fonético local em Português-BR para a palavra de ativação da Ev
 * ("Ei Ev", "Oi Ev", "Ok Ev", "Hey Ev", "Olá Ev", "Fala Ev") sem envio contínuo para a nuvem.
 * Suporta extração imediata do comando quando falado na mesma frase
 * (ex: "Oi Ev, desliga a luz da lateral" -> comandoDireto = "desliga a luz da lateral").
 */
object DetectorWakeWordLocal {

    private val PREFIXOS_SAUDACAO = listOf(
        "ok",
        "okay",
        "okey",
        "oquei",
        "o que",
        "oi",
        "ei",
        "hey",
        "ola",
        "e ai",
        "fala",
        "acorda"
    )

    // Variações fonéticas reais geradas pelo Whisper PT-BR e STT Android ao pronunciar "Ev"
    private val VARIACOES_FONETICAS_EV = listOf(
        "ev",
        "eve",
        "evi",
        "evy",
        "eva",
        "evelyn",
        "e v",
        "eh v",
        "e ver",
        "e ve",
        "e vi",
        "eh ver",
        "eh ve",
        "eh vi",
        "hevi",
        "heve",
        "heavy",
        "hebi",
        "heb",
        "ever",
        "ervi",
        "ivy",
        "ivi"
    )

    private val REGEX_GATILHOS: List<Pair<String, Regex>> by lazy {
        val lista = mutableListOf<Pair<String, Regex>>()
        for (pref in PREFIXOS_SAUDACAO) {
            val prefFlex = pref.split(" ").joinToString("[,.;:!?\\-\\s]+") { Regex.escape(it) }
            for (nome in VARIACOES_FONETICAS_EV) {
                val rotulo = "$pref $nome"
                val nomeFlex = nome.split(" ").joinToString("[,.;:!?\\-\\s]+") { Regex.escape(it) }
                val padrao = Regex(
                    "^\\s*(?:.*?\\b)?$prefFlex[,.;:!?\\-\\s]+$nomeFlex\\b[,.:;!?\\-\\s]*(.*)$",
                    RegexOption.IGNORE_CASE
                )
                lista.add(rotulo to padrao)
            }
        }
        // Também aceita "Ev" direto no início da frase quando seguido de verbo/comando ou isolado
        lista.add(
            "ev" to Regex(
                "^\\s*(?:ev|eve|evi)\\b[,.:;!?\\-\\s]*(.*)$",
                RegexOption.IGNORE_CASE
            )
        )
        lista
    }

    fun normalizarSemAcentos(texto: String): String {
        if (texto.isBlank()) return ""
        val nfd = Normalizer.normalize(texto.trim(), Normalizer.Form.NFD)
        return nfd.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun analisar(transcricaoBruta: String): ResultadoWakeWord {
        val limpoOriginal = transcricaoBruta.trim()
        if (limpoOriginal.isBlank()) return ResultadoWakeWord(detectado = false)

        val norm = normalizarSemAcentos(limpoOriginal).lowercase()

        for ((rotulo, regex) in REGEX_GATILHOS) {
            val match = regex.find(norm) ?: continue
            val restoNorm = match.groupValues.getOrNull(1).orEmpty().trim()
            val comandoOriginal = extrairComandoPreservandoAcentos(limpoOriginal, restoNorm)
            return ResultadoWakeWord(
                detectado = true,
                gatilhoDetectado = rotulo,
                comandoDireto = comandoOriginal
            )
        }

        return ResultadoWakeWord(detectado = false)
    }

    private fun extrairComandoPreservandoAcentos(original: String, restoNormalizado: String): String {
        if (restoNormalizado.isBlank()) return ""
        val origNorm = normalizarSemAcentos(original).lowercase()
        val idx = origNorm.lastIndexOf(restoNormalizado)
        if (idx >= 0 && idx <= original.length) {
            if (origNorm.length == original.trim().replace(Regex("\\s+"), " ").length) {
                val origCompactado = original.trim().replace(Regex("\\s+"), " ")
                return origCompactado.substring(idx).trim(' ', ',', '.', ':', ';', '-', '!', '?')
            }
        }
        return restoNormalizado.trim(' ', ',', '.', ':', ';', '-', '!', '?')
    }
}
