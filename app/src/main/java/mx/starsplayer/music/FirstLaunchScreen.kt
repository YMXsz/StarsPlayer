package mx.starsplayer.music

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Icon
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.LocalGlassVerticalHdrOnly
import io.github.neoruaa.glasmio.glass.applyGlassDragScale
import io.github.neoruaa.glasmio.ui.rememberGlasmioSurfaceTouch
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import mx.starsplayer.music.ui.theme.StarsGlass
import mx.starsplayer.music.ui.theme.StarsPlayerTheme
import io.github.neoruaa.glasmio.glass.render.backdrops.LayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.ui.GlasmioSwitch

private val WelcomeBackground = Color(0xFFFCFCFC)
private val WelcomeIconShape = RoundedCornerShape(19.5.dp)
private val WelcomeTitle = Color(0xFF121214)
private val WelcomeBody = Color(0xFF69696F)
private val WelcomeBlue = Color(0xFF1766D6)
private val WelcomeArrival = CubicBezierEasing(0.18f, 0.8f, 0.24f, 1f)

@Composable
internal fun FirstLaunchScreen(
    backdrop: LayerBackdrop,
    initialSyncEnabled: Boolean,
    permissionGranted: Boolean,
    onRequestPermission: () -> Unit,
    onFinish: (enableSync: Boolean) -> Unit,
    onClose: () -> Unit,
    isRequesting: Boolean,
    leaving: Boolean = false,
    needsSettings: Boolean,
    wasDenied: Boolean,
    scrollState: ScrollState = rememberScrollState(),
) {
    StarsPlayerTheme(darkTheme = false, usePageGlassPalette = true) {
        FirstLaunchFlow(
            backdrop, initialSyncEnabled, permissionGranted, onRequestPermission, onFinish, onClose,
            isRequesting, leaving, needsSettings, wasDenied, scrollState,
        )
    }
}

@Composable
internal fun FirstLaunchFlow(
    backdrop: LayerBackdrop,
    initialSyncEnabled: Boolean,
    permissionGranted: Boolean,
    onRequestPermission: () -> Unit,
    onFinish: (Boolean) -> Unit,
    onClose: () -> Unit,
    isRequesting: Boolean,
    leaving: Boolean = false,
    needsSettings: Boolean,
    wasDenied: Boolean,
    scrollState: ScrollState = rememberScrollState(),
) {
    var syncStep by rememberSaveable { mutableStateOf(false) }
    var permissionStepAccepted by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(permissionStepAccepted, permissionGranted) {
        if (permissionStepAccepted && permissionGranted) syncStep = true
        else if (!permissionGranted && syncStep) syncStep = false
    }
    var enableSync by rememberSaveable { mutableStateOf(initialSyncEnabled) }
    var detailsOpen by rememberSaveable { mutableStateOf(false) }
    val detailsTitle = stringResource(R.string.welcome_details_title)

    fun back() {
        permissionStepAccepted = false
        syncStep = false
    }
    BackHandler(enabled = syncStep || leaving) { if (!leaving) back() }
    val transition = updateTransition(syncStep, label = "Linked welcome pages")
    val progress by transition.animateFloat(transitionSpec = { tween(330, easing = WelcomeArrival) }) { if (it) 1f else 0f }
    val resting = transition.currentState == syncStep && !transition.isRunning
    val pageState = rememberSaveableStateHolder()
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.matchParentSize().layerBackdrop(backdrop, reuseContent = true)
            .trackBackdropPosition(backdrop)) {
            BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
                val width = constraints.maxWidth.toFloat()
                if (!syncStep || !transition.currentState) {
                    Box(Modifier.fillMaxSize().graphicsLayer { translationX = -width * progress }
                        .then(if (syncStep) Modifier.clearAndSetSemantics {} else Modifier)) {
                        pageState.SaveableStateProvider("access") {
                            FirstLaunchPage(
                                onContinue = {
                                    permissionStepAccepted = true
                                    if (!permissionGranted) onRequestPermission()
                                },
                                onClose = onClose, onDetails = { detailsOpen = true },
                                isRequesting = isRequesting, needsSettings = needsSettings, wasDenied = wasDenied,
                                scrollState = scrollState, interactive = resting && !leaving,
                            )
                        }
                    }
                }
                if (syncStep || transition.currentState) {
                    Box(Modifier.fillMaxSize().graphicsLayer { translationX = width * (1f - progress) }
                        .then(if (!syncStep || leaving) Modifier.clearAndSetSemantics {} else Modifier)) {
                        pageState.SaveableStateProvider("sync") {
                            WelcomeLibrarySyncPage(
                                backdrop, enableSync, { enableSync = it }, onBack = ::back,
                                onContinue = { if (permissionGranted && !leaving) onFinish(enableSync) },
                                enabled = resting && !leaving && permissionGranted,
                            )
                        }
                    }
                }
            }
        }
        PlayerInfoGlassOverlay(
            visible = detailsOpen, backdrop = backdrop, title = detailsTitle,
            darkTheme = false, onDismiss = { detailsOpen = false },
        ) {
            Text(detailsTitle, Modifier.fillMaxWidth().semantics { heading() },
                color = WelcomeTitle, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(7.dp))
            Text(stringResource(R.string.welcome_details_body), color = WelcomeBody, fontSize = 13.sp, lineHeight = 19.sp)
            Spacer(Modifier.height(16.dp))
            WelcomeGlassButton(R.string.welcome_done, Modifier.fillMaxWidth(), detailsOpen, primary = true) {
                detailsOpen = false
            }
        }
    }
}

