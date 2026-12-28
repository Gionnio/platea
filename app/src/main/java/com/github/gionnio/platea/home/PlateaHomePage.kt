package com.github.gionnio.platea.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewResponder
import androidx.compose.foundation.relocation.bringIntoViewResponder
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.github.gionnio.platea.R
import com.github.gionnio.platea.ui.components.ActionMenu
import com.github.gionnio.platea.ui.components.Ambient
import com.github.gionnio.platea.ui.components.MenuAction
import com.github.gionnio.platea.ui.components.Strip
import com.github.gionnio.platea.ui.components.StripCard
import com.github.gionnio.platea.ui.components.StripCardContent
import com.github.gionnio.platea.ui.components.StripSize
import com.github.gionnio.platea.ui.components.animatedPosition
import com.github.gionnio.platea.ui.components.currentMinute
import com.github.gionnio.platea.ui.components.endTime
import com.github.gionnio.platea.ui.components.stripKeys
import com.github.gionnio.platea.ui.nav.Destination
import com.github.gionnio.platea.ui.preferences.PreferenceScreenOption
import com.github.gionnio.platea.ui.theme.PlateaColors
import com.github.gionnio.platea.ui.theme.PlateaDimens
import com.github.gionnio.platea.ui.theme.PlateaType
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private val CardStart = PlateaDimens.SafeHorizontal
private val CardGap = 14.dp
private val ActiveCard = StripSize(width = 174.dp, wide = 464.dp, height = 261.dp)
private val RestPoster = StripSize(width = 110.dp, wide = 110.dp, height = 165.dp)
private val RestLandscape = StripSize(width = 172.dp, wide = 172.dp, height = 97.dp)
private val RowTitleHeight = 28.dp

/**
 * Platea home: rows of titles. The active row is always at the top and its selected title always at the left,
 * wide, with everything needed to choose; the other titles are narrow posters.
 * Remote: up from the first row reaches the top bar; Back returns to the start of the row, then to the first
 * row, then leaves the app.
 */
@Composable
fun PlateaHomePage(
    modifier: Modifier = Modifier,
    viewModel: PlateaHomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    LifecycleResumeEffect(Unit) {
        viewModel.load()
        viewModel.checkUpdate()
        onPauseOrDispose { viewModel.stopTheme() }
    }

    // Benchmark marker: home fully drawn once the rows are loaded
    androidx.activity.compose.ReportDrawnWhen { !state.loading }
    val rows = state.rows
    val cursor = viewModel.cursor
    val rowIndex = cursor.row.coerceIn(0, (rows.size - 1).coerceAtLeast(0))
    val row = rows.getOrNull(rowIndex)
    val column = row?.let(cursor::column) ?: 0
    val card = row?.cards?.getOrNull(column)
    val themePlaying by viewModel.themePlaying.collectAsState()

    var rowsFocused by remember { mutableStateOf(false) }
    val rowsFocus = remember { FocusRequester() }
    val topFocus = remember { FocusRequester() }
    LaunchedEffect(rows.isNotEmpty()) { if (rows.isNotEmpty()) runCatching { rowsFocus.requestFocus() } }
    // The theme plays only while its series is the selected featured title
    val theme = card?.theme?.takeIf { rowsFocused }
    LaunchedEffect(theme) { viewModel.playTheme(theme) }

    // Long press menu
    var menu by remember { mutableStateOf<CardUi?>(null) }
    BackHandler(enabled = rowsFocused && row != null && (column > 0 || rowIndex > 0)) {
        if (column > 0) row?.let { cursor.select(it, 0) } else cursor.row = 0
    }

    Box(modifier.fillMaxSize().stopBringIntoView().background(PlateaColors.Ground)) {
        Ambient(card?.wideUrl)
        if (rows.isEmpty()) {
            state.error?.let { com.github.gionnio.platea.ui.PlateaError(it) { viewModel.load() } }
                ?: if (state.loading) com.github.gionnio.platea.ui.PlateaLoading() else Unit
        } else {
            HomeRows(
                rows = rows,
                rowIndex = rowIndex,
                cursor = cursor,
                focused = rowsFocused,
                themePlaying = themePlaying,
                modifier =
                    Modifier
                        .padding(top = 67.dp)
                        .fillMaxSize()
                        .focusProperties { up = topFocus }
                        .focusRequester(rowsFocus)
                        .onFocusChanged { rowsFocused = it.isFocused }
                        .stripKeys(
                            onMove = { key ->
                                when (key) {
                                    Key.DirectionLeft -> cursor.moveColumn(rows, -1)
                                    Key.DirectionRight -> cursor.moveColumn(rows, 1)
                                    Key.DirectionDown -> cursor.moveRow(rows, 1)
                                    // From the first row the focus goes to the top bar
                                    else -> return@stripKeys cursor.moveRow(rows, -1)
                                }
                                true
                            },
                            onClick = { card?.let { viewModel.navigate(it.destination) } },
                            onLongClick = { if (card?.actions != null) menu = card },
                        ).focusable(),
            )
        }
        TopBar(
            libraries = state.libraries,
            userInitial = state.userInitial,
            onNavigate = viewModel::navigate,
            homeFocus = topFocus,
            onHome = {
                cursor.row = 0
                runCatching { rowsFocus.requestFocus() }
            },
        )
        if (state.error != null && rows.isNotEmpty()) UpdateNote(stringResource(R.string.platea_error_server), Modifier.align(Alignment.BottomEnd))
        UpdatePrompt(viewModel, Modifier.align(Alignment.BottomEnd))
        menu?.let { c ->
            CardMenu(
                card = c,
                onDismiss = { menu = null },
                onPick = { dest ->
                    menu = null
                    viewModel.navigate(dest)
                },
            )
        }
    }
}

