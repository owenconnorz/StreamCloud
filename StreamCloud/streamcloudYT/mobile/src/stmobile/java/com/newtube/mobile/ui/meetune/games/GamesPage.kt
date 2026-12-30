package com.newtube.mobile.ui.streamcloudmusic.games

import kotlin.jvm.JvmName
import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.ColorUtils
import com.google.android.material.color.MaterialColors
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont

private data class GameChoice(
    val name: Int,
    val subtitle: Int,
    val instructions: Int,
    val icon: Int,
    val create: (Context) -> GameView,
)

/** Compose game picker and pause/result surfaces around the existing Canvas game boards. */
class GamesPage @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ComposeView(context, attrs) {
    private val surface = MaterialColors.getColor(this, R.attr.colorSurface)
    private val ink = MaterialColors.getColor(this, R.attr.colorOnSurface)
    @get:JvmName("getComposeAccent")
    @set:JvmName("setComposeAccent")
    private var accent by mutableIntStateOf(ink)
    private var activeGame by mutableStateOf<GameView?>(null)
    private var titleRes by mutableIntStateOf(R.string.streamcloud_music_games)
    private var instructionsRes by mutableIntStateOf(0)
    private var gameRevision by mutableIntStateOf(0)
    private var onSelectionChanged: Runnable? = null
    private var onBack: Runnable? = null

    private val field = FrameLayout(context).apply {
        id = R.id.game_field
        clipChildren = false
        clipToPadding = false
    }

    private val choices = listOf(
        GameChoice(R.string.streamcloud_music_game_2048, R.string.streamcloud_music_2048_sub, R.string.streamcloud_music_2048_hint, R.drawable.ic_game_merge) { MergeView(it) },
        GameChoice(R.string.streamcloud_music_game_flappy, R.string.streamcloud_music_flappy_sub, R.string.streamcloud_music_flappy_hint, R.drawable.ic_game_flappy) { FlappyView(it) },
        GameChoice(R.string.streamcloud_music_game_snake, R.string.streamcloud_music_snake_sub, R.string.streamcloud_music_snake_hint, R.drawable.ic_game_snake) { SnakeView(it) },
        GameChoice(R.string.streamcloud_music_game_runner, R.string.streamcloud_music_runner_sub, R.string.streamcloud_music_runner_hint, R.drawable.ic_game_runner) { RunnerView(it) },
        GameChoice(R.string.streamcloud_music_game_blocks, R.string.streamcloud_music_blocks_sub, R.string.streamcloud_music_blocks_hint, R.drawable.ic_game_blocks) { BlocksView(it) },
        GameChoice(R.string.streamcloud_music_game_bricks, R.string.streamcloud_music_bricks_sub, R.string.streamcloud_music_bricks_hint, R.drawable.ic_game_bricks) { BricksView(it) },
        GameChoice(R.string.streamcloud_music_game_mines, R.string.streamcloud_music_mines_sub, R.string.streamcloud_music_mines_hint, R.drawable.ic_game_mines) { MinesView(it) },
        GameChoice(R.string.streamcloud_music_game_pairs, R.string.streamcloud_music_pairs_sub, R.string.streamcloud_music_pairs_hint, R.drawable.ic_game_pairs) { PairsView(it) },
    )

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            val game = activeGame
            val version = gameRevision
            val score = remember(game, version) { game?.score ?: 0 }
            val best = remember(game, version) { game?.best() ?: 0 }
            val paused = game?.paused == true
            val ended = game?.over == true
            val title = stringResource(titleRes)
            val instructions = if (instructionsRes == 0) "" else stringResource(instructionsRes)
            GamesPageContent(
                choices = choices,
                title = title,
                instructions = instructions,
                game = game,
                score = score,
                best = best,
                paused = paused,
                ended = ended,
                accent = accent,
                surface = surface,
                ink = ink,
                onBack = { onBack?.run() },
                onSelect = ::startGame,
                onPause = { game?.pause() },
                onResume = { game?.resumeRound() },
                onRestart = { game?.restart() },
                field = field,
            )
        }
    }

    fun setOnSelectionChanged(listener: Runnable) {
        onSelectionChanged = listener
    }

    fun setOnBack(listener: Runnable) {
        onBack = listener
    }

    fun setAccent(color: Int) {
        var adjusted = color
        while (ColorUtils.calculateContrast(adjusted, surface) < 3 && adjusted != ink) {
            adjusted = GameView.blend(adjusted, ink, 0.2f)
        }
        accent = adjusted
        activeGame?.let {
            it.accent = adjusted
            it.invalidate()
        }
        gameRevision++
    }

    fun hasGame(): Boolean = activeGame != null

    fun gameFieldView(): View = field

    fun pauseGame() {
        activeGame?.pause()
    }

    fun closeGame() {
        val game = activeGame ?: return
        game.pause()
        field.removeView(game)
        activeGame = null
        titleRes = R.string.streamcloud_music_games
        instructionsRes = 0
        gameRevision++
        onSelectionChanged?.run()
    }

    private fun startGame(choice: GameChoice) {
        if (activeGame != null) return
        val game = choice.create(context)
        game.accent = accent
        game.contentDescription = context.getString(choice.instructions)
        titleRes = choice.name
        instructionsRes = choice.instructions
        activeGame = game
        field.addView(game, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        ))
        game.start { updateRound() }
        onSelectionChanged?.run()
    }

    private fun updateRound() {
        activeGame?.let { game ->
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                val blur = 14 * resources.displayMetrics.density
                game.setRenderEffect(
                    if (game.paused || game.over) {
                        android.graphics.RenderEffect.createBlurEffect(
                            blur,
                            blur,
                            android.graphics.Shader.TileMode.CLAMP,
                        )
                    } else {
                        null
                    },
                )
            }
        }
        gameRevision++
    }
}

