package bijlicheck.app

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import bijlicheck.vision.camera.CameraScreen
import java.util.Locale

/** Settings file name, also used when the activity chooses its language. */
const val SETTINGS_NAME = "bijlicheck.settings"

class MainActivity : ComponentActivity() {

    /** Applies the language chosen in Settings before the UI is made. */
    override fun attachBaseContext(newBase: Context) {
        val language = newBase.getSharedPreferences(SETTINGS_NAME, Context.MODE_PRIVATE).getString("language", null)
        val locale = when (language) {
            "en" -> Locale("en")
            "hi" -> Locale("hi")
            else -> null
        }
        super.attachBaseContext(if (locale == null) newBase else {
            val config = Configuration(newBase.resources.configuration)
            config.setLocale(locale)
            newBase.createConfigurationContext(config)
        })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        setContent {
            Box(Modifier.fillMaxSize().background(Look.Casing)) {
                CameraScreen()
            }
        }
    }
}
