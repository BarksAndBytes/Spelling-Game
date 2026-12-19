package com.barksandbytes.spelling.tiles

/**
 * Reference shapes for A to Z, one or more per letter (different fonts and weights).
 *
 * The bundled set lives in `letter_templates.txt` and is made by the template-gen tool.
 * Each line is: `<letter> <source name> <SIZE*SIZE digits 0..9>` where a digit is the
 * cell's ink coverage in tenths. Lines starting with # are comments.
 */
class LetterTemplates(entries: List<Pair<Char, FloatArray>>) {
    class Template(val letter: Char, val blurred: FloatArray)

    val templates: List<Template> = entries.map { (letter, grid) ->
        require(grid.size == Glyph.SIZE * Glyph.SIZE) { "Template for $letter has the wrong size" }
        Template(letter, Glyph.blur(grid))
    }

    companion object {
        const val RESOURCE = "letter_templates.txt"

        fun parse(text: String): LetterTemplates {
            val entries = text.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") }
                .map { line ->
                    val parts = line.split(' ')
                    require(parts.size == 3) { "Bad template line: ${line.take(40)}" }
                    val grid = FloatArray(parts[2].length) { (parts[2][it] - '0') / 9f }
                    parts[0][0] to grid
                }
                .toList()
            return LetterTemplates(entries)
        }

        fun format(letter: Char, source: String, grid: FloatArray): String {
            val digits = buildString(grid.size) {
                for (v in grid) append(Math.round(v.coerceIn(0f, 1f) * 9))
            }
            return "$letter $source $digits"
        }

        /** Loads the templates bundled in this module's resources (works on the JVM and Android). */
        fun bundled(): LetterTemplates {
            val stream = LetterTemplates::class.java.classLoader?.getResourceAsStream(RESOURCE)
                ?: error("Missing $RESOURCE. Run ./gradlew :template-gen:run")
            return parse(stream.bufferedReader().use { it.readText() })
        }
    }
}