/** The stack of rows: one position moves them all, the rows above the active one fade away. */
@Composable
private fun HomeRows(
    rows: List<RowUi>,
    rowIndex: Int,
    cursor: HomeCursor,
    focused: Boolean,
    themePlaying: Boolean,
    modifier: Modifier,
) {
    val position by animatedPosition(rowIndex)
    val base by remember { derivedStateOf { floor(position).toInt() } }
    val first = (minOf(base, rowIndex) - 1).coerceIn(0, rows.lastIndex)
    val last = (maxOf(base, rowIndex) + 2).coerceIn(first, rows.lastIndex)
    Layout(
        modifier = modifier,
        content = {
            for (i in first..last) {
                key(rows[i].key) {
                    HomeRow(
                        row = rows[i],
                        selected = cursor.column(rows[i]),
                        isActive = i == rowIndex,
                        focused = focused && i == rowIndex,
                        themePlaying = themePlaying,
                        active = { max(0f, 1f - abs(i - position)) },
                    )
                }
            }
        },
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(Constraints(maxWidth = constraints.maxWidth)) }
        val anchor = floor(position).toInt()
        val f = position - anchor
        layout(constraints.maxWidth, constraints.maxHeight) {
            var y = placeables.getOrNull(anchor - first)?.let { -f * it.height } ?: 0f
            for (n in (anchor - first).coerceAtLeast(0) until placeables.size) {
                val leaving = n == anchor - first
                placeables[n].placeWithLayer(0, y.roundToInt()) { alpha = if (leaving) (1f - f * 2f).coerceIn(0f, 1f) else 1f }
                y += placeables[n].height
            }
        }
    }
}

@Composable
private fun HomeRow(
    row: RowUi,
    selected: Int,
    isActive: Boolean,
    focused: Boolean,
    themePlaying: Boolean,
    active: () -> Float,
) {
    val rest = if (row.style == RowStyle.LANDSCAPE) RestLandscape else RestPoster
    val now = currentMinute()
    Column(
        // Room under the cards: more where the resting cards have a label
        Modifier.layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            val below = lerp((if (row.style == RowStyle.LANDSCAPE) 46.dp else 24.dp).toPx(), 18.dp.toPx(), active()).roundToInt()
            layout(placeable.width, placeable.height + below) { placeable.place(0, 0) }
        },
    ) {
        Text(
            row.title,
            style = PlateaType.RowTitle,
            color = PlateaColors.Text,
            modifier = Modifier.height(RowTitleHeight).padding(start = CardStart),
        )
        Strip(
            items = row.cards,
            selected = selected,
            itemKey = { it.id },
            size = ActiveCard,
            rest = rest,
            gap = CardGap,
            start = CardStart,
            active = active,
        ) { card, i, wideness ->
            Box {
                StripCard(
                    content = cardContent(row, card, now),
                    near = isActive && abs(i - selected) <= 1,
                    focused = focused && i == selected,
                    wideness = wideness,
                    wideWidth = ActiveCard.wide,
                    height = ActiveCard.height,
                    active = active,
                )
                if (isActive && i == selected && card.theme != null) Box(Modifier.align(Alignment.TopEnd).padding(16.dp)) { ThemeIcon(themePlaying) }
            }
        }
    }
}

