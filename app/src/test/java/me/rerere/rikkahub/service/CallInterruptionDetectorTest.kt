package me.rerere.rikkahub.service

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallInterruptionDetectorTest {
    @Test fun noiseCannotBypassTranscriptCheck() {
        val path = "src/main/java/me/rerere/rikkahub/service/VoiceCallService.kt"
        val body = listOf(File(path), File("app/$path")).first { it.isFile }.readText()
            .substringAfter("private fun startInterruptDetection()")
            .substringBefore("fun interruptSpeaking()")
        assertTrue(body.contains("detector.sample("))
        assertFalse(body.contains("amplitude", ignoreCase = true))
        val detector = CallInterruptionDetector("")
        repeat(40) { assertFalse(detector.sample("", false)) }
    }

    @Test fun oldTextPunctuationAndSingleCharacterDoNotInterrupt() {
        val detector = CallInterruptionDetector("上一句。")
        for (text in listOf("", "上一句", "上一句！", "上一句，嗯。", "上一句 嗯！", "修改后的旧句子")) {
            repeat(2) { assertFalse(detector.sample(text, false)) }
        }
    }

    @Test fun growingAndFinalOnlyTranscriptsBothWork() {
        val streaming = CallInterruptionDetector("之前")
        assertFalse(streaming.sample("之前，等", false))
        assertFalse(streaming.sample("之前，等一", false))
        assertTrue(streaming.sample("之前，等一下！", false))
        val finalOnly = CallInterruptionDetector("")
        assertFalse(finalOnly.sample("停止", false))
        assertTrue(finalOnly.sample("停止", false))
    }

    @Test fun correctionSilenceAndMuteBreakConfirmation() {
        val detector = CallInterruptionDetector("")
        assertFalse(detector.sample("你好", false))
        assertFalse(detector.sample("再见", false))
        assertFalse(detector.sample("", false))
        assertFalse(detector.sample("再见", false))
        assertFalse(detector.sample("再见", true))
        assertFalse(detector.sample("再见", false))
        assertFalse(detector.sample("再见 等等", false))
        assertTrue(detector.sample("再见 等等", false))
    }

    @Test fun caseRevisionInBaselineDoesNotBlockBargeIn() {
        val detector = CallInterruptionDetector("hello")
        assertFalse(detector.sample("Hello, wait", false))
        assertTrue(detector.sample("Hello, wait", false))
    }
}
