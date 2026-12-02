package com.fersaiyan.cyanbridge.shared.assistant

/**
 * A light check of which language a spoken reply is written in, for the Latin-script app languages. Small models
 * that hear the question as audio (Gemma 4 E2B) sometimes take English for Spanish or French and answer in it, even
 * when told to reply in the app language; [SpokenQuestionFlow] uses this to catch such a reply before it is spoken.
 *
 * It counts common function words of each language (and a few letters only one of them uses). It only names a
 * language when the text clearly leans to it, so a short or mixed reply ("Gracias means thank you.") is not flagged.
 */
object ReplyLanguage {
    /** Languages the check can tell apart, with their English names for the correction note. */
    val NAMES = mapOf(
        "en" to "English",
        "es" to "Spanish",
        "fr" to "French",
        "pt" to "Portuguese",
        "it" to "Italian",
        "de" to "German",
    )

    /** Words a reply needs before its language is judged while it streams. */
    const val MIN_WORDS = 5

    private val WORDS: Map<String, Set<String>> = mapOf(
        "en" to setOf(
            "the", "and", "is", "are", "was", "it", "it's", "you", "your", "of", "to", "in", "on", "that", "this",
            "with", "for", "be", "have", "has", "not", "can", "will", "about", "at", "from", "they", "there", "what",
            "which", "would", "or", "but", "if", "its", "i", "i'm", "it’s", "an", "by", "so", "do", "does",
        ),
        "es" to setOf(
            "el", "la", "los", "las", "es", "son", "está", "están", "y", "que", "de", "del", "en", "un", "una", "por",
            "para", "con", "no", "sí", "tu", "su", "se", "lo", "pero", "como", "hay", "muy", "más", "puedes", "eso",
            "esto", "esta", "este", "también", "al", "unos", "unas", "hoy", "mañana",
        ),
        "fr" to setOf(
            "le", "la", "les", "est", "sont", "et", "que", "qui", "de", "du", "des", "en", "un", "une", "pour", "avec",
            "pas", "ne", "vous", "tu", "il", "elle", "ce", "c'est", "c’est", "mais", "comme", "très", "plus", "au",
            "aux", "sur", "dans", "je", "nous", "votre", "aujourd'hui",
        ),
        "pt" to setOf(
            "o", "a", "os", "as", "é", "são", "está", "e", "que", "de", "do", "da", "dos", "das", "em", "no", "na",
            "um", "uma", "para", "com", "não", "você", "seu", "sua", "mas", "como", "muito", "mais", "isso", "hoje",
        ),
        "it" to setOf(
            "il", "lo", "la", "gli", "le", "è", "sono", "e", "che", "di", "del", "della", "in", "un", "una", "per",
            "con", "non", "sì", "tu", "ma", "come", "molto", "più", "questo", "questa", "oggi", "nel", "alla",
        ),
        "de" to setOf(
            "der", "die", "das", "ist", "sind", "und", "zu", "den", "dem", "ein", "eine", "nicht", "mit", "für", "auf",
            "es", "ich", "du", "sie", "wir", "aber", "wie", "sehr", "mehr", "heute", "auch", "im", "von", "bei",
        ),
    )

    /** Letters that point to one language (each counts as one word for it). */
    private val LETTERS = mapOf(
        'ñ' to "es", '¿' to "es", '¡' to "es",
        'ç' to "fr", 'è' to "fr", 'ê' to "fr", 'à' to "fr", 'ù' to "fr", 'œ' to "fr",
        'ã' to "pt", 'õ' to "pt",
        'ß' to "de", 'ä' to "de", 'ö' to "de", 'ü' to "de",
    )

    private val TOKEN = Regex("""[\p{L}'’]+""")

    /** "en" for "en-US"; null for a blank tag. */
    fun primary(languageTag: String?): String? =
        languageTag?.trim()?.substringBefore('-')?.substringBefore('_')?.lowercase()?.takeIf { it.isNotEmpty() }

    /** True when the check can judge replies for [languageTag] (one of [NAMES]). */
    fun supports(languageTag: String?): Boolean = primary(languageTag) in NAMES

    fun wordCount(text: String): Int = TOKEN.findAll(text).count()

    /**
     * The language [text] is written in, or null when it is too short or not clearly one language. A language wins
     * only with at least two of its words more than any other language has, and at least a fifth of all the words.
     */
    fun detect(text: String): String? {
        val tokens = TOKEN.findAll(text.lowercase()).map { it.value.trim('\'', '’') }.filter { it.isNotEmpty() }.toList()
        if (tokens.size < 3) return null
        val scores = NAMES.keys.associateWith { lang -> tokens.count { it in WORDS.getValue(lang) } }.toMutableMap()
        for (ch in text.lowercase()) LETTERS[ch]?.let { scores[it] = scores.getValue(it) + 1 }
        val ranked = scores.entries.sortedByDescending { it.value }
        val best = ranked[0]
        val second = ranked[1].value
        if (best.value < 2 || best.value - second < 2) return null
        if (best.value * 5 < tokens.size) return null
        return best.key
    }

    /** True when [text] is clearly written in a language other than [languageTag] (never for unsupported tags). */
    fun isOffTarget(text: String, languageTag: String?): Boolean {
        val target = primary(languageTag)?.takeIf { it in NAMES } ?: return false
        val found = detect(text) ?: return false
        return found != target
    }

    /** The conversation turn that asks for the last reply again in the app language. */
    fun correctionNote(languageTag: String): String {
        val name = NAMES[primary(languageTag)] ?: languageTag
        return "Your last reply was not in $name. Give the same answer again in $name only, starting with [answer]."
    }

    /** The extra instruction of an answer made again from the recording. */
    fun strictNote(languageTag: String): String {
        val name = NAMES[primary(languageTag)] ?: languageTag
        return "Answer only in $name, whatever language the recording sounds like."
    }
}
