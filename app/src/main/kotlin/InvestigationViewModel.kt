package bijlicheck.vision.camera

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import bijlicheck.billing.xray.Language
import bijlicheck.vision.records.InvestigationInput
import bijlicheck.vision.records.InvestigationResult
import bijlicheck.vision.records.investigate
import bijlicheck.vision.records.investigateLocalized
import bijlicheck.vision.records.withBillCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Simple state holder for the investigation engine. Not an Android ViewModel —
 *  instantiated with `remember { InvestigationViewModel() }` in the composable.
 *  Calls [investigate] off the main thread and augments the result with
 *  [withBillCheck] for tariff verification. */
class InvestigationViewModel {
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var result by mutableStateOf<InvestigationResult?>(null)
        private set

    private var job: Job? = null
    private val scope = CoroutineScope(Dispatchers.Default)

    /** Runs the engine off the main thread. Catches every exception
     *  and exposes a user-readable message — never a stack trace. */
    fun run(input: InvestigationInput, language: Language = Language.ENGLISH, onDone: (() -> Unit)? = null) {
        job?.cancel()
        loading = true
        error = null
        result = null
        job = scope.launch {
            try {
                val base = if (language == Language.HINDI) investigateLocalized(input, Language.HINDI)
                    else investigate(input)
                val enriched = base.withBillCheck(input)
                withContext(Dispatchers.Main) {
                    result = enriched
                    loading = false
                    onDone?.invoke()
                }
            } catch (_: CancellationException) {
                // Cancelled deliberately — new run will follow
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    error = when {
                        e.message?.contains("ready", ignoreCase = true) == true ->
                            "The bill is missing some details. Go back and check the bill photo."
                        e.message?.contains("require", ignoreCase = true) == true ->
                            "This bill needs more information before it can be checked."
                        else -> "Something went wrong while checking your bill."
                    }
                    loading = false
                }
            }
        }
    }

    /** Reset for a new investigation. */
    fun reset() {
        job?.cancel()
        loading = false
        error = null
        result = null
    }
}
