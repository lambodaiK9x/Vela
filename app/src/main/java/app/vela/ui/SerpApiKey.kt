package app.vela.ui

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import app.vela.core.data.RoutingPrefs

/**
 * The person's SerpApi key (pref `serpapi_key`), for the motorbike route that follows Google's
 * ([app.vela.core.data.SerpApiGuide]). Empty = off. Mirrors into [RoutingPrefs.serpApiKey], which
 * the directions engine reads.
 *
 * It lives in its own preferences file, `vela_serpapi`, which backup_rules.xml and
 * data_extraction_rules.xml leave out on purpose: the file is a secret, and an include list means
 * a new file is not backed up until it is added there.
 */
object SerpApiKey {
    val key = mutableStateOf("")

    fun init(context: Context) {
        key.value = prefs(context).getString(KEY, "").orEmpty()
        RoutingPrefs.serpApiKey = key.value
    }

    fun set(context: Context, value: String) {
        val v = value.trim()
        key.value = v
        RoutingPrefs.serpApiKey = v
        prefs(context).edit().putString(KEY, v).apply()
    }

    private fun prefs(c: Context) = c.getSharedPreferences("vela_serpapi", Context.MODE_PRIVATE)

    private const val KEY = "serpapi_key"
}
