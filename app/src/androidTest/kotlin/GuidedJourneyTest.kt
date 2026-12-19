package bijlicheck.app

import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test

class GuidedJourneyTest {
    private val device = InstrumentationRegistry.getInstrumentation()

    private fun awaitLabel(id: Int, click: Boolean = false) {
        val label = device.targetContext.getString(id)
        val until = SystemClock.elapsedRealtime() + 8000
        while (SystemClock.elapsedRealtime() < until) {
            val root = device.uiAutomation.rootInActiveWindow
            for (node in root?.findAccessibilityNodeInfosByText(label).orEmpty()) {
                if (!click) return
                var target: AccessibilityNodeInfo? = node
                while (target != null && !target.isClickable) target = target.parent
                if (target != null && target.isEnabled &&
                    target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
            }
            SystemClock.sleep(100)
        }
        error("Could not find or interact with $label")
    }

    @Test fun sampleSurvivesRecreationAndReturnsHome() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitLabel(R.string.try_sample, true)
            awaitLabel(R.string.inv_step_current)
            awaitLabel(R.string.inv_continue, true)
            awaitLabel(R.string.inv_step_prior)
            awaitLabel(R.string.inv_continue, true)
            awaitLabel(R.string.inv_step_readings)
            scenario.recreate()
            awaitLabel(R.string.inv_step_readings)
            awaitLabel(R.string.inv_continue, true)
            awaitLabel(R.string.inv_step_changes)
            awaitLabel(R.string.inv_see_diagnosis, true)
            awaitLabel(R.string.inv_step_diagnosis)
            awaitLabel(R.string.inv_see_action, true)
            awaitLabel(R.string.inv_step_action)
            awaitLabel(R.string.home_return, true)
            awaitLabel(R.string.try_sample)
        }
    }
}
