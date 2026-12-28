package com.vincentb.fidely.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.vincentb.fidely.R
import com.vincentb.fidely.data.LoyaltyCard
import com.vincentb.fidely.logo.CardColors
import com.vincentb.fidely.logo.LogoColors
import com.vincentb.fidely.logo.LogoStore

/** Format d'une carte bancaire / de fidélité (85,6 × 54 mm). */
const val CARD_ASPECT_RATIO = 1.586f

/** Logo de la carte, ou les initiales de l'enseigne s'il n'y en a pas. À poser sur un fond clair. */
@Composable
fun LogoImage(card: LoyaltyCard, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val logoFile = card.logoFile
    if (logoFile != null) {
        AsyncImage(
            model = LogoStore.file(context, logoFile),
            contentDescription = card.name,
            contentScale = ContentScale.Fit,
            modifier = modifier
        )
    } else {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text(
                text = initialsOf(card.name),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Black,
                // Même couleur que la carte (sans logo, elle est tirée du nom) : l'ensemble reste cohérent.
                color = Color(CardColors.fallback(card.name))
            )
        }
    }
}

/** Copie le numéro de la carte dans le presse-papiers. */
fun copyCardCode(context: Context, code: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    clipboard.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.card_number), code))
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, R.string.number_copied, Toast.LENGTH_SHORT).show()
    }
}

fun initialsOf(name: String): String = name.split(' ', '-', '\'')
    .filter { it.isNotBlank() }
    .take(2)
    .joinToString("") { it.first().uppercase() }
    .ifEmpty { "?" }

/**
 * Couleur de marque d'une carte (ARGB) : couleur majoritaire du logo, sinon couleur tirée du nom.
 * null si l'option « Couleur du logo en fond » est désactivée.
 */
@Composable
fun rememberBrandColor(card: LoyaltyCard, enabled: Boolean): Int? {
    val context = LocalContext.current
    val color by produceState<Int?>(
        initialValue = if (enabled && card.logoFile == null) CardColors.fallback(card.name) else null,
        card.logoFile,
        card.name,
        enabled
    ) {
        val computed = if (!enabled) {
            null
        } else {
            card.logoFile?.let { LogoColors.dominant(context, it) } ?: CardColors.fallback(card.name)
        }
        value = computed
    }
    return color
}

/**
 * Carte au format « carte bancaire » : fond à la couleur de l'enseigne, logo sur une pastille blanche,
 * nom en bas. Même dessin sur l'accueil, dans l'aperçu du widget et (en version Glance) dans le widget.
 * Une carte temporaire se reconnaît à ses encoches de ticket ([ticket]) et peut afficher son solde ([info]).
 * [pinned] ajoute une petite épingle devant le nom, là où rien d'autre ne distingue les cartes épinglées.
 */
@Composable
fun WalletCard(
    name: String,
    brandColor: Int?,
    showName: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    ticket: Boolean = false,
    info: String? = null,
    pinned: Boolean = false,
    logo: @Composable (Modifier) -> Unit
) {
    val containerColor = brandColor?.let { Color(it) } ?: MaterialTheme.colorScheme.surfaceContainerHigh
    val contentColor = brandColor?.let { Color(CardColors.onColor(it)) } ?: MaterialTheme.colorScheme.onSurface
    val colors = CardDefaults.cardColors(containerColor = containerColor, contentColor = contentColor)
    val shape = when {
        compact -> RoundedCornerShape(10.dp)

        // Encoches à la jonction du logo et du nom, ou à mi-hauteur sans nom.
        ticket -> TicketShape(24.dp, TicketShape.Notches.Sides(if (showName) 0.67f else 0.5f))

        else -> MaterialTheme.shapes.large
    }
    val inner = if (compact) 4.dp else 10.dp

    val content: @Composable () -> Unit = {
        Column(
            Modifier
                .fillMaxSize()
                .padding(inner)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(if (compact) 6.dp else 14.dp))
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                logo(
                    Modifier
                        .fillMaxSize()
                        .padding(if (compact) 4.dp else 8.dp)
                )
            }
            if (showName) {
                Spacer(Modifier.height(if (compact) 2.dp else 6.dp))
                Row(Modifier.padding(horizontal = 2.dp)) {
                    if (pinned) PinnedMark(Modifier.align(Alignment.CenterVertically))
                    Text(
                        text = name,
                        style = if (compact) {
                            MaterialTheme.typography.labelSmall
                        } else {
                            MaterialTheme.typography.titleSmall
                        },
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .alignByBaseline()
                    )
                    if (info != null) {
                        Text(
                            text = info,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            modifier = Modifier
                                .padding(start = 6.dp)
                                .alignByBaseline()
                        )
                    }
                }
            }
        }
    }

    val cardModifier = modifier
        .fillMaxWidth()
        .aspectRatio(CARD_ASPECT_RATIO)
    if (onClick != null) {
        // Card(onClick) ne gère pas l'appui long : le clic est posé sur le modifier, découpé à la forme de la carte.
        val clickable = Modifier
            .clip(shape)
            .combinedClickable(onLongClickLabel = onLongClickLabel, onLongClick = onLongClick, onClick = onClick)
        Card(shape = shape, colors = colors, modifier = cardModifier.then(clickable)) { content() }
    } else {
        Card(shape = shape, colors = colors, modifier = cardModifier) { content() }
    }
}

/** Épingle pleine si la carte est épinglée, en contour sinon. */
@DrawableRes
fun pinIcon(pinned: Boolean): Int = if (pinned) R.drawable.ic_pin_filled else R.drawable.ic_pin

/** Petite épingle placée devant le nom d'une carte épinglée. */
@Composable
fun PinnedMark(modifier: Modifier = Modifier) {
    Icon(
        painterResource(R.drawable.ic_pin_filled),
        contentDescription = stringResource(R.string.pinned),
        modifier = modifier
            .padding(end = 4.dp)
            .size(14.dp)
    )
}

/** Police du nom « Fidely » (Space Grotesk Bold, licence OFL). */
val SpaceGrotesk = FontFamily(Font(R.font.space_grotesk_bold, FontWeight.Bold))

/** Logo Fidely suivi du nom en Space Grotesk, comme dans l'identité visuelle. */
@Composable
fun FidelyBrand(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Image(
            painter = painterResource(R.drawable.ic_fidely_logo),
            contentDescription = null,
            modifier = Modifier.size(36.dp)
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = stringResource(R.string.app_name),
            fontFamily = SpaceGrotesk,
            fontWeight = FontWeight.Bold,
            fontSize = 28.sp,
            // -2,64 px pour 88 px dans le SVG d'origine, soit -0,03 em.
            letterSpacing = (-0.03).em,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * Curseur piloté par une valeur externe, basé sur [SliderState] (Material3 1.5+).
 * La position suit [value] : si l'appelant arrondit ou ignore une valeur, le curseur reste aligné.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ValueSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    colors: SliderColors = SliderDefaults.colors(),
    track: (@Composable (SliderState) -> Unit)? = null
) {
    val state = remember(steps, valueRange) { SliderState(value, steps, valueRange) }
    LaunchedEffect(value) { state.value = value }
    if (track != null) {
        Slider(
            state = state,
            onValueChange = onValueChange,
            modifier = modifier,
            colors = colors,
            track = track
        )
    } else {
        Slider(state = state, onValueChange = onValueChange, modifier = modifier, colors = colors)
    }
}
