package me.rerere.rikkahub.service

/** One detector per spoken reply. Some providers deliver a whole utterance in one update. */
internal class CallInterruptionDetector(initialTranscript: String) {
    private var baseline = initialTranscript.filter(Char::isLetterOrDigit)
    private var candidate: String? = null

    fun sample(transcript: String, muted: Boolean): Boolean {
        val text = transcript.filter(Char::isLetterOrDigit)
        if (muted || transcript.isBlank()) {
            if (muted) baseline = text
            candidate = null
            return false
        }
        // A correction of existing words alone is not evidence of new speech.
        val next = if (text.startsWith(baseline, ignoreCase = true) && text.length >= baseline.length + 2) {
            text.substring(baseline.length, baseline.length + 2).lowercase()
        } else null
        val confirmed = next != null && next == candidate
        candidate = next
        return confirmed
    }
}