@Composable
internal fun FirstLaunchPage(
    onContinue: () -> Unit,
    onClose: () -> Unit,
    onDetails: () -> Unit = {},
    isRequesting: Boolean = false,
    needsSettings: Boolean = false,
    wasDenied: Boolean = false,
    scrollState: ScrollState = rememberScrollState(),
    interactive: Boolean = true,
) {
    var appeared by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!appeared) {
            withFrameNanos { }
            appeared = true
        }
    }
    val opacity by animateFloatAsState(
        if (appeared) 1f else 0f, tween(230, easing = WelcomeArrival), label = "Welcome fade",
    )
    val travel by animateFloatAsState(
        if (appeared) 0f else 1f, tween(330, easing = WelcomeArrival), label = "Welcome rise",
    )
    BoxWithConstraints(Modifier.fillMaxSize().background(WelcomeBackground).safeDrawingPadding()) {
        val margin = (maxWidth * 0.085f).coerceIn(22.dp, 34.dp)
        val topSpace = (maxHeight * 0.135f).coerceIn(16.dp, 116.dp)
        val iconGap = if (maxHeight < 530.dp) 22.dp else 36.dp
        Column(
            modifier = Modifier.align(Alignment.TopCenter).widthIn(max = 530.dp).fillMaxSize()
                .padding(start = margin, end = margin, bottom = 14.dp),
        ) {
            StarsScrollableBody(Modifier.weight(1f)) {
            Column(
                modifier = Modifier.fillMaxSize()
                    .graphicsLayer {
                        alpha = opacity
                        translationY = 16.dp.toPx() * travel
                    }
                    .verticalScroll(scrollState)
                    .padding(top = topSpace, bottom = 12.dp),
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_welcome_music),
                    contentDescription = null,
                    modifier = Modifier.align(Alignment.CenterHorizontally).size(74.dp)
                        .testTag("welcome-app-icon")
                        .dropShadow(WelcomeIconShape) {
                            radius = 13.dp.toPx()
                            offset = Offset(0f, 5.dp.toPx())
                            color = Color(0xFF172C59)
                            alpha = .23f
                        },
                )
                Spacer(Modifier.height(iconGap))
                WelcomeNameCopy(
                    stringResource(R.string.welcome_title, stringResource(R.string.app_name)),
                    Modifier.semantics { heading() },
                    color = WelcomeTitle, fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 27.sp,
                )
                WelcomeNameCopy(stringResource(R.string.welcome_music_body, stringResource(R.string.app_name)), color = WelcomeBody, fontSize = 18.sp, lineHeight = 26.sp)
                Spacer(Modifier.height(16.dp))
                WelcomeNameCopy(stringResource(R.string.welcome_permission_body, stringResource(R.string.app_name)), color = WelcomeBody, fontSize = 18.sp, lineHeight = 26.sp)
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.testTag("welcome-details")
                        .clickable(
                            enabled = interactive && !isRequesting, role = Role.Button,
                            interactionSource = null, indication = null, onClick = onDetails,
                        ).padding(vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(19.dp).background(WelcomeBlue, CircleShape).clearAndSetSemantics {},
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("i", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, lineHeight = 16.sp)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.welcome_learn_more), color = WelcomeBlue, fontSize = 15.sp, lineHeight = 22.sp)
                }
            }
            }
            Column(
                Modifier.fillMaxWidth().graphicsLayer {
                    alpha = opacity
                    translationY = 26.dp.toPx() * travel
                },
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                if (wasDenied) Text(
                    stringResource(R.string.welcome_permission_denied),
                    color = WelcomeBody, fontSize = 14.sp, lineHeight = 19.sp,
                )
                WelcomeGlassButton(
                    if (needsSettings) R.string.welcome_open_settings else R.string.welcome_continue,
                    Modifier.fillMaxWidth().testTag("welcome-continue"),
                    appeared && interactive && !isRequesting, primary = true, onClick = onContinue,
                )
                WelcomeGlassButton(R.string.welcome_close, Modifier.fillMaxWidth().testTag("welcome-close"),
                    appeared && interactive && !isRequesting, onClick = onClose)
            }
        }
    }
}

