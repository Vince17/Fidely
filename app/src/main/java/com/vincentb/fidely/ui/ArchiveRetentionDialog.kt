package com.vincentb.fidely.ui

import android.content.res.Resources
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.vincentb.fidely.R
import com.vincentb.fidely.data.ARCHIVE_RETENTIONS
import java.time.Period

private const val MAX_DIGITS = 3

/** « 30 jours », « 3 mois » : une durée est enregistrée soit en jours, soit en mois. */
fun retentionText(retention: Period, resources: Resources): String {
    val months = retention.toTotalMonths().toInt()
    return if (months > 0) {
        resources.getQuantityString(R.plurals.months_short, months, months)
    } else {
        resources.getQuantityString(R.plurals.days_short, retention.days, retention.days)
    }
}

/** Choix du délai avant la suppression définitive des cartes archivées ; null = jamais. */
@Composable
fun ArchiveRetentionDialog(current: Period?, onDismiss: () -> Unit, onConfirm: (Period?) -> Unit) {
    val resources = LocalResources.current
    val currentIsCustom = current != null && current !in ARCHIVE_RETENTIONS
    var custom by rememberSaveable { mutableStateOf(currentIsCustom) }
    var choice by rememberSaveable { mutableStateOf(current) }
    var inMonths by rememberSaveable { mutableStateOf(currentIsCustom && current.toTotalMonths() > 0) }
    var count by rememberSaveable {
        mutableStateOf(
            if (currentIsCustom) (if (inMonths) current.toTotalMonths() else current.days).toString() else ""
        )
    }
    val customPeriod = count.toIntOrNull()?.takeIf { it > 0 }?.let {
        if (inMonths) Period.ofMonths(it) else Period.ofDays(it)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.archive_retention)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    stringResource(R.string.archive_retention_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                (listOf<Period?>(null) + ARCHIVE_RETENTIONS).forEach { period ->
                    RetentionChoice(
                        text = period?.let { retentionText(it, resources) }
                            ?: stringResource(R.string.archive_retention_never),
                        selected = !custom && choice == period,
                        onClick = {
                            custom = false
                            choice = period
                        }
                    )
                }
                RetentionChoice(
                    text = stringResource(R.string.archive_retention_custom),
                    selected = custom,
                    onClick = { custom = true }
                )
                if (custom) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = count,
                            onValueChange = { text -> count = text.filter { it in '0'..'9' }.take(MAX_DIGITS) },
                            label = { Text(stringResource(R.string.archive_retention_count)) },
                            isError = count.isNotEmpty() && customPeriod == null,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            listOf(false to R.string.unit_days, true to R.string.unit_months)
                                .forEachIndexed { index, (months, label) ->
                                    SegmentedButton(
                                        selected = inMonths == months,
                                        onClick = { inMonths = months },
                                        shape = SegmentedButtonDefaults.itemShape(index, 2),
                                        icon = {}
                                    ) { Text(stringResource(label)) }
                                }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(if (custom) customPeriod else choice) },
                enabled = !custom || customPeriod != null
            ) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun RetentionChoice(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(text, modifier = Modifier.padding(start = 12.dp))
    }
}

/** Des cartes ont déjà dépassé le délai choisi : elles seraient supprimées tout de suite. */
@Composable
fun OverdueCardsDialog(count: Int, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.archive_overdue_title)) },
        text = { Text(pluralStringResource(R.plurals.archive_overdue_message, count, count)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
