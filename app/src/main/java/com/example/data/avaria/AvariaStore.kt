package com.example.data.avaria

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** Local records, excluded from cloud backup and partitioned by authenticated Firebase UID. */
internal class AvariaStore(context: Context, ownerUid: String, private val mayAccess: () -> Boolean) {
    private val ownerKey = MessageDigest.getInstance("SHA-256")
        .digest(ownerUid.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    private val directory = File(context.noBackupFilesDir, "avaria-cft/$ownerKey")

    fun list(): List<AvariaReport> = synchronized(storageLock) {
        check(mayAccess())
        if (!directory.exists()) return@synchronized emptyList()
        val files = directory.listFiles() ?: throw IOException("Histórico indisponível.")
        files.mapNotNull { file ->
            file.name.removeSuffix(".bak").takeIf { it.matches(reportName) }
        }.distinct().map { name ->
            readReport(name)
        }.sortedByDescending { it.id }
    }

    fun save(report: AvariaReport) = synchronized(storageLock) {
        check(mayAccess())
        val name = "${report.id}.json"
        require(name.matches(reportName))
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Histórico indisponível.")
        val target = File(directory, name)
        if (target.exists() || File(directory, "$name.bak").exists()) {
            val previous = readReport(name)
            check(previous.revision == report.revision && previous.replacesId == report.replacesId)
            if (previous.finalized) {
                check(previous == report) { "Relatório finalizado não pode ser alterado." }
                return@synchronized
            }
        } else if (report.replacesId == null) {
            require(report.revision == 1)
        } else {
            val previousName = "${report.replacesId}.json"
            require(previousName.matches(reportName) && previousName != name)
            val source = readReport(previousName)
            check(source.finalized && report.revision == source.revision + 1)
            check(!report.finalized)
            check(list().none { it.replacesId == source.id }) { "Já existe uma correção para este relatório." }
        }
        val file = AtomicFile(target)
        val stream = file.startWrite()
        try {
            stream.write(encode(report).toString().toByteArray(Charsets.UTF_8))
            check(mayAccess())
            file.finishWrite(stream)
        } catch (failure: Exception) {
            file.failWrite(stream)
            throw failure
        }
    }

    private fun readReport(name: String): AvariaReport {
        val source = AtomicFile(File(directory, name))
        val report = decode(JSONObject(source.readFully().toString(Charsets.UTF_8)))
        check("${report.id}.json" == name)
        return report
    }

    private fun encode(report: AvariaReport) = JSONObject()
        .put("id", report.id).put("day", report.day).put("store", report.store)
        .put("sector", report.sector).put("finalized", report.finalized)
        .put("revision", report.revision).put("replacesId", report.replacesId ?: JSONObject.NULL)
        .put("entries", JSONArray().apply {
            report.entries.forEach { entry ->
                put(JSONObject().put("code", entry.code).put("name", entry.name)
                    .put("expiry", entry.expiry ?: JSONObject.NULL).put("unit", entry.unit)
                    .put("amount", entry.amount).put("manual", entry.manual)
                    .put("manufactured", entry.manufactured ?: JSONObject.NULL)
                    .put("lot", entry.lot ?: JSONObject.NULL))
            }
        })

    private fun decode(json: JSONObject): AvariaReport {
        val items = json.getJSONArray("entries")
        return AvariaReport(
            id = json.getString("id"), day = json.getString("day"),
            store = json.getString("store"), sector = json.getString("sector"),
            finalized = json.getBoolean("finalized"),
            revision = json.optInt("revision", 1),
            replacesId = if (json.isNull("replacesId")) null else json.getString("replacesId"),
            entries = List(items.length()) { index ->
                val row = items.getJSONObject(index)
                AvariaEntry(
                    code = row.getString("code"), name = row.getString("name"),
                    expiry = if (row.isNull("expiry")) null else row.getString("expiry"),
                    unit = row.getString("unit"), amount = row.getLong("amount"),
                    manual = row.getBoolean("manual"),
                    manufactured = if (row.isNull("manufactured")) null else row.getString("manufactured"),
                    lot = if (row.isNull("lot")) null else row.getString("lot")
                )
            }
        )
    }

    private companion object {
        val storageLock = Any()
        val reportName = Regex("[0-9]{13}-[a-f0-9-]{36}\\.json")
    }
}
