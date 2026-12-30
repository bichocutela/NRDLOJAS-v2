package com.example.data.acp

import com.example.ui.acpErrorMessage
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class SystemDisplayTextTest {
    @Test fun publicLabelsUseTheRightSystemAndCorrectArticles() {
        assertEquals("O Sistema retornou uma pesquisa incompleta.", systemDisplayText("A ACP retornou uma pesquisa incompleta."))
        assertEquals("Fonte: catálogo Sistema Novo", systemDisplayText("Fonte: catálogo ACPtech"))
        assertEquals("Sistema Novo / Sistema / Sistema Novo / Sistema Novo",
            systemDisplayText("acpTECH / ACP / ACP Tech / Sistema Tech"))
        assertEquals("Confira o produto no Sistema e o acesso ao Sistema Novo.",
            systemDisplayText("Confira o produto na ACP e o acesso à ACPtech."))
        assertEquals("Dados do Sistema Novo", systemDisplayText("Dados da ACPtech"))
    }

    @Test fun noSubstringOrUnrelatedDataChanges() {
        val original = "Produto MACPRO, código 250228, EAN 7898065900457, R$ 7,59"
        assertEquals(original, systemDisplayText(original))
        val renamed = systemDisplayText("Campanha ACPtech #250228 • 29/12 • R$ 7,59")
        assertEquals("Campanha Sistema Novo #250228 • 29/12 • R$ 7,59", renamed)
        assertEquals(renamed, systemDisplayText(renamed))
    }

    @Test fun technicalMasterDisplayPreservesOriginalName() {
        assertEquals("Campanha ACPtech", systemDisplayText("Campanha ACPtech", showTechnicalNames = true))
    }

    @Test fun pricesAndWidgetUseSanitizedErrors() {
        assertEquals("O Sistema retornou uma pesquisa incompleta.",
            acpErrorMessage(AcpFailure("A ACP retornou uma pesquisa incompleta.")))
        assertEquals("Não foi possível confirmar os produtos do Sistema Novo.",
            acpErrorMessage(AcpFailure("Não foi possível confirmar os produtos da ACPtech.")))
    }

    @Test fun campaignAliasesAllowSearchingPublicNameWithoutChangingStoredData() {
        val campaign = MasterCampaign(JSONObject("""{"id":"17","sourceCode":"33","name":"Campanha ACPtech","items":[]}"""))
        assertEquals("Campanha ACPtech", campaign.name)
        assertEquals("33", campaign.sourceCode)
        assertTrue(campaign.matches(campaignSearchTerms("sistema novo"), includePublicName = true))
        assertTrue(campaign.matches(campaignSearchTerms("acptech"), includePublicName = true))
        assertTrue(campaign.matches(campaignSearchTerms("33"), includePublicName = true))
        assertFalse(campaign.matches(campaignSearchTerms("sistema novo")))
    }
}
