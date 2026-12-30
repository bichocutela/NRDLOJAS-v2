package com.example.util

import kotlinx.coroutines.CancellationException

/** Normal coroutine cancellation is control flow, not a user-visible failure. */
internal fun userFacingError(error: Throwable, fallback: String, approvedMessages: Set<String> = emptySet()): String {
    if (error is CancellationException) throw error
    return error.message?.takeIf {
        (error is IllegalArgumentException || error is IllegalStateException) && it in approvedMessages
    } ?: fallback
}

private val sessionMessages = setOf(
    "Entre novamente.",
    "Use um login de 3 a 64 letras, números, ponto, traço ou sublinhado.",
    "O vínculo deste aparelho foi liberado. Entre novamente com sua senha.",
    "Esta conta ainda está vinculada a uma instalação anterior. Se você reinstalou o NRD ou trocou de aparelho, peça ao Mestre para liberar o aparelho.",
    "Não foi possível sair da conta. Conecte-se à internet e tente novamente para liberar o outro aparelho.",
    "Não foi possível verificar o aparelho. Verifique a conexão e tente novamente."
)

internal fun sessionFailureMessage(error: Throwable, signingOut: Boolean): String =
    userFacingError(error, if (signingOut) "Não foi possível sair da conta. Confira a conexão e tente novamente."
        else "Não foi possível entrar. Confira o login, a senha e a conexão.", sessionMessages)

private val timeClockMessages = setOf(
    "A conta mudou. Abra o ajuste novamente.",
    "A conta mudou. Leia o comprovante novamente.",
    "A data do comprovante não corresponde à jornada escolhida.",
    "A jornada não pode ultrapassar 24 horas.",
    "A jornada total não pode ultrapassar 24 horas.",
    "A próxima batida mudou, o dia está completo ou foi marcado como ausência. Confira o dia e tente novamente.",
    "Complete a entrada e saída do período extra.",
    "Conclua as quatro batidas antes de adicionar períodos extras.",
    "Confira a data e a hora do papel.",
    "Confira a data e a quantidade de horas.",
    "Confira a entrada e saída de cada período.",
    "Confira a hora no formato HH:mm.",
    "Confira a ordem dos horários.",
    "Essa batida já foi registrada. Use Corrigir dia para alterar.",
    "Esse ajuste não está mais disponível.",
    "Esse comprovante ou horário já foi registrado nessa jornada.",
    "Esse comprovante ou horário já foi registrado.",
    "Informe a duração HH:mm.",
    "Informe fechamento entre 0 e 31.",
    "Informe horas e minutos, por exemplo 02:30.",
    "Informe horários extras válidos.",
    "Informe horários válidos no formato HH:mm.",
    "Informe o motivo da compensação.",
    "Jornada e intervalo devem caber em um dia.",
    "Limite de 20 jornadas.",
    "Não foi possível salvar no aparelho.",
    "O horário precisa ser posterior à última batida.",
    "O horário é anterior à última batida.",
    "O intervalo deve ser menor que a jornada.",
    "Os períodos de trabalho não podem se sobrepor.",
    "Preencha as batidas na ordem: entrada, almoço, volta e saída.",
    "Uma ausência não pode ter batidas.",
)

internal fun timeClockFailureMessage(error: Throwable, fallback: String = "Não foi possível salvar. Confira os dados e tente novamente."): String =
    userFacingError(error, fallback, timeClockMessages)


// Keep the binding-release requirement and local cleanup order. A disposed screen
// must not turn a normal cancellation into an error Toast.
internal suspend fun performLogoutWithFeedback(
    release: suspend () -> Unit,
    clearLocal: () -> Unit,
    finish: suspend () -> Unit,
    onFailure: (Exception, String) -> Unit
) {
    try {
        release()
        clearLocal()
        finish()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        onFailure(failure, sessionFailureMessage(failure, signingOut = true))
    }
}
