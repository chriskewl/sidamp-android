package org.sidamp.player.format

/**
 * The SIDAmp lightning bolt from the C64 edition (sidamp-cbm tools/bolt.py, copied to tools/icon/bolt.py):
 * 20 x 40 multicolor pixels, each twice as wide as tall. w = white edge, y = yellow body, o = orange shade.
 * The launcher icon (res/drawable/ic_launcher_*.xml) is generated from the same pixels by tools/icon/build_icon.py.
 */
object C64Bolt {
    const val WIDTH = 20
    const val HEIGHT = 40
    val ROWS: Array<String> = arrayOf(
        "...........wwwwwwwww",
        "...........wyyyyyyyo",
        "..........wyyyyyyyo.",
        "..........wyyyyyyyo.",
        "..........wyyyyyyo..",
        ".........wyyyyyyyo..",
        ".........wyyyyyyo...",
        "........wyyyyyyyo...",
        "........wyyyyyyyo...",
        "........wyyyyyyo....",
        ".......wyyyyyyyo....",
        ".......wyyyyyyo.....",
        "......wyyyyyyyo.....",
        "......wyyyyyyo......",
        "......wyyyyyyo......",
        ".....wyyyyyyyywwwww.",
        ".....wyyyyyyyyyyyo..",
        "....wyyyyyyyyyyyyo..",
        "....wyyyyyyyyyyyo...",
        "...wyyyyyyyyyyyyo...",
        "...wyyyyyyyyyyyo....",
        "...wooooyyyyyyo.....",
        "........wyyyyyo.....",
        "........wyyyyo......",
        "........wyyyyo......",
        "........wyyyo.......",
        ".......wyyyyo.......",
        ".......wyyyo........",
        ".......wyyo.........",
        ".......wyyo.........",
        ".......wyo..........",
        "......wyyo..........",
        "......wyo...........",
        "......wo............",
        "......wo............",
        ".....wo.............",
        ".....wo.............",
        ".....w..............",
        ".....w..............",
        "....................",
    )
}
