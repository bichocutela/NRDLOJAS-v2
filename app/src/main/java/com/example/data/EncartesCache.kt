package com.example.data

import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Only metadata from the last successful request; covers/PDFs use their separate caches. */
internal object EncartesCache {
    private const val FILE_NAME = "encartes-natal-v1.json"
    private const val WIDGET_FILE_NAME = "encartes-natal-widget-v1.json"
    private const val MAX_BYTES = 250_000
    private const val MAX_ITEMS = 200

    @Synchronized
    fun read(directory: File): List<StoreEncarte> = readStored(directory, FILE_NAME).orEmpty()

    @Synchronized
    fun readForWidget(directory: File): List<StoreEncarte> =
        readStored(directory, WIDGET_FILE_NAME).orEmpty()

    private fun readStored(directory: File, filename: String): List<StoreEncarte>? = runCatching {
        AtomicFile(File(directory, filename)).openRead().use { stream ->
            require(stream.channel.size() <= MAX_BYTES)
            val raw = stream.bufferedReader(Charsets.UTF_8).readText()
            require(JSONObject(raw).getJSONArray("tabloids").length() <= MAX_ITEMS)
            EncartesRepository.decode(raw)
        }
    }.getOrNull()

    @Synchronized
    fun write(directory: File, snapshot: List<StoreEncarte>) = writeStored(directory, FILE_NAME, snapshot)

    @Synchronized
    fun writeForWidget(directory: File, snapshot: List<StoreEncarte>) =
        writeStored(directory, WIDGET_FILE_NAME, snapshot)

    private fun writeStored(directory: File, filename: String, snapshot: List<StoreEncarte>) {
        val file = AtomicFile(File(directory, filename))
        // Do not reuse older data after a successful snapshot we cannot store safely.
        if (snapshot.size > MAX_ITEMS) {
            file.delete()
            return
        }
        val entries = JSONArray()
        snapshot.forEach {
            entries.put(JSONObject().put("id", it.id).put("name", it.name)
                .put("startDate", it.startDate).put("endDate", it.endDate)
                .put("uri", it.pdf).put("image", it.image))
        }
        val bytes = JSONObject().put("tabloids", entries).toString().toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_BYTES) {
            file.delete()
            return
        }
        var stream: FileOutputStream? = null
        try {
            stream = file.startWrite()
            stream.write(bytes)
            file.finishWrite(stream)
        } catch (_: IOException) {
            stream?.let(file::failWrite)
            file.delete()
        }
    }
}
