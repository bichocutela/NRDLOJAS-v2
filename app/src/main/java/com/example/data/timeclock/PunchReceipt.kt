package com.example.data.timeclock

import java.text.Normalizer
import java.util.Locale

/** Only fields needed to log/deduplicate a punch; no CPF, image or OCR dump. */
internal data class PunchReceipt(val date: String, val minute: Int, val reference: PunchReference?)

data class PunchReference(val nsr: String, val cnpj: String? = null) {
    init {
        require(Regex("[0-9]{1,12}").matches(nsr))
        require(cnpj == null || Regex("[0-9]{14}").matches(cnpj))
    }
}

internal object PunchReceiptReader {
    private val timestamp = Regex("""(?<!\d)([0-9]{2})\s*/\s*([0-9]{2})\s*/\s*([0-9]{4})\s+([0-9]{2})\s*:\s*([0-9]{2})(?!\d)""")
    private val nsr = Regex("""\bNSR\s*[:.]?\s*([0-9]{1,12})(?!\d)""")
    private val cnpj = Regex("""\bCNPJ\s*[:.]?\s*([0-9]{2}\.?[0-9]{3}\.?[0-9]{3}/?[0-9]{4}-?[0-9]{2})(?!\d)""")

    fun parse(text: String): PunchReceipt? {
        val clean = Normalizer.normalize(text.uppercase(Locale.ROOT), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
        if (!Regex("""\bREGISTRO\s+DE\s+PONTO\b""").containsMatchIn(clean)) return null
        val match = timestamp.findAll(clean).singleOrNull() ?: return null
        val (day, month, year, hour, minute) = match.destructured
        val date = "$year-$month-$day"
        if (runCatching { TimeClock.calendar(date) }.isFailure) return null
        val time = TimeClock.parseTime("$hour:$minute") ?: return null
        val reference = nsr.findAll(clean).singleOrNull()?.groupValues?.get(1)?.let {
            PunchReference(it, cnpj.findAll(clean).singleOrNull()?.groupValues?.get(1)?.filter(Char::isDigit))
        }
        return PunchReceipt(date, time, reference)
    }

    fun apply(day: Workday, receipt: PunchReceipt, expectedIndex: Int): Workday {
        require(receipt.date <= TimeClock.today() && receipt.minute in 0..1439) { "Confira a data e a hora do papel." }
        require(expectedIndex in 0..3 && !day.absent && day.punches.indexOfFirst { it == null } == expectedIndex) {
            "A próxima batida mudou, o dia está completo ou foi marcado como ausência. Confira o dia e tente novamente."
        }
        val nextDate = TimeClock.calendar(day.date).apply { add(java.util.Calendar.DAY_OF_MONTH, 1) }
            .let { java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(it.time) }
        val offset = when (receipt.date) {
            day.date -> 0
            nextDate -> if (ClockJourney.isOvernight(day) && expectedIndex > 0) 1440 else -1
            else -> -1
        }
        require(offset >= 0) { "A data do comprovante não corresponde à jornada escolhida." }
        val minute = receipt.minute + offset
        require(day.punches.none { it == minute } && (receipt.reference == null || receipt.reference !in day.receipts.values)) {
            "Esse comprovante ou horário já foi registrado nessa jornada."
        }
        require(minute > (day.punches.filterNotNull().lastOrNull() ?: -1)) { "O horário precisa ser posterior à última batida." }
        return day.copy(
            punches = day.punches.toMutableList().apply { this[expectedIndex] = minute },
            receipts = if (receipt.reference != null) day.receipts + (expectedIndex to receipt.reference) else day.receipts
        ).also(TimeClock::validate)
    }
}
