package ru.emotioncontrol.settings

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.emotioncontrol.R
import ru.emotioncontrol.core.backup.ImportMode
import ru.emotioncontrol.core.time.RuDates
import ru.emotioncontrol.core.ui.AppIcon
import ru.emotioncontrol.core.ui.AppScreen
import ru.emotioncontrol.core.ui.ConfirmDialog
import ru.emotioncontrol.core.ui.FlatCard
import ru.emotioncontrol.core.ui.LinkCard
import ru.emotioncontrol.core.ui.ScreenColumn
import ru.emotioncontrol.core.ui.SecondaryText
import ru.emotioncontrol.core.ui.SectionTitle
import ru.emotioncontrol.core.ui.ThemeMode
import ru.emotioncontrol.core.ui.TimeDialog
import ru.emotioncontrol.reminders.Notifications
import ru.emotioncontrol.widget.WidgetPinner
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import ru.emotioncontrol.core.R as CoreR

@Composable
fun SettingsScreen(onBack: () -> Unit, onOpenCrisis: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val message = state.message?.let { stringResource(it) }
    LaunchedEffect(message) {
        if (message != null) {
            snackbar.showSnackbar(message)
            viewModel.messageShown()
        }
    }

    AppScreen(stringResource(R.string.settings_title), onBack, snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        ScreenColumn(padding) {
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            ThemeCard(state.settings.theme, viewModel::setTheme)
            RemindersCard(state.settings, viewModel)
            FlatCard {
                SectionTitle(stringResource(R.string.settings_sections))
                SwitchRow(stringResource(R.string.settings_show_regulation), state.settings.showRegulation, viewModel::setShowRegulation)
                SwitchRow(stringResource(R.string.settings_show_empathy), state.settings.showEmpathy, viewModel::setShowEmpathy)
                SecondaryText(stringResource(R.string.settings_sections_note))
            }
            WidgetCard()
            BackupCard(state, viewModel)
            LinkCard(stringResource(R.string.crisis_title), stringResource(R.string.crisis_link_text), onOpenCrisis)
        }
    }
    ImportDialogs(state, viewModel)
}

@Composable
private fun ThemeCard(theme: ThemeMode, onChange: (ThemeMode) -> Unit) {
    FlatCard {
        SectionTitle(stringResource(R.string.settings_theme))
        Column(Modifier.selectableGroup()) {
            ThemeMode.entries.forEach { mode ->
                val title = when (mode) {
                    ThemeMode.SYSTEM -> R.string.theme_system
                    ThemeMode.LIGHT -> R.string.theme_light
                    ThemeMode.DARK -> R.string.theme_dark
                }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(mode == theme, role = Role.RadioButton) { onChange(mode) },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    RadioButton(mode == theme, null)
                    Text(stringResource(title))
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, Modifier.weight(1f))
        Switch(checked, null)
    }
}

@Composable
private fun RemindersCard(settings: Settings, viewModel: SettingsViewModel) {
    val context = LocalContext.current
    // Разрешение запрашивается только здесь, при включении.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.setReminders(true) else viewModel.notificationsDenied()
    }
    var editing by rememberSaveable { mutableStateOf<LocalTime?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }

    FlatCard {
        SectionTitle(stringResource(R.string.settings_reminders))
        SwitchRow(stringResource(R.string.settings_reminders_switch), settings.remindersEnabled) { enabled ->
            if (!enabled || Notifications.allowed(context)) viewModel.setReminders(enabled)
            else permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (settings.remindersEnabled) {
            settings.reminderTimes.forEach { time ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton({ editing = time }, shape = MaterialTheme.shapes.medium) { Text(RuDates.time(time)) }
                    if (settings.reminderTimes.size > 1) {
                        IconButton({ viewModel.changeReminder(time, null) }) {
                            AppIcon(CoreR.drawable.ic_close, stringResource(R.string.settings_reminder_remove, RuDates.time(time)), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (settings.reminderTimes.size < Settings.MAX_REMINDERS) {
                TextButton({ adding = true }) { Text(stringResource(R.string.settings_reminder_add)) }
            }
            SoundRow(settings.reminderSound, viewModel::setReminderSound)
            SecondaryText(stringResource(R.string.settings_reminders_note))
        }
    }
    editing?.let { time -> TimeDialog(time, { editing = null }, { viewModel.changeReminder(time, it) }) }
    if (adding) TimeDialog(LocalTime.NOON, { adding = false }, { viewModel.changeReminder(null, it) })
}

/** Звук выбирается в системном списке, там же его можно прослушать. */
@Composable
private fun SoundRow(sound: ReminderSound, onPick: (Uri?) -> Unit) {
    val context = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            onPick(IntentCompat.getParcelableExtra(data, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java))
        }
    }
    val silent = stringResource(R.string.settings_sound_silent)
    val standard = stringResource(R.string.settings_sound_default)
    val title by produceState("", sound) {
        value = when (sound) {
            ReminderSound.Silent -> silent
            ReminderSound.Default -> standard
            is ReminderSound.Custom -> withContext(Dispatchers.IO) { RingtoneManager.getRingtone(context, sound.uri)?.getTitle(context) } ?: standard
        }
    }
    val pickerTitle = stringResource(R.string.settings_sound)
    OutlinedButton(
        {
            val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM or RingtoneManager.TYPE_NOTIFICATION)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, pickerTitle)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, ReminderSound.Default.uri)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, sound.uri)
            try {
                pick.launch(intent)
            } catch (_: ActivityNotFoundException) {
                // На телефоне нет системного списка звуков: остаётся текущий.
            }
        },
        shape = MaterialTheme.shapes.medium,
    ) { Text(stringResource(R.string.settings_sound_value, title)) }
}

