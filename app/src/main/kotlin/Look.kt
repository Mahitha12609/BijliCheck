package bijlicheck.app

import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Colours and type taken from a household meter: pale casing, printed ink, LCD glass, red pulse lamp. */
object Look {
    val Casing = Color(0xFFE7E4D8)
    val Ink = Color(0xFF1F2620)
    val Faded = Color(0xFF585B4E)
    val Rule = Color(0xFFB4B09F)
    val Lcd = Color(0xFFB9C6A3)

    /** Only for recording and things that are wrong. */
    val Lamp = Color(0xFFB3261A)

    private val narrow = FontFamily(Typeface.create("sans-serif-condensed", Typeface.NORMAL))
    val Body = TextStyle(color = Ink, fontSize = 16.sp, lineHeight = 23.sp)
    val Note = Body.copy(color = Faded, fontSize = 14.sp, lineHeight = 20.sp)
    val Label = TextStyle(color = Ink, fontFamily = narrow, fontWeight = FontWeight.Bold, fontSize = 18.sp)
    val Title = Label.copy(fontSize = 25.sp, lineHeight = 30.sp)
    val Digits = TextStyle(color = Ink, fontFamily = FontFamily.Monospace, fontSize = 18.sp)
}

@Composable
fun Rule(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(1.dp).background(Look.Rule))

@Composable
fun BlockButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = Look.Ink
) {
    Box(
        modifier
            .heightIn(min = 56.dp)
            .background(if (enabled) color else Look.Faded)
            .clickable(enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 12.dp),
        Alignment.Center
    ) { BasicText(text, style = Look.Label.copy(color = Look.Casing)) }
}

@Composable
fun TextButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.heightIn(min = 56.dp).clickable(role = Role.Button, onClick = onClick),
        Alignment.Center
    ) { BasicText(text, style = Look.Label.copy(textDecoration = TextDecoration.Underline)) }
}
