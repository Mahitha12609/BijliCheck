package bijlicheck.vision.camera

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import bijlicheck.app.BlockButton
import bijlicheck.app.Look
import bijlicheck.app.R

/** Shows [content] once the camera is allowed, and explains why it is needed until then. */
@Composable
fun CameraPermission(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    fun allowed() = context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    var granted by remember { mutableStateOf(allowed()) }
    // Android stops showing its dialog after repeated refusals, so settings is then the only way.
    var blocked by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(RequestPermission()) {
        granted = it
        blocked = !it && activity?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == false
    }
    // Picks up a change made in settings.
    LifecycleResumeEffect(Unit) {
        granted = allowed()
        onPauseOrDispose { }
    }

    if (granted) {
        content()
        return
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(28.dp), Arrangement.Bottom) {
        BasicText(stringResource(R.string.permission_title), style = Look.Title)
        BasicText(stringResource(R.string.permission_reason), Modifier.padding(top = 8.dp, bottom = 28.dp), Look.Body)
        BlockButton(
            stringResource(if (blocked) R.string.permission_settings else R.string.permission_allow),
            onClick = {
                if (blocked) {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    )
                } else {
                    ask.launch(Manifest.permission.CAMERA)
                }
            }
        )
    }
}
