package io.github.kkrampis.mailharbor.ui

import io.github.kkrampis.mailharbor.calendar.Event
import io.github.kkrampis.mailharbor.calendar.EventDraft
import io.github.kkrampis.mailharbor.mail.MailRule

sealed interface Screen {
    data object Home : Screen
    data class Thread(val id: String) : Screen
    data object Compose : Screen
    data object Search : Screen
    data object Settings : Screen
    data object Rules : Screen
    data class RuleEdit(val rule: MailRule) : Screen
    data object CleanUp : Screen
    data class EventDetail(val event: Event) : Screen
    data class EventEdit(val draft: EventDraft) : Screen
}
