package com.vincentb.fidely.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vincentb.fidely.R
import com.vincentb.fidely.data.BY_EXPIRY
import com.vincentb.fidely.data.LoyaltyCard

/** Choix des cartes dont les billets rejoignent [card] ; celles de la même enseigne sont déjà cochées. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupCardsSheet(
    card: LoyaltyCard,
    candidates: List<LoyaltyCard>,
    names: Map<Long, String>,
    onGroup: (Set<Long>) -> Unit,
    onDismiss: () -> Unit
) {
    val resources = LocalResources.current
    val (same, others) = remember(card.id, candidates) {
        candidates.sortedWith(BY_EXPIRY)
            .partition { it.name.trim().equals(card.name.trim(), ignoreCase = true) }
    }
    var selected by remember(card.id) { mutableStateOf(same.map { it.id }.toSet()) }
    val toggle = { id: Long -> selected = if (id in selected) selected - id else selected + id }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
            Text(
                stringResource(R.string.group_title, names[card.id] ?: card.name),
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                stringResource(card.type.ticketWords.groupMessage),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)
            )
            // La liste défile, les boutons restent visibles.
            LazyColumn(Modifier.weight(1f, fill = false)) {
                section(R.string.group_same_store, same, names, selected, toggle)
                section(R.string.section_others, others, names, selected, toggle)
            }
            val buttonModifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 16.dp)) {
                Button(
                    onClick = { onGroup(selected) },
                    enabled = selected.isNotEmpty(),
                    modifier = buttonModifier
                ) {
                    val count = selected.size + 1
                    Text(
                        if (selected.isEmpty()) {
                            stringResource(R.string.group_choose)
                        } else {
                            resources.getQuantityString(R.plurals.group_action, count, count)
                        }
                    )
                }
                OutlinedButton(onClick = onDismiss, modifier = buttonModifier) {
                    Text(stringResource(R.string.cancel))
                }
            }
        }
    }
}

private fun LazyListScope.section(
    title: Int,
    cards: List<LoyaltyCard>,
    names: Map<Long, String>,
    selected: Set<Long>,
    onToggle: (Long) -> Unit
) {
    if (cards.isEmpty()) return
    item(key = title) {
        Text(
            stringResource(title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
        )
    }
    items(cards, key = { it.id }) { card ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(card.id in selected, role = Role.Checkbox) { onToggle(card.id) }
                .padding(vertical = 8.dp)
        ) {
            LogoImage(
                card,
                Modifier
                    .size(68.dp, 52.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White)
                    .padding(6.dp)
            )
            Column(Modifier.weight(1f)) {
                Text(
                    names[card.id] ?: card.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val resources = LocalResources.current
                val locale = LocalConfiguration.current.locales[0]
                Text(
                    listOfNotNull(
                        balanceText(card, resources, locale) ?: typeLabel(card),
                        expiryText(resources, locale, card)
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Checkbox(checked = card.id in selected, onCheckedChange = null)
        }
    }
}
