package bijlicheck.vision.records

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import bijlicheck.app.BlockButton
import bijlicheck.app.Look
import bijlicheck.app.R
import bijlicheck.app.Rule
import bijlicheck.vision.camera.Page
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** STEP 7: the complaint copilot — evidence pack as a shareable PDF plus the escalation ladder. */
@Composable
internal fun CopilotScreen(records: SavedRecords, say: (Int) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    var share by rememberSaveable { mutableIntStateOf(0) }
    var reminded by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(share) {
        if (share == 0) return@LaunchedEffect
        try {
            val file = withContext(Dispatchers.IO) { EvidencePack.render(context, EvidencePack.packLines(records)) }
            EvidencePack.share(context, file)
        } catch (_: IOException) {
            say(R.string.error_capture)
        }
    }

    val notifyGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
    // A no-op callback keeps the permission prompt alive; the reminder is scheduled regardless and
    // Reminder.notify re-checks permission itself at fire time.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    var pendingRemind by remember { mutableStateOf(false) }
    LaunchedEffect(pendingRemind) {
        if (!pendingRemind) return@LaunchedEffect
        Reminder.schedule(context)
        reminded = true
        pendingRemind = false
    }

    Page(bottom = { BlockButton(stringResource(R.string.back), onClose) }) {
        BasicText(stringResource(R.string.copilot_title), style = Look.Title)
        BasicText(stringResource(R.string.copilot_note), Modifier.padding(top = 4.dp, bottom = 16.dp), Look.Body)

        BlockButton(stringResource(R.string.copilot_share), { share++ })

        Rule(Modifier.padding(vertical = 14.dp))
        BasicText(stringResource(R.string.copilot_ladder), Modifier.padding(bottom = 6.dp), Look.Label)
        for (id in intArrayOf(R.string.ladder_1, R.string.ladder_2, R.string.ladder_3, R.string.ladder_4)) {
            BasicText(stringResource(id), Modifier.padding(vertical = 5.dp), Look.Body)
        }

        BlockButton(stringResource(R.string.copilot_remind), {
            if (!notifyGranted) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            pendingRemind = true
        })
        if (reminded) {
            BasicText(stringResource(R.string.copilot_remind_set), Modifier.padding(top = 10.dp), Look.Note)
        }
    }
}
