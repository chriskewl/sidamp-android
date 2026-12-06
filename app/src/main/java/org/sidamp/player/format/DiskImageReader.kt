package org.sidamp.player.format

/**
 * Clean Kotlin port of SIDAmp's cbmimg.py:
 * Reads .D64 (1541), .D71 (1571), .D81 (1581 + CBM partitions), and CMD .DNP subdirectories.
 */
data class CbmFileEntry(
    val path: String,
    val name: String,
    val fileType: Int,
    val data: ByteArray
)

object DiskImageReader {
    private val SPT41 = IntArray(35) { idx ->
        val t = idx + 1
        when {
            t <= 17 -> 21
            t <= 24 -> 19
            t <= 30 -> 18
            else -> 17
        }
    }

    private enum class DiskFmt { D64, D71, D81, DNP }

    fun isSupportedImageName(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in setOf("d64", "d71", "d81", "dnp")
    }

    fun extractFiles(img: ByteArray): List<CbmFileEntry> {
        val fmt = detectFormat(img) ?: return emptyList()
        val results = mutableListOf<CbmFileEntry>()
        when (fmt) {
            DiskFmt.DNP -> walkDnp(img, 1, 1, "", results, mutableSetOf())
            DiskFmt.D81 -> walkStandard(img, fmt, 40, 3, "", results)
            DiskFmt.D64, DiskFmt.D71 -> walkStandard(img, fmt, 18, 1, "", results)
        }
        return results
    }

    private fun detectFormat(img: ByteArray): DiskFmt? = when {
        img.size == 174848 || img.size == 175531 -> DiskFmt.D64
        img.size == 349696 || img.size == 351062 -> DiskFmt.D71
        img.size == 819200 || img.size == 822400 -> DiskFmt.D81
        img.size >= 65536 && img.size % 65536 == 0 -> DiskFmt.DNP
        else -> null
    }

    private fun sectorOffset(fmt: DiskFmt, track: Int, sector: Int): Int {
        if (fmt == DiskFmt.DNP) {
            return ((track - 1) * 256 + sector) * 256
        }
        if (fmt == DiskFmt.D81) {
            return ((track - 1) * 40 + sector) * 256
        }
        var sectorsBefore = 0
        for (t in 1 until track) {
            sectorsBefore += SPT41[(t - 1) % 35]
        }
        return (sectorsBefore + sector) * 256
    }

    private fun readChain(img: ByteArray, fmt: DiskFmt, startT: Int, startS: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        var ft = startT
        var fs = startS
        val guard = mutableSetOf<Long>()
        while (ft > 0) {
            val key = (ft.toLong() shl 16) or fs.toLong()
            if (!guard.add(key)) break
            val q = sectorOffset(fmt, ft, fs)
            if (q < 0 || q + 256 > img.size) break
            val nextT = img[q].toInt() and 0xFF
            val nextS = img[q + 1].toInt() and 0xFF
            if (nextT != 0) {
                out.write(img, q + 2, 254)
            } else {
                val count = (nextS - 1).coerceIn(0, 254)
                out.write(img, q + 2, count)
            }
            ft = nextT
            fs = nextS
        }
        return out.toByteArray()
    }

    private fun walkStandard(
        img: ByteArray,
        fmt: DiskFmt,
        dirTrack: Int,
        firstSector: Int,
        prefix: String,
        out: MutableList<CbmFileEntry>
    ) {
        var t = dirTrack
        var s = firstSector
        val seen = mutableSetOf<Long>()
        while (t != 0) {
            val key = (t.toLong() shl 16) or s.toLong()
            if (!seen.add(key)) break
            val o = sectorOffset(fmt, t, s)
            if (o < 0 || o + 256 > img.size) break
            for (i in 0 until 8) {
                val e = o + i * 32
                val ftype = img[e + 2].toInt() and 0xFF
                if (ftype == 0 || (ftype and 0x80) == 0) continue
                val rawName = img.copyOfRange(e + 5, e + 21)
                val name = PetsciiDecoder.decodeFilenamePetscii(rawName)
                val et = img[e + 3].toInt() and 0xFF
                val es = img[e + 4].toInt() and 0xFF

                if (fmt == DiskFmt.D81 && (ftype and 0x07) == 5 && et > 0) {
                    // 1581 CBM Partition
                    val subPrefix = if (prefix.isEmpty()) "$name/" else "$prefix$name/"
                    walkStandard(img, fmt, et, 3, subPrefix, out)
                } else if ((ftype and 0x07) == 2 && et > 0 && name.isNotBlank()) {
                    // PRG file
                    val data = readChain(img, fmt, et, es)
                    out.add(CbmFileEntry(path = "$prefix$name", name = name, fileType = ftype, data = data))
                }
            }
            t = img[o].toInt() and 0xFF
            s = img[o + 1].toInt() and 0xFF
        }
    }

    private fun walkDnp(
        img: ByteArray,
        hdrT: Int,
        hdrS: Int,
        prefix: String,
        out: MutableList<CbmFileEntry>,
        dirGuard: MutableSet<Long>
    ) {
        val hKey = (hdrT.toLong() shl 16) or hdrS.toLong()
        if (!dirGuard.add(hKey)) return
        val ho = sectorOffset(DiskFmt.DNP, hdrT, hdrS)
        if (ho < 0 || ho + 256 > img.size) return
        var t = img[ho].toInt() and 0xFF
        var s = img[ho + 1].toInt() and 0xFF
        val seen = mutableSetOf<Long>()
        while (t != 0) {
            val key = (t.toLong() shl 16) or s.toLong()
            if (!seen.add(key)) break
            val o = sectorOffset(DiskFmt.DNP, t, s)
            if (o < 0 || o + 256 > img.size) break
            for (i in 0 until 8) {
                val e = o + i * 32
                val ftype = img[e + 2].toInt() and 0xFF
                if (ftype == 0 || (ftype and 0x80) == 0) continue
                val name = PetsciiDecoder.decodeFilenamePetscii(img.copyOfRange(e + 5, e + 21))
                val et = img[e + 3].toInt() and 0xFF
                val es = img[e + 4].toInt() and 0xFF
                if ((ftype and 0x07) == 6 && et > 0) {
                    val subPrefix = if (prefix.isEmpty()) "$name/" else "$prefix$name/"
                    walkDnp(img, et, es, subPrefix, out, dirGuard)
                } else if ((ftype and 0x07) == 2 && et > 0 && name.isNotBlank()) {
                    val data = readChain(img, DiskFmt.DNP, et, es)
                    out.add(CbmFileEntry(path = "$prefix$name", name = name, fileType = ftype, data = data))
                }
            }
            t = img[o].toInt() and 0xFF
            s = img[o + 1].toInt() and 0xFF
        }
    }
}
