package app.speeltafel

import android.content.Context
import android.os.Bundle
import android.webkit.CookieManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.speeltafel.ui.ShellApp

class MainActivity : ComponentActivity() {
    private lateinit var browser: Browser
    private lateinit var alerts: TurnAlerts

    // The app's own texts in the language picked in the app, not Android's.
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Lang.wrap(newBase))
    }

    /**
     * Rebuilds the activity in the new language. The page comes back through the same saved
     * state as after Android reclaims the activity: the same address, with the session intact.
     */
    private fun setLanguage(language: Language) {
        val prefs = Prefs(this)
        if (language == prefs.language) return
        prefs.language = language
        recreate()
    }

    /** Stores a display switch and shows the change at once. */
    private fun setDisplay(option: DisplayOption, on: Boolean) {
        Prefs(this).setDisplay(option, on)
        browser.state.display = browser.state.display.with(option, on)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val prefs = Prefs(this)
        val state = ShellState().apply {
            originalView = prefs.originalView
            display = prefs.display
        }
        alerts = TurnAlerts(this, state, prefs)
        browser = Browser(this, state, prefs, alerts)
        // adb shell am start -n app.speeltafel/.MainActivity --ez observe true
        browser.observeAll = BuildConfig.DEBUG && intent.getBooleanExtra("observe", false)

        val restored = savedInstanceState?.let { browser.webView.restoreState(it) } != null
        // The app opens on the user's tables; logged out, the site sends that to its login page.
        if (!restored) browser.load(Site.TABLES)

        setContent {
            ShellApp(browser, alerts, language = prefs.language, onLanguage = ::setLanguage, onDisplay = ::setDisplay)
        }
    }

    override fun onStart() {
        super.onStart()
        AppVisibility.visible = true
        browser.webView.onResume()
        alerts.onStart()
    }

    override fun onStop() {
        AppVisibility.visible = false
        alerts.onStop()
        // With the keep-running way of turn alerts, the page keeps running out of view, like a
        // tab left open in the background; that is what that alert depends on. Otherwise the
        // page is put to rest.
        val state = browser.state
        if (!(state.turnAlerts && state.alertMode == AlertMode.Active)) browser.webView.onPause()
        CookieManager.getInstance().flush()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        browser.webView.saveState(outState)
    }

    override fun onDestroy() {
        alerts.onDestroy()
        browser.destroy()
        super.onDestroy()
    }
}