@Composable
private fun WidgetCard() {
    val context = LocalContext.current
    val supported = remember { WidgetPinner.isSupported(context) }
    FlatCard {
        SectionTitle(stringResource(R.string.settings_widget))
        if (supported) {
            OutlinedButton({ WidgetPinner.request(context) }, shape = MaterialTheme.shapes.medium) { Text(stringResource(R.string.settings_widget_add)) }
        } else {
            SecondaryText(stringResource(R.string.settings_widget_manual))
        }
    }
}

@Composable
private fun BackupCard(state: SettingsState, viewModel: SettingsViewModel) {
    var warn by rememberSaveable { mutableStateOf(false) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(viewModel::export) }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(viewModel::openImport) }

    FlatCard {
        SectionTitle(stringResource(R.string.settings_backup))
        val last = state.settings.lastExport
        SecondaryText(
            if (last == null) stringResource(R.string.export_never)
            else stringResource(R.string.export_last, RuDates.dayYear(Instant.ofEpochMilli(last).atZone(ZoneId.systemDefault()).toLocalDate())),
        )
        OutlinedButton({ warn = true }, enabled = !state.busy, shape = MaterialTheme.shapes.medium) { Text(stringResource(R.string.export_action)) }
        // Тип файла не ограничиваем: многие файловые менеджеры не знают, что .json это application/json.
        OutlinedButton({ import.launch(arrayOf("*/*")) }, enabled = !state.busy, shape = MaterialTheme.shapes.medium) { Text(stringResource(R.string.import_action)) }
    }
    if (warn) {
        ConfirmDialog(
            stringResource(R.string.export_action), stringResource(R.string.export_warning), stringResource(R.string.export_continue),
            onConfirm = { export.launch(viewModel.exportFileName) }, onDismiss = { warn = false },
        )
    }
}

@Composable
private fun ImportDialogs(state: SettingsState, viewModel: SettingsViewModel) {
    if (state.pendingImport == null) return
    var confirmReplace by rememberSaveable { mutableStateOf(false) }
    if (confirmReplace) {
        ConfirmDialog(
            stringResource(R.string.import_replace_title), stringResource(R.string.import_replace_text), stringResource(R.string.import_replace),
            onConfirm = { viewModel.import(ImportMode.REPLACE) }, onDismiss = { confirmReplace = false },
        )
    } else {
        AlertDialog(
            onDismissRequest = viewModel::cancelImport,
            title = { Text(stringResource(R.string.import_mode_title)) },
            text = { Text(stringResource(R.string.import_mode_text)) },
            confirmButton = {
                TextButton({ viewModel.import(ImportMode.MERGE) }) { Text(stringResource(R.string.import_merge)) }
                TextButton({ confirmReplace = true }) { Text(stringResource(R.string.import_replace)) }
            },
            dismissButton = { TextButton(viewModel::cancelImport) { Text(stringResource(CoreR.string.action_cancel)) } },
        )
    }
}
