package app.vela.ui.settings.sections

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.core.data.RoutingPrefs
import app.vela.ui.MotorbikeRoute
import app.vela.ui.settings.Hint
import app.vela.ui.settings.SelectableRow
import app.vela.ui.settings.settingsAnchor

/**
 * "Motorbike route": Google's route or the open router's, and for the latter the top speed and the primary-road setting of the motor_scooter profile a
 * motorbike trip is planned with ([MotorbikeRoute]). The choices apply to the next route.
 */
@Composable
internal fun MotorbikeRow() {
    val context = LocalContext.current
    val title = stringResource(R.string.settings_motorbike_title)
    Column(Modifier.fillMaxWidth().settingsAnchor(title).padding(top = 12.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 16.dp))
        SelectableRow(
            label = stringResource(R.string.settings_motorbike_google),
            selected = MotorbikeRoute.google.value,
            onClick = { MotorbikeRoute.setGoogle(context, true) },
        )
        SelectableRow(
            label = stringResource(R.string.settings_motorbike_open),
            selected = !MotorbikeRoute.google.value,
            onClick = { MotorbikeRoute.setGoogle(context, false) },
        )
        // The open router's settings do nothing for a Google route.
        if (MotorbikeRoute.google.value) {
            Hint(stringResource(R.string.settings_motorbike_google_hint))
        } else {
            OpenRouterChoices(context)
        }
    }
}

/** The motor_scooter profile's settings: top speed, main roads, hills and living streets. */
@Composable
private fun OpenRouterChoices(context: android.content.Context) {
    Column {
        Hint(stringResource(R.string.settings_motorbike_hint))
        Text(
            stringResource(R.string.settings_motorbike_speed),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        MotorbikeRoute.SPEEDS.forEach { kph ->
            SelectableRow(
                label = if (kph == RoutingPrefs.MOTORBIKE_TOP_KPH_DEFAULT) stringResource(R.string.settings_motorbike_speed_default, kph)
                else stringResource(R.string.settings_motorbike_speed_value, kph),
                selected = MotorbikeRoute.topKph.value == kph,
                onClick = { MotorbikeRoute.setTopKph(context, kph) },
            )
        }
        Text(
            stringResource(R.string.settings_motorbike_primary),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        listOf(
            MotorbikeRoute.PRIMARY_LESS to stringResource(R.string.settings_motorbike_primary_less),
            MotorbikeRoute.PRIMARY_NORMAL to stringResource(R.string.settings_motorbike_primary_normal),
            MotorbikeRoute.PRIMARY_MORE to stringResource(R.string.settings_motorbike_primary_more),
        ).forEach { (value, label) ->
            SelectableRow(
                label = label,
                selected = MotorbikeRoute.primary.value == value,
                onClick = { MotorbikeRoute.setPrimary(context, value) },
            )
        }
        Choices(
            R.string.settings_motorbike_hills, MotorbikeRoute.HILLS,
            listOf(R.string.settings_motorbike_hills_less, R.string.settings_motorbike_normal, R.string.settings_motorbike_hills_more),
            MotorbikeRoute.hills.value,
        ) { MotorbikeRoute.setHills(context, it) }
        Choices(
            R.string.settings_motorbike_living, MotorbikeRoute.LIVING,
            listOf(R.string.settings_motorbike_living_less, R.string.settings_motorbike_normal, R.string.settings_motorbike_living_more),
            MotorbikeRoute.living.value,
        ) { MotorbikeRoute.setLiving(context, it) }
    }
}

@Composable
private fun Choices(title: Int, values: List<Double>, labels: List<Int>, current: Double, onPick: (Double) -> Unit) {
    Text(
        stringResource(title),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
    values.zip(labels).forEach { (value, label) ->
        SelectableRow(label = stringResource(label), selected = current == value, onClick = { onPick(value) })
    }
}
