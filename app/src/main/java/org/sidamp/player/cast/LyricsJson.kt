package org.sidamp.player.cast

import org.json.JSONArray
import org.json.JSONObject
import org.sidamp.player.format.ParsedWds

/**
 * A song's lyric lines for the SIDAmp TV page: the same lines the phone's Lyrics tab shows, both as
 * C64 text (drawn with the page's copy of the C64 font) and as plain text, with the C64 colors.
 * Line n (from 1) is the sung line while the song's FLG count is n.
 */
object LyricsJson {
    fun of(wds: ParsedWds?): JSONObject? {
        if (wds == null || !wds.hasDisplayableLyrics) return null
        val lines = JSONArray()
        for (line in wds.lines) {
            val spans = JSONArray()
            for (sp in line.spans) {
                spans.put(JSONArray().put(sp.c64Text).put(sp.modernText).put(sp.c64ColorIndex).put(if (sp.reverseVideo) 1 else 0))
            }
            lines.put(JSONObject().put("c", line.c64FullLine).put("t", line.plainText)
                .put("r", if (line.hasOwnReverse) 1 else 0).put("s", spans))
        }
        return JSONObject().put("title", wds.title).put("lines", lines)
    }
}
