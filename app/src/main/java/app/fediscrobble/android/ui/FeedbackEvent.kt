package app.fediscrobble.android.ui

import androidx.compose.runtime.Immutable

enum class FeedbackSeverity {
    INFO,
    ERROR,
}

@Immutable
data class FeedbackEvent(
    val id: Long,
    val message: String,
    val severity: FeedbackSeverity = FeedbackSeverity.INFO,
    val dismissLabel: String = "OK",
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
) {
    val isError: Boolean
        get() = severity == FeedbackSeverity.ERROR
}
