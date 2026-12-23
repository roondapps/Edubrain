package com.edubrain.mobile.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Qwen3OutputParserTest {
    @Test
    fun normalAnswerIsPassedThrough() {
        val parser = Qwen3OutputParser()
        val streamed = parser.accept("Halo, ini jawaban.")

        assertEquals("Halo, ini jawaban.", streamed)
        assertEquals(
            Qwen3OutputResult.FinalAnswer("Halo, ini jawaban."),
            parser.finish(),
        )
    }

    @Test
    fun thinkBlockIsNeverEmittedAndFinalAnswerStreams() {
        val parser = Qwen3OutputParser()
        val visible = buildString {
            listOf(
                "<thi",
                "nk>Internal reasoning in English.",
                "</thi",
                "nk>\nIni jawaban akhir dalam Bahasa Indonesia.",
            ).forEach { append(parser.accept(it)) }
        }

        assertFalse(visible.contains("Internal reasoning"))
        assertFalse(visible.contains("<think>"))
        assertEquals("Ini jawaban akhir dalam Bahasa Indonesia.", visible.trim())
        assertEquals(
            Qwen3OutputResult.FinalAnswer("Ini jawaban akhir dalam Bahasa Indonesia."),
            parser.finish(),
        )
    }

    @Test
    fun analysisAndFinalChannelsKeepOnlyFinalContent() {
        val parser = Qwen3OutputParser()
        val visible = parser.accept("<|channel|>analysis\nprivate thought<|channel|>final\nJawaban.")

        assertEquals("Jawaban.", visible)
        assertEquals(Qwen3OutputResult.FinalAnswer("Jawaban."), parser.finish())
    }

    @Test
    fun thinkingWithoutFinalAnswerReturnsExplicitEmptyResult() {
        val parser = Qwen3OutputParser()
        assertEquals("", parser.accept("<think>Private thought only"))

        assertEquals(Qwen3OutputResult.NoFinalAnswer, parser.finish())
    }

    @Test
    fun finalAnswerIsEmittedIncrementally() {
        val parser = Qwen3OutputParser()
        assertEquals("Matahari", parser.accept("Matahari"))
        assertEquals(" dan planet", parser.accept(" dan planet"))
        assertEquals(
            Qwen3OutputResult.FinalAnswer("Matahari dan planet"),
            parser.finish(),
        )
    }

    @Test
    fun cancellationSuppressesFurtherOutputAndDoesNotProduceSuccess() {
        val parser = Qwen3OutputParser()
        assertEquals("", parser.accept("<think>Private reasoning"))
        parser.cancel()

        assertEquals("", parser.accept("</think>Jawaban yang terlambat"))
        assertEquals(Qwen3OutputResult.Cancelled, parser.finish())
    }
}