@Composable
private fun cardContent(
    row: RowUi,
    card: CardUi,
    now: LocalTime,
): StripCardContent {
    val ends = card.minutes?.let { stringResource(R.string.ends_at, endTime(now, it)) }
    return StripCardContent(
        title = card.title,
        tallUrl = if (row.style == RowStyle.LANDSCAPE) null else card.imageUrl,
        wideUrl = card.wideUrl,
        logoUrl = card.logoUrl,
        kicker = card.kicker,
        headline = card.headline,
        meta = listOfNotNull(card.meta?.takeIf { it.isNotBlank() }, ends).joinToString(" · "),
        overview = card.overview,
        progress = card.progress,
        label = if (row.style == RowStyle.LANDSCAPE) card.subtitle.orEmpty() else null,
        action =
            when (card.ok) {
                CardOk.OPEN -> null
                CardOk.PLAY -> stringResource(R.string.platea_play)
                CardOk.RESUME -> stringResource(R.string.platea_resume)
            },
    )
}

@Composable
private fun CardMenu(
    card: CardUi,
    onDismiss: () -> Unit,
    onPick: (Destination) -> Unit,
) {
    val actions = card.actions ?: return
    val options =
        buildList {
            val play = if (actions.resumeLabel != null) actions.resume ?: card.destination else actions.startOver
            if (play != null) add(MenuAction(actions.resumeLabel ?: stringResource(R.string.platea_play), play = true) { onPick(play) })
            if (actions.resumeLabel != null && actions.startOver != null) add(MenuAction(stringResource(R.string.platea_start_over), play = true) { onPick(actions.startOver) })
            actions.episode?.let { add(MenuAction(stringResource(R.string.platea_go_to_episode)) { onPick(it) }) }
            add(MenuAction(actions.detailsLabel) { onPick(actions.details) })
        }
    // Episodes: just "S8:E7", the time left is already in the first choice
    ActionMenu(card.title, card.subtitle?.takeIf { it.startsWith("S") && it.contains(":E") }?.substringBefore(" · "), options, onDismiss)
}

/**
 * The home is a fixed screen: "bring into view" requests from focused buttons stop here instead of moving
 * the whole window. The rows list inside still scrolls to show the focused row.
 */
@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.stopBringIntoView(): Modifier =
    bringIntoViewResponder(
        object : BringIntoViewResponder {
            override fun calculateRectForParent(localRect: Rect): Rect = Rect.Zero

            override suspend fun bringChildIntoView(localRect: () -> Rect?) = Unit
        },
    )

// --- Top bar ---

/** A new release on the NAS: install it or postpone it; then the download and install progress. */
@Composable
private fun UpdatePrompt(
    viewModel: PlateaHomeViewModel,
    modifier: Modifier = Modifier,
) {
    val update by viewModel.updater.state.collectAsState()
    val installed = viewModel.updater.installedVersion
    when (val u = update) {
        is com.github.gionnio.platea.update.UpdateState.Available ->
            if (u.release.versionCode != viewModel.updater.dismissed) {
                ActionMenu(
                    title = stringResource(R.string.platea_update_available),
                    subtitle = stringResource(R.string.platea_update_available_version, u.release.versionName, installed),
                    actions =
                        listOf(
                            MenuAction(stringResource(R.string.platea_update_install)) { viewModel.installUpdate(u) },
                            MenuAction(stringResource(R.string.platea_update_later)) { viewModel.updater.postpone() },
                        ),
                    onDismiss = { viewModel.updater.postpone() },
                )
            }
        is com.github.gionnio.platea.update.UpdateState.Downloading ->
            UpdateNote(stringResource(R.string.platea_update_downloading, u.percent), modifier)
        is com.github.gionnio.platea.update.UpdateState.Installing ->
            UpdateNote(stringResource(R.string.platea_update_installing), modifier)
        is com.github.gionnio.platea.update.UpdateState.Failed -> {
            UpdateNote(stringResource(R.string.platea_update_failed, u.message), modifier)
            LaunchedEffect(u) {
                delay(8_000)
                viewModel.updater.clearFailed()
            }
        }
        else -> Unit
    }
}