@Composable
private fun WelcomeLibrarySyncPage(
    backdrop: Backdrop,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    onContinue: () -> Unit,
    enabled: Boolean,
) {
    val title = stringResource(R.string.library_settings_sync)
    val toggleLabel = stringResource(R.string.welcome_sync_toggle)
    val card = Color(0xFFF2F2F6)
    BoxWithConstraints(Modifier.fillMaxSize().background(WelcomeBackground).safeDrawingPadding()) {
        val margin = (maxWidth * 0.085f).coerceIn(22.dp, 34.dp)
        val topSpace = (maxHeight * 0.135f).coerceIn(16.dp, 116.dp)
        val iconGap = if (maxHeight < 530.dp) 22.dp else 36.dp
        Column(Modifier.align(Alignment.TopCenter).widthIn(max = 530.dp).fillMaxSize()
            .padding(start = margin, end = margin, bottom = 14.dp)) {
            StarsScrollableBody(Modifier.weight(1f)) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = topSpace, bottom = 12.dp)) {
                    Icon(painterResource(R.drawable.tab_library), null, tint = WelcomeBlue,
                        modifier = Modifier.align(Alignment.CenterHorizontally).size(74.dp))
                    Spacer(Modifier.height(iconGap))
                    Text(title, Modifier.semantics { heading() },
                        color = WelcomeTitle, fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 27.sp)
                    Spacer(Modifier.height(9.dp))
                    Text(stringResource(R.string.library_settings_sync_summary),
                        color = WelcomeBody, fontSize = 18.sp, lineHeight = 26.sp)
                    Spacer(Modifier.height(22.dp))
                    Row(
                        Modifier.fillMaxWidth().background(card, RoundedCornerShape(24.dp))
                            .heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(toggleLabel, Modifier.weight(1f), color = WelcomeTitle,
                            fontSize = 16.sp, fontWeight = FontWeight.Medium, lineHeight = 21.sp)
                        Spacer(Modifier.width(10.dp))
                        GlasmioSwitch(checked, onCheckedChange,
                            Modifier.testTag("welcome-sync-switch").semantics { contentDescription = toggleLabel },
                            enabled = enabled, backdrop = backdrop, localCardFill = card)
                    }
                }
            }
            WelcomeGlassButton(R.string.welcome_sync_continue, Modifier.fillMaxWidth().testTag("welcome-finish"),
                enabled, primary = true, onClick = onContinue)
            Spacer(Modifier.height(9.dp))
            WelcomeGlassButton(R.string.welcome_sync_back, Modifier.fillMaxWidth().testTag("welcome-sync-back"),
                enabled, onClick = onBack)
        }
    }
}

