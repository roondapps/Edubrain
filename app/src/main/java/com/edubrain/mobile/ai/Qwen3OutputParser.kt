package com.edubrain.mobile.ai

sealed interface Qwen3OutputResult {
    data class FinalAnswer(val text: String) : Qwen3OutputResult
    data object NoFinalAnswer : Qwen3OutputResult
    data object Cancelled : Qwen3OutputResult
}

class Qwen3OutputParser {
    private enum class State { PREFIX, THINKING, FINAL, CANCELLED }

    private val pending = StringBuilder()
    private val answer = StringBuilder()
    private var state = State.PREFIX

    @Synchronized
    fun accept(chunk: String): String {
        if (state == State.CANCELLED || chunk.isEmpty()) return ""
        pending.append(chunk)
        val visible = StringBuilder()

        while (pending.isNotEmpty() && state != State.CANCELLED) {
            val markers = when (state) {
                State.PREFIX -> PREFIX_MARKERS
                State.THINKING -> THINKING_END_MARKERS
                State.FINAL -> ALL_MARKERS
                State.CANCELLED -> emptyList()
            }
            val marker = markers
                .mapNotNull { candidate ->
                    val index = pending.indexOf(candidate)
                    if (index >= 0) index to candidate else null
                }
                .minByOrNull { it.first }

            if (marker != null) {
                val (index, value) = marker
                if (state == State.FINAL || (state == State.PREFIX && value == FINAL_CHANNEL)) {
                    appendVisible(pending.substring(0, index), visible)
                }
                pending.delete(0, index + value.length)
                state = when (value) {
                    THINK_START, ANALYSIS_CHANNEL -> State.THINKING
                    THINK_END, FINAL_CHANNEL -> State.FINAL
                    else -> state
                }
                discardChannelSeparator()
                continue
            }

            val possibleMarkerSuffix = longestPossibleMarkerSuffix()
            val safeLength = pending.length - possibleMarkerSuffix
            when (state) {
                State.PREFIX -> {
                    if (safeLength == 0) break
                    appendVisible(pending.substring(0, safeLength), visible)
                    state = State.FINAL
                    pending.delete(0, safeLength)
                }
                State.THINKING -> {
                    if (safeLength > 0) pending.delete(0, safeLength)
                    break
                }
                State.FINAL -> {
                    if (safeLength == 0) break
                    appendVisible(pending.substring(0, safeLength), visible)
                    pending.delete(0, safeLength)
                }
                State.CANCELLED -> pending.clear()
            }
        }
        return visible.toString()
    }

    @Synchronized
    fun cancel() {
        pending.clear()
        state = State.CANCELLED
    }

    @Synchronized
    fun finish(): Qwen3OutputResult {
        if (state == State.CANCELLED) return Qwen3OutputResult.Cancelled
        if (state == State.THINKING) {
            pending.clear()
            return Qwen3OutputResult.NoFinalAnswer
        }

        if (state == State.PREFIX || state == State.FINAL) {
            val incompleteMarkerLength = longestPossibleMarkerSuffix()
            val safeLength = pending.length - incompleteMarkerLength
            if (state == State.PREFIX) {
                appendVisible(pending.substring(0, safeLength), StringBuilder())
            } else if (safeLength > 0) {
                appendVisible(pending.substring(0, safeLength), StringBuilder())
            }
            pending.clear()
        }

        val text = answer.toString().trim()
        return if (text.isEmpty()) Qwen3OutputResult.NoFinalAnswer
        else Qwen3OutputResult.FinalAnswer(text)
    }

    private fun appendVisible(value: String, emitted: StringBuilder) {
        if (value.isEmpty()) return
        answer.append(value)
        emitted.append(value)
    }

    private fun discardChannelSeparator() {
        if (pending.startsWith("\r\n")) pending.delete(0, 2)
        else if (pending.startsWith("\n") || pending.startsWith("\r")) pending.deleteCharAt(0)
    }

    private fun longestPossibleMarkerSuffix(): Int {
        val markers = when (state) {
            State.PREFIX -> PREFIX_MARKERS
            State.THINKING -> THINKING_END_MARKERS
            State.FINAL -> ALL_MARKERS
            State.CANCELLED -> emptyList()
        }
        for (length in minOf(pending.length, markers.maxOfOrNull { it.length - 1 } ?: 0) downTo 1) {
            val suffix = pending.substring(pending.length - length)
            if (markers.any { it.startsWith(suffix) }) return length
        }
        return 0
    }

    private companion object {
        const val THINK_START = "<think>"
        const val THINK_END = "</think>"
        const val ANALYSIS_CHANNEL = "<|channel|>analysis"
        const val FINAL_CHANNEL = "<|channel|>final"
        val PREFIX_MARKERS = listOf(THINK_START, THINK_END, ANALYSIS_CHANNEL, FINAL_CHANNEL)
        val THINKING_END_MARKERS = listOf(THINK_END, FINAL_CHANNEL)
        val ALL_MARKERS = listOf(THINK_START, THINK_END, ANALYSIS_CHANNEL, FINAL_CHANNEL)
    }
}

class NoFinalAnswerException : IllegalStateException(
    "Model selesai tanpa menghasilkan jawaban final.",
)
