package com.vincentb.fidely.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.GridCells
import androidx.glance.appwidget.lazy.LazyVerticalGrid
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.vincentb.fidely.CardsApp
import com.vincentb.fidely.MainActivity
import com.vincentb.fidely.R
import com.vincentb.fidely.data.AppDatabase
import com.vincentb.fidely.data.LoyaltyCard
import com.vincentb.fidely.data.comparatorFor
import com.vincentb.fidely.data.numberedNames
import com.vincentb.fidely.logo.CardColors
import com.vincentb.fidely.logo.LogoColors
import com.vincentb.fidely.logo.LogoStore
import com.vincentb.fidely.settings.AppSettings
import com.vincentb.fidely.settings.WIDGET_MAX_COLUMNS
import com.vincentb.fidely.settings.WIDGET_MIN_COLUMNS
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Taille max (px) des miniatures : le widget transite par RemoteViews, dont la mémoire est limitée. */
private const val THUMBNAIL_PX = 160

/** Format carte bancaire, identique aux tuiles de l'application. */
private const val CARD_RATIO = 1.586f

/** Couleur d'une carte quand l'option « couleur du logo » est désactivée. */
internal val NEUTRAL_CARD = Color(0xFFE6E6EA)

internal val WIDGET_PADDING = 6.dp
internal val TILE_GAP = 3.dp

private val CardIdKey = ActionParameters.Key<Long>(MainActivity.EXTRA_CARD_ID)

/**
 * [brandColor] : couleur de la carte (ARGB) ; null = option « couleur du logo » désactivée (carte grise).
 *
 * [label] : nom affiché, numéroté si plusieurs cartes portent le même ; [name] sert aux initiales et à la couleur.
 */
internal data class WidgetTile(
    val id: Long,
    val name: String,
    val label: String,
    val logo: Bitmap?,
    val brandColor: Int?
)

/** Apparence du widget, tirée des paramètres (modifiables via l'écran de configuration du widget). */
internal data class WidgetStyle(val background: Color, val columns: Int, val showNames: Boolean, val textColor: Color)

/** Widget des cartes de fidélité : une mosaïque. Les cartes temporaires ont le leur, [TemporaryWidget]. */
class LoyaltyWidget : GlanceAppWidget() {

    // Taille exacte : les cartes sont dimensionnées d'après la largeur réelle du widget.
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repository = (context.applicationContext as CardsApp).settings
        val dao = AppDatabase.get(context).cardDao()
        val emptyText = context.getString(R.string.widget_empty)
        // Premier affichage prêt avant la composition, pour éviter un widget vide.
        val firstSettings = repository.settings.value
        val firstCards = withContext(Dispatchers.IO) { dao.getLoyaltyCards() }
        val firstTiles = loadTiles(context, firstCards, firstSettings)

        provideContent {
            // Réglages et cartes sont observés : tant que la session du widget est active, Glance
            // ne rappelle pas provideGlance ; lire les valeurs ici garde l'affichage à jour.
            val settings by repository.settings.collectAsState()
            val cardsFlow = remember { dao.observeLoyaltyCards() }
            val cards by cardsFlow.collectAsState(initial = firstCards)
            val tiles by produceState(
                initialValue = firstTiles,
                cards,
                settings.widgetSort,
                settings.widgetMaxCards,
                settings.logoBackground
            ) {
                value = loadTiles(context, cards, settings)
            }
            WidgetContent(tiles, styleOf(settings), emptyText)
        }
    }
}

private suspend fun loadTiles(context: Context, cards: List<LoyaltyCard>, settings: AppSettings): List<WidgetTile> =
    withContext(Dispatchers.IO) {
        val names = cards.numberedNames()
        cards
            .sortedWith(comparatorFor(settings.widgetSort))
            .let { if (settings.widgetMaxCards > 0) it.take(settings.widgetMaxCards) else it }
            .map { widgetTile(context, it, names[it.id] ?: it.name, settings) }
    }

/** Lit le logo et la couleur d'une carte ; à appeler hors du thread principal. */
internal fun widgetTile(context: Context, card: LoyaltyCard, label: String, settings: AppSettings): WidgetTile {
    val file = card.logoFile
    val logo = file?.let { LogoStore.loadThumbnail(context, it, THUMBNAIL_PX) }
    return WidgetTile(
        id = card.id,
        name = card.name,
        label = label,
        logo = logo,
        brandColor = when {
            !settings.logoBackground -> null
            file != null && logo != null -> LogoColors.dominant(file, logo) ?: CardColors.fallback(card.name)
            else -> CardColors.fallback(card.name)
        }
    )
}

internal fun styleOf(settings: AppSettings) = WidgetStyle(
    background = Color(settings.widgetColor).copy(alpha = settings.widgetOpacity.coerceIn(0f, 1f)),
    columns = settings.widgetColumns.coerceIn(WIDGET_MIN_COLUMNS, WIDGET_MAX_COLUMNS),
    showNames = settings.widgetShowNames,
    // Texte lisible sur le fond choisi (fond transparent : on suppose un fond d'écran sombre).
    textColor = if (settings.widgetOpacity > 0.4f && LogoColors.isLight(settings.widgetColor)) {
        Color.Black
    } else {
        Color.White
    }
)