@Composable
private fun GamesPageContent(
    choices: List<GameChoice>,
    title: String,
    instructions: String,
    game: GameView?,
    score: Int,
    best: Int,
    paused: Boolean,
    ended: Boolean,
    accent: Int,
    surface: Int,
    ink: Int,
    onBack: () -> Unit,
    onSelect: (GameChoice) -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRestart: () -> Unit,
    field: FrameLayout,
) {
    val context = LocalContext.current
    val font = remember(context) { FontFamily(AppFont.medium(context)) }
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .offset(x = (-8).dp)
                    .size(40.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_right),
                    contentDescription = stringResource(
                        if (game == null) R.string.streamcloud_music_games_return_song
                        else R.string.streamcloud_music_games_return_picker,
                    ),
                    tint = Color(ink),
                    modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = 180f },
                )
            }
            Text(
                text = title,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .padding(horizontal = 4.dp),
                color = Color(ink),
                fontSize = 20.sp,
                fontFamily = font,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Start,
            )
            if (game != null) {
                GameStat(R.string.streamcloud_music_games_score, score, ink)
                GameStat(R.string.streamcloud_music_games_best, best, ink)
                if (!ended) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .clickable(onClick = onPause),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_streamcloud_music_pause),
                            contentDescription = stringResource(R.string.streamcloud_music_games_pause),
                            tint = Color(ink),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        if (game != null) {
            Text(
                text = instructions,
                modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 6.dp),
                color = Color(ink),
                fontSize = 13.sp,
            )
        }

        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            AndroidView(
                factory = { field },
                modifier = Modifier.fillMaxSize().alpha(if (game == null) 0f else 1f),
            )
            if (game == null) {
                GamePicker(choices, accent, ink, onSelect)
            } else if (ended) {
                GameResultOverlay(game, paused, score, best, accent, surface, ink, onResume, onRestart)
            }
        }
    }
}

