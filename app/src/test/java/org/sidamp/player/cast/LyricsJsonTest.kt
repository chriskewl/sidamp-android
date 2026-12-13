package org.sidamp.player.cast

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.sidamp.player.format.PetsciiDecoder
import org.sidamp.player.format.SaxParser
import java.io.File

/** The lyric lines the TV page gets for the built-in demos: valid, and far below Cast's 64 KB message limit. */
class LyricsJsonTest {
    private fun demo(name: String): File =
        listOf(File("src/main/assets/demo/$name"), File("app/src/main/assets/demo/$name")).first { it.exists() }

    @Test
    fun demoLyricsFitInOneCastMessage() {
        for (name in listOf("SIDAmp Anthem.sax", "Johnny B Goode.sax")) {
            val sax = SaxParser.parse(demo(name).readBytes()).getOrThrow()
            val json = LyricsJson.of(PetsciiDecoder.parseWds(sax.wdsBytes))
            assertNotNull(name, json)
            val text = json.toString()
            val bytes = text.toByteArray(Charsets.UTF_8).size
            println("LYRICS-JSON $name $bytes bytes")
            println("LYRICS-JSON-BEGIN $name")
            println(text)
            println("LYRICS-JSON-END")
            assertTrue("$name lyrics are $bytes bytes", bytes < 48_000)
        }
    }
}
