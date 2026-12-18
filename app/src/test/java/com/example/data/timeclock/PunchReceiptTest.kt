package com.example.data.timeclock

import org.junit.Assert.*
import org.junit.Test

class PunchReceiptTest {
    private val original = """
        COMPROVANTE DE REGISTRO DE PONTO DO TRABALHADOR
        NF: 10000200000000000
        CNPJ: 12.345.678/0001-90 NSR: 000001234
        EXEMPLO LTDA
        CPF: 00000000000
        16/12/2025
        13 : 05
        0FA88E3983AC11234A
    """.trimIndent()

    @Test fun paperSuppliesOnlyNecessaryFields() {
        val receipt = PunchReceiptReader.parse(original)!!
        assertEquals(PunchReceipt("2025-12-16", 785, PunchReference("000001234", "12345678000190")), receipt)
    }

    @Test fun rejectsNonReceiptAmbiguousAndImpossibleTimestamps() {
        assertNull(PunchReceiptReader.parse("Recibo 16/12/2025 13:05"))
        assertNull(PunchReceiptReader.parse("$original\n16/12/2025 13:06"))
        assertNull(PunchReceiptReader.parse(original.replace("16/12", "31/11")))
        assertNull(PunchReceiptReader.parse(original.replace("13 : 05", "24:05")))
    }

    @Test fun acceptsCommonOcrSeparatorsAndBrokenHeadersWithReceiptContext() {
        val variant = original.replace("REGISTRO DE PONTO", "REGISTR0 DE P0NT0")
            .replace("16/12/2025", "16 - 12 - 2025;")
            .replace("13 : 05", "HORÁRIO: 13 . 05")
        assertEquals(PunchReceipt("2025-12-16", 785, PunchReference("000001234", "12345678000190")),
            PunchReceiptReader.parse(variant))
        assertNull(PunchReceiptReader.parse(variant.replace("NSR", "OUTRO")))
        assertNull(PunchReceiptReader.parse(variant.replace("16 - 12", "16 / 12")))
        assertNull(PunchReceiptReader.parse(variant + "\n17.12.2025 10h20"))
    }

    @Test fun oneReceiptFillsOneSlotWithoutReplacingAManualPunch() {
        val row = Workday("2025-12-16", listOf(720, null, null, null))
        val receipt = PunchReceiptReader.parse(original)!!
        val result = PunchReceiptReader.apply(row, receipt, 1)
        assertEquals(listOf(720, 785, null, null), result.punches)
        assertEquals(mapOf(1 to receipt.reference), result.receipts)
        assertTrue(runCatching { PunchReceiptReader.apply(result, receipt, 2) }.isFailure)
        assertTrue(runCatching { PunchReceiptReader.apply(row, receipt, 0) }.isFailure)
    }

    @Test fun rejectsOutOfOrderAbsentOrUnrelatedPunch() {
        val receipt = PunchReceiptReader.parse(original)!!
        val row = Workday("2025-12-16", listOf(786, null, null, null))
        assertTrue(runCatching { PunchReceiptReader.apply(row, receipt, 1) }.isFailure)
        assertTrue(runCatching { PunchReceiptReader.apply(Workday("2025-12-16", absent = true), receipt, 0) }.isFailure)
        assertTrue(runCatching { PunchReceiptReader.apply(Workday("2025-12-15"), receipt, 0) }.isFailure)
    }

    @Test fun supportsPreviousOvernightShiftExplicitly() {
        val receipt = PunchReceipt("2025-12-16", 50, null)
        val overnight = Workday("2025-12-15", listOf(1320, null, null, null), scheduledStart = 1320)
        assertEquals(1490, PunchReceiptReader.apply(overnight, receipt, 1).punches[1])
        assertTrue(runCatching { PunchReceiptReader.apply(overnight.copy(scheduledStart = 600), receipt, 1) }.isFailure)
    }

    @Test fun companyAdjustmentsAcceptMoreThanOneDaySeparatelyFromPunches() {
        val duration = TimeClock.parseDuration("28:30")!!
        assertEquals(1710, duration)
        val debit = ClockAdjustment("1", "2025-12-16", -duration, "Saldo anterior", company = true)
        debit.validate()
        val result = MonthTotals(465, 465, 15, 5, 0).withAdjustments(listOf(debit, debit.copy(minutes = 120)))
        assertEquals(135, result.credit)
        assertEquals(1715, result.debit)
        assertEquals(-1580, result.balance)
        assertTrue(runCatching { debit.copy(company = false).validate() }.isFailure)
        assertNull(TimeClock.parseDuration("00:00"))
        assertNull(TimeClock.parseDuration("28:60"))
        assertNull(TimeClock.parseDuration("-28:30"))
    }
}