// The Latin font fallback renders the curly glyphs with proportional advances.
// Give Chinese quotation marks an ideographic cell without inserting real spaces.
@Composable
private fun WelcomeNameCopy(
    value: String,
    modifier: Modifier = Modifier,
    color: Color,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    fontWeight: FontWeight? = null,
) {
    if (LocalConfiguration.current.locales[0]?.language != "zh") {
        Text(value, modifier, color = color, fontSize = fontSize, lineHeight = lineHeight, fontWeight = fontWeight)
        return
    }
    val formatted = remember(value) {
        buildAnnotatedString {
            var inQuotes = false
            value.forEach { mark ->
                when (mark) {
                    '“' -> {
                        appendInlineContent("welcome-double-quote", mark.toString())
                        append('⁠') // Keep the opening mark with the name.
                        inQuotes = true
                    }
                    '”' -> {
                        append('⁠')
                        appendInlineContent("welcome-double-quote", mark.toString())
                        inQuotes = false
                    }
                    else -> append(if (inQuotes && mark == ' ') ' ' else mark)
                }
            }
        }
    }
    Text(
        formatted, modifier.clearAndSetSemantics { text = AnnotatedString(value) },
        color = color, fontSize = fontSize, lineHeight = lineHeight, fontWeight = fontWeight,
        inlineContent = mapOf(
            "welcome-double-quote" to InlineTextContent(Placeholder(1.em, 1.em, PlaceholderVerticalAlign.TextCenter)) { glyph ->
                Box(Modifier.fillMaxSize().clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
                    Text(glyph, color = color, fontSize = fontSize, lineHeight = fontSize, fontWeight = fontWeight,
                        maxLines = 1, softWrap = false)
                }
            },
        ),
    )
}

@Composable
private fun WelcomeGlassButton(
    label: Int,
    modifier: Modifier,
    enabled: Boolean,
    primary: Boolean = false,
    onClick: () -> Unit,
) {
    // These controls sit on a uniform page. Sample that fill locally so the page's
    // live backdrop (used by the Learn More popup) never samples itself.
    val backdrop = rememberCanvasBackdrop(WelcomeBackground)
    val touch = rememberGlasmioSurfaceTouch()
    var buttonSize by remember { mutableStateOf(Size.Zero) }
    // Keep the original tinted/neutral button geometry; constrain only optical over-white at the rim.
    CompositionLocalProvider(LocalGlassVerticalHdrOnly provides true) {
    GlassSurface(
        modifier = modifier.heightIn(min = 48.dp)
            .onSizeChanged { buttonSize = Size(it.width.toFloat(), it.height.toFloat()) }
            .then(touch.inputModifier(enabled, followFinger = false))
            .clickable(enabled = enabled, role = Role.Button,
                interactionSource = null, indication = null, onClick = onClick)
            .graphicsLayer {
                applyGlassDragScale(
                    pressProgress = touch.highlight.pressProgress,
                    offset = Offset.Zero,
                    nativeButtonLift = true,
                )
            }.then(touch.targetModifier()),
        backdrop = backdrop, enabled = enabled, pressHighlight = { touch.sample(buttonSize) },
        style = StarsGlass.controlStyle, shape = CircleShape,
        navigationSurfaceColor = if (primary) WelcomeBlue else null,
        navigationSurfaceAlphaMultiplier = if (primary) .90f else 1.25f,
    ) {
        Text(
            stringResource(label),
            Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
            color = if (primary) Color.White else WelcomeTitle,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
    }
}
