package dev.rushi.apkdownloadhelper.ui.model

import android.content.Context
import androidx.annotation.StringRes
import dev.rushi.apkdownloadhelper.R
import dev.rushi.apkdownloadhelper.download.VirusTotalScanner

internal sealed interface UiState {
    data object Idle : UiState
    data object Loading : UiState
    data class Ready(val result: CandidateResult) : UiState
    data class CheckingPickedFile(val candidate: DownloadCandidate) : UiState
    data class Downloading(
        val candidate: DownloadCandidate,
        val percent: Int,
        val speedBytesPerSec: Double = 0.0,
        val etaMs: Long? = null,
        val statusMessage: String? = null,
        val paused: Boolean = false,
        val connections: Int = 1,
        val downloadedBytes: Long = 0L,
        val totalBytes: Long = 0L
    ) : UiState
    data class Error(val message: String) : UiState
    data class FastMode(val progress: FastModeProgress) : UiState
    data class ScanResult(
        val candidate: DownloadCandidate,
        val scanResult: VirusTotalScanner.ScanResult,
        val detail: String,
        val isMalicious: Boolean,
        /** True if the downloaded file's bytes matched the source-published SHA-256. */
        val shaVerified: Boolean = false
    ) : UiState
    data class ScanAsk(val candidate: DownloadCandidate) : UiState
}

internal enum class FastModeChoice { USE, NEXT }

internal sealed interface FastModeFindResult {
    data class Exact(val candidate: DownloadCandidate) : FastModeFindResult
    data class VersionMismatch(val candidate: DownloadCandidate) : FastModeFindResult
    object None : FastModeFindResult
    /**
     * The source has a file, but this pass will not take it. A plain APK found
     * while split archives are still being searched is not a failed lookup.
     */
    object Deferred : FastModeFindResult
    /** The lookup itself failed (sign-in, blocked page), so it says nothing about the build. */
    data class Failed(val message: String) : FastModeFindResult
}

internal data class FastModeNoMatchSummary(val message: String, val logLine: String)

internal enum class FastModeNoMatchOutcome(
    @param:StringRes val messageRes: Int,
    val logLine: String
) {
    ALL_FAILED(
        R.string.ui_no_source_checked,
        "Fast Mode: every source lookup failed, so the exact version is unknown. Use the sources below."
    ),
    NONE_CHECKED(
        R.string.ui_no_source_checked,
        "Fast Mode: no source could be checked for the exact version. Use the sources below."
    ),
    PARTIAL_FAILED(
        R.string.ui_no_source_exact_partial,
        "Fast Mode: no checked source had the exact version; some lookups failed. Use the sources below."
    ),
    NONE_FOUND(
        R.string.ui_no_source_exact,
        "Fast Mode: no source had the exact version. Use the sources below."
    )
}

internal fun selectFastModeNoMatchOutcome(
    anyLookupCompleted: Boolean,
    anyLookupFailed: Boolean
): FastModeNoMatchOutcome = when {
    !anyLookupCompleted && anyLookupFailed -> FastModeNoMatchOutcome.ALL_FAILED
    !anyLookupCompleted -> FastModeNoMatchOutcome.NONE_CHECKED
    anyLookupFailed -> FastModeNoMatchOutcome.PARTIAL_FAILED
    else -> FastModeNoMatchOutcome.NONE_FOUND
}

/**
 * What Fast Mode says when no source gave the requested build. A failed lookup says nothing
 * about the build, so when some sources failed the message must not claim none has it.
 */
internal fun fastModeNoMatchSummary(
    anyLookupCompleted: Boolean,
    anyLookupFailed: Boolean,
    versionLabel: String
): FastModeNoMatchSummary {
    val outcome = selectFastModeNoMatchOutcome(anyLookupCompleted, anyLookupFailed)
    val message = when (outcome) {
        FastModeNoMatchOutcome.ALL_FAILED,
        FastModeNoMatchOutcome.NONE_CHECKED -> "No source could be checked for $versionLabel."
        FastModeNoMatchOutcome.PARTIAL_FAILED ->
            "No checked source had the exact version $versionLabel, and some sources could not be checked."
        FastModeNoMatchOutcome.NONE_FOUND -> "No source had the exact version $versionLabel."
    }
    return FastModeNoMatchSummary(message, outcome.logLine)
}

internal fun fastModeNoMatchSummary(
    context: Context,
    anyLookupCompleted: Boolean,
    anyLookupFailed: Boolean,
    versionLabel: String
): FastModeNoMatchSummary {
    val outcome = selectFastModeNoMatchOutcome(anyLookupCompleted, anyLookupFailed)
    return FastModeNoMatchSummary(
        context.getString(outcome.messageRes, versionLabel),
        outcome.logLine
    )
}

internal data class SwitchCandidatePrompt(
    val source: DownloadSource,
    val detail: String,
    val candidates: List<DownloadCandidate>
)

internal data class FastModeProgress(
    val sourceLabel: String? = null,
    val detail: String = "",
    val percent: Int? = null,
    val speedBytesPerSec: Double = 0.0,
    val etaMs: Long? = null,
    val paused: Boolean = false,
    val connections: Int = 1,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val done: Boolean = false,
    val succeeded: Boolean = false,
    // Present once Fast Mode finishes so the regular source list stays reachable.
    val result: CandidateResult? = null,
    // Set while Fast Mode waits for the user to accept a version-code mismatch
    // or to solve a captcha for an exact captcha-gated candidate.
    val awaitingDecision: Boolean = false,
    val awaitingCaptcha: Boolean = false,
    val mismatchDetail: String? = null,
    // True while Fast Mode (ALWAYS_ASK) asks which version to fetch.
    val awaitingVersionChoice: Boolean = false,
    val versionChoiceDetail: String? = null,
    // The requested version shown on the ALWAYS_ASK prompt, so the user can
    // compare it against the newest version each source offers.
    val versionChoiceRequested: String? = null,
    // True once the downloaded file's bytes matched the source-published SHA-256;
    // shown persistently on the card (not just the transient post-download status).
    val shaVerified: Boolean = false,
    // Reused by the automatic retry flow so the card does not claim Fast Mode.
    val title: String? = null
)
