package com.example.data.avaria

import org.junit.Assert.*
import org.junit.Test

class AvariaLabelTextTest {
    @Test fun readsNetWeightAndDatesInARealisticTrayLabel() {
        val label = parseAvariaLabelText(
            """
            TORTA FESTIVA FAB PROP
            FABRICADO EM: 08/12/26  VALIDADE: 12/12/26
            TARA: 0,014kg (T)
            PESO: 0,112kg (L)
            R$/kg: 65,99
            TOTAL R$ 7,39
            LOTE: 182-A
            """.trimIndent()
        )
        assertEquals(AvariaLabelText(112, "12/12/2026", "08/12/2026", "182-A"), label)
    }

    @Test fun acceptsExplicitNetWeightInGramsAndDoesNotUseAPrice() {
        assertEquals(108L, parseAvariaLabelText("PESO LÍQ.: 108 g").weightGrams)
        assertEquals(122L, parseAvariaLabelText("PESO LÍQUIDO: 0.122 kg").weightGrams)
        assertNull(parseAvariaLabelText("TARA: 0,014 kg\nPESO BRUTO: 0,126 kg\nR$/kg 64,99\nTOTAL R$ 7,93").weightGrams)
        assertNull(parseAvariaLabelText("PESO: 0,112\nTOTAL 7,39").weightGrams)
        assertNull(parseAvariaLabelText("PESO: 0,1120 kg").weightGrams)
    }

    @Test fun noGuessingAcrossTwoLabelsOrInvalidDate() {
        val label = parseAvariaLabelText("PESO: 0,112 kg\nPESO: 0,114 kg\nVALIDADE: 31/02/2026\nFABRICACAO: 11-12-2026")
        assertNull(label.weightGrams)
        assertNull(label.expiry)
        assertEquals("11/12/2026", label.manufactured)
        assertNull(parseAvariaLabelText("VALIDADE: 121226").expiry)
    }
}
