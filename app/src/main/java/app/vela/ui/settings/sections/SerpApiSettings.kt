package app.vela.ui.settings.sections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.core.data.SerpApiGuide
import app.vela.ui.SerpApiKey
import app.vela.ui.dpadFieldEscape
import app.vela.ui.dpadHighlight
import app.vela.ui.settings.settingsAnchor
import app.vela.ui.settings.settingsFieldColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * "Motorbike route from Google (SerpApi)": the key field, a free check of the key, and how the
 * last motorbike trip went. With a key set, a motorbike trip follows Google's two-wheeler route
 * ([SerpApiGuide]); with none, the open router's own route is used, as before.
 */
@Composable
internal fun SerpApiRow() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<SerpApiGuide.Check?>(null) }
    val title = stringResource(R.string.settings_serpapi_title)
    Column(Modifier.fillMaxWidth().settingsAnchor(title).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(
            stringResource(R.string.settings_serpapi_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        OutlinedTextField(
            value = SerpApiKey.key.value,
            onValueChange = { SerpApiKey.set(context, it); result = null },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).dpadFieldEscape(),
            singleLine = true,
            shape = CircleShape,
            colors = settingsFieldColors(),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            placeholder = { Text(stringResource(R.string.settings_serpapi_placeholder), maxLines = 1) },
        )
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextButton(
                enabled = !busy && SerpApiKey.key.value.isNotBlank(),
                onClick = {
                    busy = true
                    result = null
                    val key = SerpApiKey.key.value
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { SerpApiGuide.verify(key) }
                        result = r
                        busy = false
                    }
                },
                modifier = Modifier.dpadHighlight(RoundedCornerShape(20.dp)),
            ) { Text(stringResource(R.string.settings_serpapi_test)) }
            val r = result
            if (r != null) {
                val left = r.left
                val total = r.perMonth
                Text(
                    when {
                        r.ok && left != null && total != null -> stringResource(R.string.settings_serpapi_ok_left, left, total)
                        r.ok -> stringResource(R.string.settings_serpapi_ok)
                        else -> outcomeText(r.problem)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (r.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        val last = SerpApiGuide.last
        if (last != null && last != SerpApiGuide.Outcome.OK && SerpApiKey.key.value.isNotBlank()) {
            Text(
                stringResource(R.string.settings_serpapi_last, outcomeText(last)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun outcomeText(o: SerpApiGuide.Outcome?): String = stringResource(
    when (o) {
        SerpApiGuide.Outcome.KEY -> R.string.settings_serpapi_bad_key
        SerpApiGuide.Outcome.QUOTA -> R.string.settings_serpapi_quota
        SerpApiGuide.Outcome.NO_ROUTE -> R.string.settings_serpapi_no_route
        SerpApiGuide.Outcome.OFF_GOOGLE -> R.string.settings_serpapi_off_google
        else -> R.string.settings_serpapi_net
    },
)
