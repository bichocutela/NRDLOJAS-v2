package com.example.util

import com.example.ui.releaseFailureMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class UserFacingErrorsTest {
    @Test fun cancelledLogoutSuppressesTechnicalToastAndKeepsReleaseOrder() = runBlocking {
        val events = mutableListOf<String>()
        val cancelled = CancellationException("rememberCoroutineScope left the composition")
        try {
            performLogoutWithFeedback(
                release = { events += "released" },
                clearLocal = { events += "cleared" },
                finish = { throw cancelled },
                onFailure = { _, _ -> events += "toast" }
            )
            fail("Cancellation must propagate")
        } catch (e: CancellationException) {
            assertSame(cancelled, e)
        }
        assertEquals(listOf("released", "cleared"), events)
    }

    @Test fun releaseFailurePreventsLocalLogoutAndUsesPortuguese() = runBlocking {
        val events = mutableListOf<String>()
        performLogoutWithFeedback(
            release = { throw java.io.IOException("Unable to resolve host") },
            clearLocal = { events += "cleared" },
            finish = { events += "finished" },
            onFailure = { _, message -> events += message }
        )
        assertEquals(listOf("Não foi possível sair da conta. Confira a conexão e tente novamente."), events)
    }

    @Test fun successClearsLocalOnlyAfterReleaseThenFinishesWithoutMessage() = runBlocking {
        val events = mutableListOf<String>()
        performLogoutWithFeedback(
            release = { events += "released" },
            clearLocal = { events += "cleared" },
            finish = { events += "finished" },
            onFailure = { _, _ -> events += "toast" }
        )
        assertEquals(listOf("released", "cleared", "finished"), events)
    }

    @Test fun usefulInstructionsArePreservedButRuntimeTextIsNot() {
        val original = "Esta conta ainda está vinculada a uma instalação anterior. Se você reinstalou o NRD ou trocou de aparelho, peça ao Mestre para liberar o aparelho."
        assertEquals(original, sessionFailureMessage(IllegalStateException(original), false))
        assertEquals("Não foi possível entrar. Confira o login, a senha e a conexão.",
            sessionFailureMessage(IllegalStateException("Check failed."), false))
        assertEquals("Confira a ordem dos horários.", timeClockFailureMessage(IllegalArgumentException("Confira a ordem dos horários.")))
        assertEquals("Não foi possível salvar. Confira os dados e tente novamente.", timeClockFailureMessage(IllegalArgumentException("Failed requirement.")))
    }

    @Test fun updateFailureDoesNotExposeRawServerResponse() {
        val message = releaseFailureMessage(ReleaseCheckResult.InvalidResponse("Unexpected token at position 2"))
        assertEquals("A atualização não está disponível para consulta agora. Tente novamente mais tarde.", message)
    }
}