@Composable
private fun UpdateNote(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text,
        style = PlateaType.CardSub,
        color = PlateaColors.Text,
        modifier =
            modifier
                .padding(end = PlateaDimens.SafeHorizontal, bottom = PlateaDimens.SafeTop)
                .clip(RoundedCornerShape(6.dp))
                .background(PlateaColors.Surface.copy(alpha = 0.92f))
                .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

@Composable
internal fun TopBar(
    libraries: List<NavLibrary>,
    userInitial: String,
    onNavigate: (Destination) -> Unit,
    modifier: Modifier = Modifier,
    /** Library page being shown (its pill is selected); null on the home. */
    selectedId: java.util.UUID? = null,
    onHome: () -> Unit = {},
    /** The search page is being shown: its icon is marked instead of a library. */
    searchSelected: Boolean = false,
    /** Reaches the Home pill from the page below. */
    homeFocus: FocusRequester? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .fillMaxWidth()
                .padding(start = PlateaDimens.SafeHorizontal, end = PlateaDimens.SafeHorizontal, top = PlateaDimens.SafeTop)
                .height(28.dp),
    ) {
        Image(
            painterResource(R.drawable.platea_mark),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(7.dp))
        Text("Platea", style = PlateaType.Brand, color = PlateaColors.Text)
        Spacer(Modifier.width(24.dp))
        NavPill(stringResource(R.string.platea_home), selected = selectedId == null && !searchSelected, modifier = if (homeFocus != null) Modifier.focusRequester(homeFocus) else Modifier, onClick = onHome)
        libraries.forEach { lib ->
            val id = (lib.destination as? Destination.MediaItem)?.itemId
            NavPill(lib.name, selected = id != null && id == selectedId) { if (id != selectedId) onNavigate(lib.destination) }
        }
        IconPill(Icons.Filled.Search, stringResource(R.string.platea_search), selected = searchSelected) { if (!searchSelected) onNavigate(Destination.Search()) }
        Spacer(Modifier.weight(1f))
        Clock()
        Spacer(Modifier.width(12.dp))
        // OK: settings. Long press: change user or server
        val session: PlateaSessionViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel()
        var sessionMenu by remember { mutableStateOf(false) }
        if (sessionMenu) {
            ActionMenu(
                title = session.userName.ifBlank { userInitial },
                subtitle = session.serverName,
                actions =
                    listOf(
                        MenuAction(stringResource(R.string.platea_switch_user)) {
                            sessionMenu = false
                            session.switchUser()
                        },
                        MenuAction(stringResource(R.string.platea_access_switch_server)) {
                            sessionMenu = false
                            session.switchServer()
                        },
                        MenuAction(stringResource(R.string.platea_settings)) {
                            sessionMenu = false
                            onNavigate(Destination.Settings(PreferenceScreenOption.BASIC))
                        },
                    ),
                onDismiss = { sessionMenu = false },
            )
        }
        Surface(
            onClick = { onNavigate(Destination.Settings(PreferenceScreenOption.BASIC)) },
            onLongClick = { sessionMenu = true },
            shape = ClickableSurfaceDefaults.shape(CircleShape),
            colors = ClickableSurfaceDefaults.colors(containerColor = PlateaColors.Avatar, focusedContainerColor = PlateaColors.Text),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
            modifier = Modifier.size(24.dp),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(userInitial, style = PlateaType.Nav)
            }
        }
    }
}

@Composable
private fun NavPill(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
        colors =
            ClickableSurfaceDefaults.colors(
                // Selected page: gold, never white (white means "cursor here")
                containerColor = Color.Transparent,
                contentColor = if (selected) PlateaColors.Gold else PlateaColors.TextSecondary,
                focusedContainerColor = PlateaColors.Text,
                focusedContentColor = PlateaColors.Ground,
            ),
        border =
            ClickableSurfaceDefaults.border(
                border = if (selected) Border(BorderStroke(1.dp, PlateaColors.Gold.copy(alpha = 0.7f)), shape = RoundedCornerShape(50)) else Border.None,
                focusedBorder = Border.None,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = modifier.padding(end = 4.dp),
    ) {
        Text(label, style = PlateaType.Nav, modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp))
    }
}

