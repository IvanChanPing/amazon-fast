package com.amazonfast.app

import android.content.Context
import android.media.MediaDataSource
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/**
 * A short film of Amazon for the phone's own player, kept on the phone piece by piece. Every piece is fetched only once, when it is played or a little before ([ahead]):
 * the big pictures of the home page come round again and again. Left to itself the player fetches the whole film anew each time, however long it is.
 */
internal class Clip(ctx: Context, private val url: String) : MediaDataSource() {
    private companion object {
        const val PIECE = 512 * 1024
        const val ROOM = 120L * 1024 * 1024 // all films together; the ones not seen for the longest time go first
        const val AHEAD = 16 // pieces: 8 MB; no more of one film is fetched before it plays, as a browser does it
        val doors = ConcurrentHashMap<String, Any>() // one request at a time for each film, whoever asks: the player or the fetching beforehand
    }

    private val dir = File(ctx.cacheDir, "clips")
    private val name = MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
    private val web = doors.getOrPut(name) { Any() }
    private var held = -1
    private var piece = ByteArray(0)
    @Volatile private var total = -1L
    @Volatile private var gone = false
    @Volatile private var line: HttpURLConnection? = null
    @Volatile var fetched = 0L // bytes from the web, for the log
        private set

    @Synchronized
    override fun getSize(): Long {
        if (total < 0) take(0)
        return total
    }

    @Synchronized
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (size == 0) return 0
        if (position >= getSize()) return -1
        val n = (position / PIECE).toInt()
        if (n != held) take(n)
        val from = (position % PIECE).toInt()
        val many = minOf(size, piece.size - from)
        System.arraycopy(piece, from, buffer, offset, many)
        return many
    }

    /** Also stops a request that is under way, so that nobody waits for it. */
    override fun close() {
        gone = true
        line?.disconnect()
    }

    /** Fetches the film before it is played, piece by piece; what is on the phone already is not asked for again. False = it did not come. */
    fun ahead(): Boolean = runCatching {
        var n = 0
        do {
            val there = File(dir, "$name-size").takeIf { it.exists() }?.readText()?.toLongOrNull()
            if (there != null && File(dir, "$name-$n").length() == minOf(PIECE.toLong(), there - n.toLong() * PIECE)) total = there else get(n)
            n++
        } while (n < AHEAD && n.toLong() * PIECE < total)
    }.isSuccess

    private fun take(n: Int) {
        piece = get(n)
        held = n
        if ((n + 1L) * PIECE < total && !File(dir, "$name-${n + 1}").exists()) thread(name = "clip") { runCatching { get(n + 1) } } // the next one, before it is needed
    }

    private fun get(n: Int): ByteArray = synchronized(web) {
        if (gone) throw IOException("closed")
        val file = File(dir, "$name-$n")
        val length = File(dir, "$name-size")
        if (total < 0 && length.exists()) total = length.readText().toLongOrNull() ?: -1
        if (total >= 0 && file.length() == minOf(PIECE.toLong(), total - n.toLong() * PIECE)) {
            file.setLastModified(System.currentTimeMillis())
            return@synchronized file.readBytes()
        }
        val start = n.toLong() * PIECE
        val c = URL(url).openConnection() as HttpURLConnection
        line = c
        try {
            c.connectTimeout = 8000
            c.readTimeout = 8000
            c.setRequestProperty("Range", "bytes=$start-${start + PIECE - 1}")
            if (c.responseCode != 206) throw IOException("answer ${c.responseCode}")
            total = c.getHeaderField("Content-Range")?.substringAfterLast('/')?.toLongOrNull() ?: throw IOException("no length")
            val got = c.inputStream.use { it.readBytes() }
            if (got.size.toLong() != minOf(PIECE.toLong(), total - start)) throw IOException("cut off")
            fetched += got.size
            runCatching { // a full phone must not stop the film
                dir.mkdirs()
                val part = File(dir, "$name-$n.part")
                part.writeBytes(got)
                part.renameTo(file)
                length.writeText(total.toString())
                tidy()
            }
            got
        } finally {
            line = null
        }
    }

    private fun tidy() {
        val all = dir.listFiles().orEmpty().sortedBy { it.lastModified() }
        var much = all.sumOf { it.length() }
        for (f in all) {
            if (much <= ROOM) return
            much -= f.length()
            f.delete()
        }
    }
}