@Composable
private fun WidgetContent(tiles: List<WidgetTile>, style: WidgetStyle, emptyText: String) {
    val context = LocalContext.current
    val size = LocalSize.current
    // Largeur d'une carte = largeur utile / colonnes ; hauteur au format carte bancaire.
    val tileWidth: Dp = (size.width - WIDGET_PADDING * 2) / style.columns
    val tileHeight: Dp = (tileWidth - TILE_GAP * 2) / CARD_RATIO + TILE_GAP * 2

    WidgetFrame(style, emptyText.takeIf { tiles.isEmpty() }) {
        LazyVerticalGrid(
            gridCells = GridCells.Fixed(style.columns),
            modifier = GlanceModifier.fillMaxSize()
        ) {
            items(tiles, itemId = { it.id }) { tile ->
                TileContent(tile, style, tileHeight, tileWidth, context)
            }
        }
    }
}

/** Fond commun aux deux widgets ; [emptyText] remplace le contenu quand il n'y a aucune carte. */
@Composable
internal fun WidgetFrame(style: WidgetStyle, emptyText: String?, content: @Composable () -> Unit) {
    val context = LocalContext.current
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ColorProvider(style.background))
            .cornerRadius(24.dp)
            .padding(WIDGET_PADDING)
    ) {
        if (emptyText == null) {
            content()
        } else {
            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .clickable(actionStartActivity(Intent(context, MainActivity::class.java))),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = emptyText,
                    style = TextStyle(
                        color = ColorProvider(style.textColor),
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    ),
                    modifier = GlanceModifier.padding(12.dp)
                )
            }
        }
    }
}

/** Ouvre la carte [cardId] dans l'application. */
internal fun openCardAction(context: Context, cardId: Long): Action {
    // L'identifiant de la carte est transmis à l'activité en extra de l'Intent.
    // CLEAR_TOP + SINGLE_TOP : si l'application est restée en arrière-plan, l'Intent est remis à
    // l'activité existante (onNewIntent)
    val intent = Intent(context, MainActivity::class.java)
        .putExtra(MainActivity.EXTRA_CARD_ID, cardId)
        .addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        )
    return actionStartActivity(intent, actionParametersOf(CardIdKey to cardId))
}

/** Logo sur sa pastille blanche, ou initiales à défaut. */
@Composable
internal fun LogoPatch(tile: WidgetTile, small: Boolean, modifier: GlanceModifier) {
    Box(
        modifier = modifier
            .background(ColorProvider(Color.White))
            .cornerRadius(if (small) 5.dp else 8.dp)
            .padding(if (small) 2.dp else 4.dp),
        contentAlignment = Alignment.Center
    ) {
        if (tile.logo != null) {
            Image(
                provider = ImageProvider(tile.logo),
                contentDescription = tile.label,
                contentScale = ContentScale.Fit,
                modifier = GlanceModifier.fillMaxSize()
            )
        } else {
            Text(
                text = initials(tile.name),
                style = TextStyle(
                    color = ColorProvider(Color(CardColors.fallback(tile.name))),
                    fontSize = if (small) 13.sp else 18.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            )
        }
    }
}

/** Même dessin que [com.vincentb.fidely.ui.WalletCard] : carte colorée, logo sur pastille blanche, nom en bas. */
@Composable
private fun TileContent(tile: WidgetTile, style: WidgetStyle, height: Dp, width: Dp, context: Context) {
    val cardColor = tile.brandColor?.let { Color(it) } ?: NEUTRAL_CARD
    val onCard = tile.brandColor?.let { Color(CardColors.onColor(it)) } ?: Color(0xFF1C1B1F)
    // Plus la carte est petite, plus le texte et les marges le sont.
    val small = width < 80.dp
    val inner = if (small) 3.dp else 5.dp

    Box(modifier = GlanceModifier.fillMaxWidth().height(height).padding(TILE_GAP)) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(ColorProvider(cardColor))
                .cornerRadius(if (small) 8.dp else 12.dp)
                .padding(inner)
                .clickable(openCardAction(context, tile.id))
        ) {
            LogoPatch(tile, small, GlanceModifier.defaultWeight().fillMaxWidth())
            if (style.showNames) {
                Text(
                    text = tile.label,
                    maxLines = 1,
                    style = TextStyle(
                        color = ColorProvider(onCard),
                        fontSize = if (small) 9.sp else 11.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    modifier = GlanceModifier.padding(start = 2.dp, top = 2.dp)
                )
            }
        }
    }
}

internal fun initials(name: String): String = name.split(' ', '-', '\'')
    .filter { it.isNotBlank() }
    .take(2)
    .joinToString("") { it.first().uppercase() }
    .ifEmpty { "?" }