@Composable
private fun IconPill(
    icon: ImageVector,
    label: String,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = if (selected) PlateaColors.Gold else PlateaColors.TextSecondary,
                focusedContainerColor = PlateaColors.Text,
                focusedContentColor = PlateaColors.Ground,
            ),
        border =
            ClickableSurfaceDefaults.border(
                border = if (selected) Border(BorderStroke(1.dp, PlateaColors.Gold.copy(alpha = 0.7f)), shape = CircleShape) else Border.None,
                focusedBorder = Border.None,
            ),
        modifier = Modifier.padding(start = 4.dp).size(24.dp),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun Clock() {
    var now by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalTime.now()
            delay(((60 - now.second) * 1000L).coerceAtLeast(1000L))
        }
    }
    Text(now.format(DateTimeFormatter.ofPattern("HH:mm")), style = PlateaType.Nav, color = PlateaColors.TextSecondary)
}

@Composable
internal fun MetaLine(
    highlight: String?,
    meta: List<String>,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val parts = listOfNotNull(highlight) + meta
        parts.forEachIndexed { i, part ->
            if (i > 0) Text("  •  ", style = PlateaType.Meta, color = PlateaColors.Separator)
            Text(
                part,
                style = if (i == 0 && highlight != null) PlateaType.Meta.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) else PlateaType.Meta,
                color = if (i == 0 && highlight != null) PlateaColors.Text else PlateaColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun Badge(text: String) {
    Text(
        text,
        style = PlateaType.Badge,
        color = PlateaColors.Text,
        modifier =
            Modifier
                .border(BorderStroke(0.75.dp, PlateaColors.Border), RoundedCornerShape(3.dp))
                .padding(horizontal = 6.dp, vertical = 3.dp),
    )
}

@Composable
internal fun HeroButton(
    label: String,
    primary: Boolean,
    modifier: Modifier = Modifier,
    /** What it opened is on screen and has the cursor: gold instead of white. */
    open: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(PlateaDimens.ButtonRadius)),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = PlateaColors.Surface.copy(alpha = 0.6f),
                contentColor = if (open) PlateaColors.Gold else PlateaColors.Text,
                focusedContainerColor = if (open) PlateaColors.Surface else PlateaColors.Text,
                focusedContentColor = if (open) PlateaColors.Gold else PlateaColors.Ground,
            ),
        border =
            ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(1.dp, if (open) PlateaColors.Gold else PlateaColors.Border)),
                focusedBorder = if (open) Border(BorderStroke(1.dp, PlateaColors.Gold)) else Border(BorderStroke(2.dp, PlateaColors.Text.copy(alpha = 0.35f)), inset = (-2).dp),
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = PlateaDimens.FOCUS_SCALE),
        modifier = modifier.height(PlateaDimens.ButtonHeight),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxHeight().padding(horizontal = if (primary) 18.dp else 16.dp),
        ) {
            if (primary) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(label, style = PlateaType.Button)
        }
    }
}

/** Theme song indicator: just the equalizer, animated while the theme is audible. */
@Composable
internal fun ThemeIcon(playing: Boolean) {
    val transition = rememberInfiniteTransition(label = "equalizer")
    val bars = listOf(4f, 7f, 10f, 6f, 3f)
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(start = 10.dp).height(12.dp),
    ) {
        bars.forEachIndexed { i, rest ->
            val animated by transition.animateFloat(
                initialValue = 2.5f,
                targetValue = 12f,
                animationSpec = infiniteRepeatable(tween(durationMillis = 380 + i * 90, easing = LinearEasing), RepeatMode.Reverse),
                label = "bar$i",
            )
            Box(
                Modifier
                    .width(2.dp)
                    .height((if (playing) animated else rest).dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(if (playing) PlateaColors.Gold else PlateaColors.Gold.copy(alpha = 0.45f)),
            )
        }
    }
}

