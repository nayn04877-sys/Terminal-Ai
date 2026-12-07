package com.forgelab.aiterminal.terminal

/**
 * Stateful VT100 / ANSI / xterm-256color terminal screen buffer & escape sequence parser.
 * Supports scrollback history, cursor movement, erase sequences, SGR colors, and scrollback search.
 */
class TerminalEmulator(
    initialRows: Int = 24,
    initialCols: Int = 80,
    private val maxScrollbackLines: Int = 4000
) {
    data class CellStyle(
        val fgColorArgb: Long = DEFAULT_FG,
        val bgColorArgb: Long = DEFAULT_BG,
        val bold: Boolean = false,
        val underline: Boolean = false,
        val inverse: Boolean = false
    ) {
        companion object {
            const val DEFAULT_FG = 0xFFE6EDF7L
            const val DEFAULT_BG = 0x00000000L
        }
    }

    data class TerminalLine(
        val text: String,
        val spans: List<StyledSpan> = emptyList()
    )

    data class StyledSpan(
        val start: Int,
        val endExclusive: Int,
        val style: CellStyle
    )

    var rows: Int = initialRows
        private set
    var cols: Int = initialCols
        private set

    var cursorRow: Int = 0
        private set
    var cursorCol: Int = 0
        private set

    private var currentStyle = CellStyle()
    private val scrollback = ArrayDeque<String>()
    private val screenRows = mutableListOf<StringBuilder>()
    private val escapeBuffer = StringBuilder()
    private var inEscape = false
    private var inOsc = false
    private var oscEscPending = false

    init {
        resetScreen()
    }

    @Synchronized
    fun resize(newRows: Int, newCols: Int) {
        val safeRows = newRows.coerceIn(6, 200)
        val safeCols = newCols.coerceIn(20, 400)
        while (screenRows.size < safeRows) {
            screenRows.add(StringBuilder())
        }
        while (screenRows.size > safeRows) {
            val removed = screenRows.removeAt(0).toString()
            appendScrollback(removed)
            if (cursorRow > 0) cursorRow--
        }
        rows = safeRows
        cols = safeCols
        cursorRow = cursorRow.coerceIn(0, rows - 1)
        cursorCol = cursorCol.coerceIn(0, cols - 1)
    }

    @Synchronized
    fun resetScreen() {
        screenRows.clear()
        repeat(rows) { screenRows.add(StringBuilder()) }
        cursorRow = 0
        cursorCol = 0
        currentStyle = CellStyle()
        inEscape = false
        inOsc = false
        escapeBuffer.clear()
    }

    @Synchronized
    fun clearAll() {
        scrollback.clear()
        resetScreen()
    }

    @Synchronized
    fun appendOutput(chunk: String) {
        for (ch in chunk) {
            if (inOsc) {
                if (ch == '\u0007') {
                    inOsc = false
                    oscEscPending = false
                } else if (oscEscPending && ch == '\\') {
                    inOsc = false
                    oscEscPending = false
                } else {
                    oscEscPending = (ch == '\u001b')
                }
                continue
            }

            if (inEscape) {
                escapeBuffer.append(ch)
                if (escapeBuffer.length == 1) {
                    if (ch == ']') {
                        inEscape = false
                        inOsc = true
                        escapeBuffer.clear()
                        continue
                    } else if (ch != '[' && ch != '(' && ch != ')') {
                        inEscape = false
                        escapeBuffer.clear()
                        continue
                    }
                } else if (escapeBuffer[0] == '[' && ch in '@'..'~') {
                    handleCsiSequence(escapeBuffer.substring(1, escapeBuffer.length - 1), ch)
                    inEscape = false
                    escapeBuffer.clear()
                } else if (escapeBuffer[0] != '[' && escapeBuffer.length >= 2) {
                    inEscape = false
                    escapeBuffer.clear()
                }
                continue
            }

            when (ch) {
                '\u001b' -> {
                    inEscape = true
                    escapeBuffer.clear()
                }
                '\r' -> cursorCol = 0
                '\n' -> lineFeed()
                '\b' -> if (cursorCol > 0) cursorCol--
                '\t' -> {
                    val nextStop = ((cursorCol / 8) + 1) * 8
                    val spaces = (nextStop - cursorCol).coerceAtLeast(1)
                    repeat(spaces) { writePrintable(' ') }
                }
                '\u0007' -> Unit
                else -> if (ch >= ' ') writePrintable(ch)
            }
        }
    }

    private fun writePrintable(ch: Char) {
        if (cursorCol >= cols) {
            cursorCol = 0
            lineFeed()
        }
        val line = screenRows[cursorRow]
        while (line.length < cursorCol) {
            line.append(' ')
        }
        if (cursorCol < line.length) {
            line.setCharAt(cursorCol, ch)
        } else {
            line.append(ch)
        }
        cursorCol++
    }

    private fun lineFeed() {
        if (cursorRow < rows - 1) {
            cursorRow++
        } else {
            val top = screenRows.removeAt(0).toString()
            appendScrollback(top)
            screenRows.add(StringBuilder())
        }
    }

    private fun appendScrollback(line: String) {
        scrollback.addLast(line)
        while (scrollback.size > maxScrollbackLines) {
            scrollback.removeFirst()
        }
    }

    private fun handleCsiSequence(params: String, finalChar: Char) {
        val clean = params.removePrefix("?")
        val parts = if (clean.isEmpty()) emptyList() else clean.split(';').map { it.toIntOrNull() ?: 0 }
        val p1 = parts.getOrNull(0) ?: 0
        val p2 = parts.getOrNull(1) ?: 0

        when (finalChar) {
            'A' -> cursorRow = (cursorRow - p1.coerceAtLeast(1)).coerceAtLeast(0)
            'B' -> cursorRow = (cursorRow + p1.coerceAtLeast(1)).coerceAtMost(rows - 1)
            'C' -> cursorCol = (cursorCol + p1.coerceAtLeast(1)).coerceAtMost(cols - 1)
            'D' -> cursorCol = (cursorCol - p1.coerceAtLeast(1)).coerceAtLeast(0)
            'H', 'f' -> {
                cursorRow = (p1.coerceAtLeast(1) - 1).coerceIn(0, rows - 1)
                cursorCol = (p2.coerceAtLeast(1) - 1).coerceIn(0, cols - 1)
            }
            'J' -> {
                when (p1) {
                    2, 3 -> {
                        if (p1 == 3) scrollback.clear()
                        screenRows.forEach { it.clear() }
                        cursorRow = 0
                        cursorCol = 0
                    }
                    0 -> {
                        val cur = screenRows[cursorRow]
                        if (cursorCol < cur.length) cur.delete(cursorCol, cur.length)
                        for (r in (cursorRow + 1) until rows) screenRows[r].clear()
                    }
                    1 -> {
                        for (r in 0 until cursorRow) screenRows[r].clear()
                        val cur = screenRows[cursorRow]
                        for (c in 0 until minOf(cursorCol + 1, cur.length)) cur.setCharAt(c, ' ')
                    }
                }
            }
            'K' -> {
                val cur = screenRows[cursorRow]
                when (p1) {
                    0 -> if (cursorCol < cur.length) cur.delete(cursorCol, cur.length)
                    1 -> for (c in 0 until minOf(cursorCol + 1, cur.length)) cur.setCharAt(c, ' ')
                    2 -> cur.clear()
                }
            }
            'm' -> {
                if (parts.isEmpty() || (parts.size == 1 && parts[0] == 0)) {
                    currentStyle = CellStyle()
                } else {
                    for (code in parts) {
                        when (code) {
                            0 -> currentStyle = CellStyle()
                            1 -> currentStyle = currentStyle.copy(bold = true)
                            4 -> currentStyle = currentStyle.copy(underline = true)
                            7 -> currentStyle = currentStyle.copy(inverse = true)
                            30 -> currentStyle = currentStyle.copy(fgColorArgb = 0xFF1E293BL)
                            31 -> currentStyle = currentStyle.copy(fgColorArgb = 0xFFFF5C8AL)
                            32 -> currentStyle = currentStyle.copy(fgColorArgb = 0xFF22E58AL)
                            33 -> currentStyle = currentStyle.copy(fgColorArgb = 0xFFFACC15L)
                            34 -> currentStyle = currentStyle.copy(fgColorArgb = 0xFF38BDF8L)
                            35 -> currentStyle = currentStyle.copy(fgColorArgb = 0xFFC084FCL)
                            36 -> currentStyle = currentStyle.copy(fgColorArgb = 0xFF00E5FFL)
                            37 -> currentStyle = currentStyle.copy(fgColorArgb = 0xFFF1F5F9L)
                            39 -> currentStyle = currentStyle.copy(fgColorArgb = CellStyle.DEFAULT_FG)
                        }
                    }
                }
            }
        }
    }

    @Synchronized
    fun getTranscriptLines(): List<String> {
        val all = ArrayList<String>(scrollback.size + screenRows.size)
        all.addAll(scrollback)
        // Trim trailing blank rows on active screen for clean scroll view
        var lastNonEmpty = screenRows.size - 1
        while (lastNonEmpty > cursorRow && screenRows[lastNonEmpty].isEmpty()) {
            lastNonEmpty--
        }
        for (i in 0..lastNonEmpty.coerceAtLeast(0)) {
            all.add(screenRows[i].toString())
        }
        return all
    }

    @Synchronized
    fun searchTranscript(query: String): List<Int> {
        if (query.isBlank()) return emptyList()
        val lines = getTranscriptLines()
        return lines.mapIndexedNotNull { idx, line ->
            if (line.contains(query, ignoreCase = true)) idx else null
        }
    }
}
