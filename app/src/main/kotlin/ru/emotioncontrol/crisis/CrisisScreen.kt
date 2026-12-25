package ru.emotioncontrol.crisis

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import ru.emotioncontrol.R
import ru.emotioncontrol.core.AppScope
import ru.emotioncontrol.core.ui.AppScreen
import ru.emotioncontrol.core.ui.FlatCard
import ru.emotioncontrol.core.ui.ScreenColumn
import ru.emotioncontrol.core.ui.SecondaryText
import ru.emotioncontrol.core.ui.SectionTitle
import ru.emotioncontrol.settings.SettingsRepository
import javax.inject.Inject

private const val EMERGENCY = "112"

@HiltViewModel
class CrisisViewModel @Inject constructor(private val settings: SettingsRepository, @param:AppScope private val scope: CoroutineScope) : ViewModel() {
    suspend fun phone(): String = settings.current().contactPhone

    fun save(phone: String) {
        scope.launch { settings.setContactPhone(phone.trim()) }
    }
}

/** Спокойный экран поддержки. Кнопки открывают набор номера, звонок сами не начинают. */
@Composable
fun CrisisScreen(onBack: () -> Unit, viewModel: CrisisViewModel = hiltViewModel()) {
    val context = LocalContext.current
    var phone by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { if (phone == null) phone = viewModel.phone() }

    AppScreen(stringResource(R.string.crisis_title), onBack) { padding ->
        ScreenColumn(padding) {
            Text(stringResource(R.string.crisis_text), style = MaterialTheme.typography.bodyLarge)
            FlatCard {
                SectionTitle(stringResource(R.string.crisis_emergency))
                Button({ dial(context, EMERGENCY) }, Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = MaterialTheme.shapes.large) {
                    Text(stringResource(R.string.crisis_dial, EMERGENCY), style = MaterialTheme.typography.titleMedium)
                }
            }
            FlatCard {
                SectionTitle(stringResource(R.string.crisis_contact))
                val current = phone.orEmpty()
                OutlinedTextField(
                    current,
                    { phone = it; viewModel.save(it) },
                    Modifier.fillMaxWidth(),
                    enabled = phone != null,
                    label = { Text(stringResource(R.string.crisis_contact_phone)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                )
                OutlinedButton({ dial(context, current) }, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = current.isNotBlank(), shape = MaterialTheme.shapes.large) {
                    Text(stringResource(R.string.crisis_contact_dial), style = MaterialTheme.typography.titleMedium)
                }
            }
            SecondaryText(stringResource(R.string.crisis_dial_note))
            SecondaryText(stringResource(R.string.crisis_disclaimer))
        }
    }
}

private fun dial(context: Context, number: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number.trim(), null)))
    } catch (_: ActivityNotFoundException) {
        // На планшете без телефона набирать нечем: номер виден на экране.
    }
}
