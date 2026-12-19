package bijlicheck.vision.camera

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import bijlicheck.app.BlockButton
import bijlicheck.app.Look
import bijlicheck.app.R

/** Shows [content] once the camera is allowed. Until then the [gallery] still works. */
@Composable
internal fun CameraPermission(heading: @Composable () -> Unit, gallery: @Composable () -> Unit, content: @Composable () -> Unit) {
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
    WithoutCamera(heading, R.string.permission_title, R.string.permission_reason, gallery) {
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

@Composable
internal fun WithoutCamera(
    heading: @Composable () -> Unit,
    @StringRes title: Int,
    @StringRes reason: Int,
    gallery: @Composable () -> Unit,
    button: @Composable () -> Unit = {}
) {
    Column(Modifier.fillMaxSize().background(Look.Casing).safeDrawingPadding().padding(horizontal = 20.dp)) {
        heading()
        Spacer(Modifier.weight(1f))
        BasicText(stringResource(title), style = Look.Title)
        BasicText(stringResource(reason), Modifier.padding(top = 8.dp, bottom = 20.dp), Look.Body)
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            gallery()
            button()
        }
    }
}