@Composable
private fun GamePicker(
    choices: List<GameChoice>,
    accent: Int,
    ink: Int,
    onSelect: (GameChoice) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        choices.chunked(2).forEach { rowChoices ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                rowChoices.forEach { choice ->
                    GameTile(choice, accent, ink, Modifier.weight(1f)) { onSelect(choice) }
                }
                if (rowChoices.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun GameTile(
    choice: GameChoice,
    accent: Int,
    ink: Int,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val font = remember(context) { FontFamily(AppFont.medium(context)) }
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .heightIn(min = 98.dp)
            .clip(shape)
            .background(Color(GameView.tint(ink, 0.10f)), shape)
            .clickable(onClick = onClick)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(GameView.tint(accent, 0.18f))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(choice.icon),
                contentDescription = stringResource(choice.instructions),
                tint = Color(accent),
                modifier = Modifier.size(22.dp),
            )
        }
        Text(
            text = stringResource(choice.name),
            modifier = Modifier.padding(top = 4.dp),
            color = Color(ink),
            fontSize = 15.sp,
            fontFamily = font,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = stringResource(choice.subtitle),
            color = Color(ink).copy(alpha = 0.78f),
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

@Composable
private fun GameStat(label: Int, value: Int, ink: Int) {
    Column(
        modifier = Modifier.widthIn(min = 52.dp).padding(horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(label),
            color = Color(ink).copy(alpha = 0.7f),
            fontSize = 11.sp,
            textAlign = TextAlign.Center,
        )
        Text(text = value.toString(), color = Color(ink), fontSize = 16.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun GameResultOverlay(
    game: GameView,
    paused: Boolean,
    score: Int,
    best: Int,
    accent: Int,
    surface: Int,
    ink: Int,
    onResume: () -> Unit,
    onRestart: () -> Unit,
) {
    val context = LocalContext.current
    val font = remember(context) { FontFamily(AppFont.medium(context)) }
    val shape = RoundedCornerShape(24.dp)
    val overlayColor = Color(ColorUtils.setAlphaComponent(GameView.blend(surface, accent, 0.3f), 110))
    val cardColor = Color(ColorUtils.setAlphaComponent(GameView.blend(surface, accent, 0.22f), 175))
    val onAccent = if (ColorUtils.calculateContrast(0xFFFFFFFF.toInt(), accent) >= 3) Color.White else Color.Black
    val result = when {
        paused -> R.string.streamcloud_music_games_paused
        game.won -> R.string.streamcloud_music_games_won
        else -> R.string.streamcloud_music_games_over
    }
    val resultLine = stringResource(
        R.string.streamcloud_music_games_score,
    ) + " " + score + "  ·  " + stringResource(R.string.streamcloud_music_games_best) + " " + best
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(overlayColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 220.dp)
                .clip(shape)
                .background(cardColor, shape)
                .border(1.dp, Color(GameView.tint(ink, 0.18f)), shape)
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(result),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = Color(ink),
                fontSize = 26.sp,
                fontFamily = font,
                textAlign = TextAlign.Center,
            )
            Text(
                text = resultLine,
                modifier = Modifier.padding(top = 2.dp),
                color = Color(ink).copy(alpha = 0.7f),
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
            )
            Row(
                modifier = Modifier.padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (paused) {
                    GameActionPill(
                        text = stringResource(R.string.streamcloud_music_games_resume),
                        color = accent,
                        textColor = onAccent,
                        borderColor = null,
                        onClick = onResume,
                    )
                }
                GameActionPill(
                    text = stringResource(R.string.streamcloud_music_games_restart),
                    color = if (paused) GameView.tint(ink, 0.12f) else accent,
                    textColor = if (paused) Color(ink) else onAccent,
                    borderColor = if (paused) Color(GameView.tint(ink, 0.2f)) else null,
                    onClick = onRestart,
                )
            }
        }
    }
}

@Composable
private fun GameActionPill(
    text: String,
    color: Int,
    textColor: Color,
    borderColor: Color?,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(21.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(Color(color), shape)
            .then(if (borderColor != null) Modifier.border(1.dp, borderColor, shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, color = textColor, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}
