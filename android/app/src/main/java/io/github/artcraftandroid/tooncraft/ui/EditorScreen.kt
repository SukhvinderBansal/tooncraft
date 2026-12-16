package io.github.artcraftandroid.tooncraft.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.artcraftandroid.tooncraft.canvas.CanvasSurfaceView
import io.github.artcraftandroid.tooncraft.canvas.CanvasViewModel
import androidx.compose.ui.input.pointer.PointerType
import io.github.artcraftandroid.tooncraft.core.BarSliderLift
import io.github.artcraftandroid.tooncraft.core.Bounds
import io.github.artcraftandroid.tooncraft.core.GuideMenu
import io.github.artcraftandroid.tooncraft.core.barSliderFollow
import io.github.artcraftandroid.tooncraft.core.barSliderGrip
import io.github.artcraftandroid.tooncraft.core.barSliderKnobX
import io.github.artcraftandroid.tooncraft.core.barSliderLift
import io.github.artcraftandroid.tooncraft.core.Icon
import io.github.artcraftandroid.tooncraft.core.Notice
import io.github.artcraftandroid.tooncraft.core.noticeEase
import io.github.artcraftandroid.tooncraft.core.RowAction
import io.github.artcraftandroid.tooncraft.core.TimelineMenuKind
import io.github.artcraftandroid.tooncraft.core.drawingActionLabel
import io.github.artcraftandroid.tooncraft.core.editorMenu
import io.github.artcraftandroid.tooncraft.core.forcedFullscreen
import io.github.artcraftandroid.tooncraft.core.forcedFullscreenAlert
import io.github.artcraftandroid.tooncraft.core.editorMenuCard
import io.github.artcraftandroid.tooncraft.core.wideBarWords
import io.github.artcraftandroid.tooncraft.core.keyMenuActionLabel
import io.github.artcraftandroid.tooncraft.core.keyRowActionLabel
import io.github.artcraftandroid.tooncraft.core.rowActionIcon
import io.github.artcraftandroid.tooncraft.core.rowActionLabel
import io.github.artcraftandroid.tooncraft.core.rowAddLabel
import io.github.artcraftandroid.tooncraft.core.Session
import io.github.artcraftandroid.tooncraft.core.SymbolPath
import io.github.artcraftandroid.tooncraft.core.crumbLayout
import io.github.artcraftandroid.tooncraft.core.editorSides
import io.github.artcraftandroid.tooncraft.core.hierarchySizes
import io.github.artcraftandroid.tooncraft.core.Shortcut
import io.github.artcraftandroid.tooncraft.core.TimelineInfo
import io.github.artcraftandroid.tooncraft.core.ToolState
import io.github.artcraftandroid.tooncraft.core.liquifyOptionLeft
import io.github.artcraftandroid.tooncraft.core.barLooks
import io.github.artcraftandroid.tooncraft.core.otherBarContent
import io.github.artcraftandroid.tooncraft.core.scrollWithin
import io.github.artcraftandroid.tooncraft.core.resetTimelineHeightLabel
import io.github.artcraftandroid.tooncraft.core.timelineHeightDragged
import io.github.artcraftandroid.tooncraft.core.toolBarContent
import io.github.artcraftandroid.tooncraft.core.toolIcon
import io.github.artcraftandroid.tooncraft.core.tools

/** The popovers the bars open. */
enum class Popover { MENU, FPS, ONION, LOOP, COLOUR, ROW_MENU, KEY_ROW_MENU, KEY_MENU, ADD_ROW_MENU, DRAWING_MENU, SCENES, BRUSHES, EASING, SCALING_MODES, RESIZING_FILTERS, SELECTION_MODES, SELECTION_MORE, SOFT_EDGE, ADD_SHAPE, PATH_MODES, LIQUIFY, HIERARCHY, CELL_MENU, CURSOR_MENU, MARKER_INFO, EFFECT_MENU, TIMELINE_HEIGHT }

private val GlassSurface = Color(0xEB0D0D10)
private val GlassSurfaceElevated = Color(0xF514141A)
private val GlassPillActive = Color(0xFF0A84FF)
private val GlassBorder = Color(0x24FFFFFF)
private val AccentBlue = Color(0xFF0A84FF)

/**
 * Keeps touches on the bars, panels, cards and sheets from reaching what is under them (the canvas,
 * the timeline): being there is enough, as only the topmost of overlapping siblings gets a touch.
 * Presses, lets-go, hovers and the wheel are taken too, so nothing round it starts on them; a held
 * finger's moves are left alone ([blocksChange]): taken here, after what lies on it saw them, they
 * would call off its lists' drags and its rows' taps (a list on a page never scrolled).
 */
fun Modifier.blockTouches(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent().changes.forEach { if (blocksChange(it.pressed, it.previousPressed)) it.consume() }
        }
    }
}

/** Whether [blockTouches] takes a change: everything but a held finger's (or pen's) move. */
fun blocksChange(pressed: Boolean, previousPressed: Boolean): Boolean = !(pressed && previousPressed)

/**
 * The editor: the canvas (drawn by the core into a surface) with the top bar, the tool bar, the
 * right bar and the timeline over it. Sizes and colours are the core's; what each control does is
 * the core's.
 */
@Composable
fun EditorScreen(vm: CanvasViewModel) {
    val s = vm.session
    val version = vm.version
    val tl = remember(version) { s.timeline() }
    val tools = remember(version) { s.toolState() }
    var fullscreen by vm::fullscreen
    var timelineHidden by remember { mutableStateOf(false) }
    var layersOpen by remember { mutableStateOf(false) }
    var propertiesOpen by remember { mutableStateOf(false) }
    var propertiesTab by remember { mutableIntStateOf(0) }
    LaunchedEffect(vm.version) { if (s.editingGuides()) propertiesOpen = true }
    LaunchedEffect(vm.version) { if (s.cropping()) propertiesOpen = true }
    var openings by remember { mutableStateOf(tl.sceneOpenings) }
    if (tl.sceneOpenings != openings) {
        openings = tl.sceneOpenings
        layersOpen = false
        propertiesOpen = false
        timelineHidden = false
    }
    var popover by remember { mutableStateOf<Popover?>(null) }
    LaunchedEffect(timelineHidden) {
        if (timelineHidden && (popover == Popover.HIERARCHY || popover == Popover.TIMELINE_HEIGHT)) {
            popover = null
        }
    }
    var sliderPreview by remember { mutableStateOf<SliderPreviewAt?>(null) }
    var addAudio by remember { mutableStateOf(false) }
    var addMedia by remember { mutableStateOf<io.github.artcraftandroid.tooncraft.core.RowAddItem?>(null) }
    var anchor by remember { mutableStateOf(Offset.Zero) }
    var menuRow by remember { mutableStateOf(0) }
    var hierarchyButton by remember { mutableStateOf(Offset.Zero) }
    var renamingRow by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var markerIndex by remember { mutableStateOf<UInt?>(null) }
    var markerAnchor by remember { mutableStateOf(Offset.Zero) }
    var pendingInfo by remember { mutableStateOf<Pair<UInt, Boolean>?>(null) }
    var markerBack by remember { mutableStateOf<UInt?>(null) }
    var effectMenu by remember { mutableStateOf<Pair<Boolean, Boolean>?>(null) }
    val t = Look.theme
    val z = Look.sizes

    BackHandler {
        s.noteBack("Back")
        if (popover != null) popover = null else if (s.colourPanelFloating()) s.closeColourPanel() else vm.toProjects()
        vm.changed()
    }

    val colourFloating = remember(version) { s.colourPanelFloating() }
    val colourShown = popover == Popover.COLOUR || colourFloating
    LaunchedEffect(colourFloating, popover) {
        if (colourFloating && popover == Popover.COLOUR) popover = null
    }
    var colourWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(colourShown) {
        if (colourWasOpen && !colourShown) {
            s.colourPickerClosed()
            vm.changed()
            val back = markerBack
            markerBack = null
            if (back != null && popover == null) {
                markerIndex = back
                popover = Popover.MARKER_INFO
            }
        }
        colourWasOpen = colourShown
    }

    var helpOpen by remember { mutableStateOf(false) }

    LaunchedEffect(popover, layersOpen, propertiesOpen, helpOpen, vm.settingsTab, vm.exporting, vm.clipLibrary, vm.helpPage, vm.helpAsking, vm.saveTrouble, vm.canvasTrouble, fullscreen) {
        s.interfaceShown(listOfNotNull(
            popover?.name,
            "layers panel".takeIf { layersOpen },
            "properties panel".takeIf { propertiesOpen },
            "help card".takeIf { helpOpen },
            vm.settingsTab?.let { "settings ${it.name}" },
            "export page".takeIf { vm.exporting },
            "library".takeIf { vm.clipLibrary },
            vm.helpPage?.let { "help page $it" },
            "review question".takeIf { vm.helpAsking },
            "save trouble alert".takeIf { vm.saveTrouble != null },
            "canvas trouble alert".takeIf { vm.canvasTrouble != null },
            "full screen".takeIf { fullscreen },
        ))
    }
    DisposableEffect(s) { onDispose { s.interfaceShown(emptyList()) } }
    LaunchedEffect(version) {
        vm.lookForCanvasTrouble()
    }

    val liquifying = remember(version) { s.wantsFrames() }
    LaunchedEffect(liquifying) {
        while (liquifying) {
            withFrameNanos { }
            if (s.tick()) vm.changed()
            if (!s.wantsFrames()) {
                vm.changed()
                break
            }
        }
    }

    LaunchedEffect(tl.playing) {
        while (tl.playing) {
            withFrameNanos { }
            if (s.tick()) vm.changed()
            if (!s.isPlaying()) {
                vm.changed()
                break
            }
        }
    }

    val context = LocalContext.current
    val drops = remember(vm) {
        object : DragAndDropTarget {
            override fun onDrop(event: DragAndDropEvent): Boolean {
                val drag = event.toAndroidDragEvent()
                val clip = drag.clipData ?: return false
                val uris = (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
                if (uris.isEmpty() || s.importing()) return false
                val permissions = (context as? Activity)?.requestDragAndDropPermissions(drag)
                importDropped(context, s, vm, uris) { permissions?.release() }
                return true
            }
        }
    }

    val typing = LocalTypingWatch.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val units = LocalDensity.current
    val keyboardTop = androidx.compose.ui.platform.LocalView.current.rootView.height - keyboardComing(units)
    val fieldBottom = typing?.fieldBottom
    val editorTop = typing?.watched?.takeIf { it.isAttached }?.positionInWindow()?.y
    val wantedLift = if (fieldBottom != null && editorTop != null) {
        io.github.artcraftandroid.tooncraft.core.keyboardLift(fieldBottom / units.density, (keyboardTop - editorTop) / units.density)
    } else {
        0f
    }
    val lift by androidx.compose.animation.core.animateFloatAsState(
        wantedLift,
        tween((io.github.artcraftandroid.tooncraft.core.keyboardLiftSeconds() * 1000f).toInt()),
        label = "keyboard lift",
    )
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Color(0xFF050507))
            .dragAndDropTarget(shouldStartDragAndDrop = { true }, target = drops)
            .then(if (typing != null) Modifier.endsTypingOnPressOutside(typing, focusManager) else Modifier)
            .offset {
                val px = kotlin.math.round(lift * density)
                typing?.applied = px
                androidx.compose.ui.unit.IntOffset(0, -px.toInt())
            }
    ) {
        val w = maxWidth.value
        val h = maxHeight.value
        val density = LocalDensity.current.density
        val activity = androidx.activity.compose.LocalActivity.current
        val forced = forcedFullscreen(w, h, activity?.isInMultiWindowMode == true)
        val full = fullscreen || forced
        var tooSmall by remember { mutableStateOf(false) }

        val topPillMargin = 8f
        val topPillHeight = 46f
        val topClearance = if (full) 0f else (topPillMargin + topPillHeight + 4f)

        val keyRows = remember(version, tl.keyframeMode) { if (tl.keyframeMode) s.keyLines().toInt() else 0 }
        val timelineH = if (full) 0f else timelineHeightDragged((tl.rows.size + 1).toUInt(), keyRows.toUInt(), tl.markers.isNotEmpty(), tl.expanded, tl.draggedHeight, h)
        val effectiveTimelineH = if (full || timelineHidden) 0f else timelineH

        // Full-bleed edge-to-edge canvas underneath translucent glass docks
        SideEffect {
            val before = s.viewMap()
            s.setViewport(w * density, h * density, density, 0f, topClearance * density, 0f, effectiveTimelineH * density)
            if (s.viewMap() != before) vm.changed()
        }
        val keyboard = androidx.compose.foundation.layout.WindowInsets.ime.getBottom(LocalDensity.current)
        SideEffect {
            val before = s.viewMap()
            s.setKeyboardCover(keyboard.toFloat())
            if (s.viewMap() != before) vm.changed()
        }

        val canvasView = remember { mutableStateOf<CanvasSurfaceView?>(null) }
        AndroidView(factory = { CanvasSurfaceView(it, vm).also { v -> canvasView.value = v } }, modifier = Modifier.fillMaxSize())
        LaunchedEffect(version) { canvasView.value?.inputChanged() }

        CameraOverlayView(s, vm)
        GuideOverlayView(s, vm)
        TransformGizmoOverlay(s, vm, topClearance, 0f, w)
        SelectionOutlineOverlay(s, vm)
        FillFlashOverlay(s, vm)
        PathGizmoOverlay(s, vm)
        BoneGizmoOverlay(s, vm)
        MeshGizmoOverlay(s, vm)
        ShapeHandlesOverlay(s, vm)
        CropGizmoOverlay(s, vm)
        TextGizmoOverlay(s, vm)
        PipetteLoupeOverlay(s, vm)
        PageFlipWheelOverlay(s, vm)
        ToolBannerOverlay(s, vm)
        BrushCursorOverlay(s, vm)
        SoundSpeaker(s, version)

        if (full) {
            At(w - z.fullscreen - 12f, 12f, z.fullscreen, z.fullscreen) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .shadow(6.dp, CircleShape)
                        .background(GlassSurface, CircleShape)
                        .border(1.dp, GlassBorder, CircleShape)
                        .clickable { if (forced) tooSmall = true else fullscreen = false },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.size(20.dp)) {
                        drawIcon(Icon.FULLSCREEN, Color.White.copy(alpha = 0.85f), Color.Transparent)
                    }
                }
            }
            if (tooSmall && forced) {
                val a = forcedFullscreenAlert()
                Alert(w, h, a.title, a.message, listOf(a.confirm to false)) { tooSmall = false }
            }
            return@BoxWithConstraints
        }

        val leftHanded = remember(version) { s.appearance().leftHanded }
        val dockEdgeInset = 10f
        val leftDockW = 52f
        val rightDockW = 48f
        val toolsDockX = if (leftHanded) (w - dockEdgeInset - leftDockW) else dockEdgeInset
        val rightDockX = if (leftHanded) dockEdgeInset else (w - dockEdgeInset - rightDockW)
        val dockTop = topClearance + 6f
        val availableDockH = (h - dockTop - effectiveTimelineH - 10f).coerceAtLeast(80f)

        // =====================================================================
        // 1. TOP FLOATING PILL HEADER ("Timeline | Draw & Paint" + Undo/Redo)
        // =====================================================================
        val topPillW = (w - 16f).coerceAtLeast(100f)
        At(8f, topPillMargin, topPillW, topPillHeight) {
            Box(
                Modifier
                    .fillMaxSize()
                    .shadow(10.dp, RoundedCornerShape(20.dp))
                    .background(GlassSurface, RoundedCornerShape(20.dp))
                    .border(1.dp, GlassBorder, RoundedCornerShape(20.dp))
                    .blockTouches()
                    .padding(horizontal = 6.dp),
            ) {
                Row(
                    Modifier.align(Alignment.CenterStart),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable { popover = if (popover == Popover.MENU) null else Popover.MENU },
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(Modifier.size(20.dp)) {
                            drawIcon(Icon.BURGER, Color.White.copy(alpha = 0.9f), Color.Transparent)
                        }
                    }
                    if (w > 460f) {
                        Label("ToonCraft", 13f, Color.White.copy(alpha = 0.9f), semibold = true)
                    }
                }

                // Segmented Switch: Timeline | Draw & Paint
                Row(
                    Modifier
                        .align(Alignment.Center)
                        .background(Color(0xFF050507), RoundedCornerShape(16.dp))
                        .border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(16.dp))
                        .padding(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    val timelineActive = !timelineHidden
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(13.dp))
                            .background(if (timelineActive) GlassPillActive else Color.Transparent)
                            .clickable {
                                timelineHidden = false
                                vm.changed()
                            }
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Label(
                            "Timeline",
                            11.5f,
                            if (timelineActive) Color.White else Color.White.copy(alpha = 0.55f),
                            semibold = timelineActive,
                        )
                    }
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(13.dp))
                            .background(if (!timelineActive) GlassPillActive else Color.Transparent)
                            .clickable {
                                timelineHidden = true
                                vm.changed()
                            }
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Label(
                            "Draw & Paint",
                            11.5f,
                            if (!timelineActive) Color.White else Color.White.copy(alpha = 0.55f),
                            semibold = !timelineActive,
                        )
                    }
                }

                // Right: Undo, Redo & Fullscreen
                Row(
                    Modifier.align(Alignment.CenterEnd),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Box(
                        Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable(enabled = tools.canUndo) {
                                s.undo()
                                vm.changed()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(Modifier.size(18.dp)) {
                            drawIcon(
                                Icon.UNDO,
                                Color.White.copy(alpha = if (tools.canUndo) 0.92f else 0.28f),
                                Color.Transparent,
                            )
                        }
                    }
                    Box(
                        Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable(enabled = tools.canRedo) {
                                s.redo()
                                vm.changed()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(Modifier.size(18.dp)) {
                            drawIcon(
                                Icon.REDO,
                                Color.White.copy(alpha = if (tools.canRedo) 0.92f else 0.28f),
                                Color.Transparent,
                            )
                        }
                    }
                    Box(
                        Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable {
                                fullscreen = true
                                popover = null
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(Modifier.size(17.dp)) {
                            drawIcon(Icon.FULLSCREEN, Color.White.copy(alpha = 0.75f), Color.Transparent)
                        }
                    }
                }
            }
        }

        // Contextual sub-bar when Transform / Selection / Path / Liquify / Edit Shape is active
        val liquifyButton = remember(vm.version) { s.liquifyButton() }
        val liquifyShown = !tools.resting && tools.tool == io.github.artcraftandroid.tooncraft.core.Tool.SMUDGE && liquifyButton.shown
        val editShape = remember(vm.version) { s.editShapeButton() }
        val editShapeShown = !tools.resting && editShape.shown &&
            (tools.tool == io.github.artcraftandroid.tooncraft.core.Tool.BRUSH || tools.tool == io.github.artcraftandroid.tooncraft.core.Tool.ERASER)
        val hasContextualSubBar = !tools.resting && (
            tools.tool == io.github.artcraftandroid.tooncraft.core.Tool.POINTER ||
                tools.tool == io.github.artcraftandroid.tooncraft.core.Tool.SELECTION ||
                tools.tool == io.github.artcraftandroid.tooncraft.core.Tool.PATH ||
                tools.tool == io.github.artcraftandroid.tooncraft.core.Tool.FILL ||
                liquifyShown ||
                editShapeShown
            )

        if (hasContextualSubBar) {
            val subY = topPillMargin + topPillHeight + 6f
            val subW = (w - 140f).coerceIn(180f, 360f)
            val subX = (w - subW) / 2f
            Box(
                Modifier
                    .offset(subX.dp, subY.dp)
                    .size(subW.dp, 40.dp)
                    .shadow(8.dp, RoundedCornerShape(16.dp))
                    .background(GlassSurfaceElevated, RoundedCornerShape(16.dp))
                    .border(1.dp, GlassBorder, RoundedCornerShape(16.dp))
                    .blockTouches(),
            )
            when {
                tools.tool == io.github.artcraftandroid.tooncraft.core.Tool.POINTER -> {
                    Box(Modifier.offset(0.dp, (subY - 4f).dp)) {
                        TransformOptions(s, vm, w, { x, y ->
                            popover = if (popover == Popover.SCALING_MODES) null else Popover.SCALING_MODES
                            anchor = Offset(x, y + subY)
                        }, { x, y ->
                            popover = if (popover == Popover.RESIZING_FILTERS) null else Popover.RESIZING_FILTERS
                            anchor = Offset(x, y + subY)
                        })
                    }
                }
                tools.tool == io.github.artcraftandroid.tooncraft.core.Tool.SELECTION -> {
                    Box(Modifier.offset(0.dp, (subY - 4f).dp)) {
                        SelectionOptions(s, vm, w, { x, y ->
                            popover = if (popover == Popover.SELECTION_MODES) null else Popover.SELECTION_MODES
                            anchor = Offset(x, y + subY)
                        }, { x, y ->
                            popover = if (popover == Popover.SELECTION_MORE) null else Popover.SELECTION_MORE
                            anchor = Offset(x, y + subY)
                        })
                    }
                }
                tools.tool == io.github.artcraftandroid.tooncraft.core.Tool.PATH -> {
                    Box(Modifier.offset(0.dp, (subY - 4f).dp)) {
                        PathOptions(s, vm, w) { x, y ->
                            popover = if (popover == Popover.PATH_MODES) null else Popover.PATH_MODES
                            anchor = Offset(x, y + subY)
                        }
                    }
                }
                tools.tool == io.github.artcraftandroid.tooncraft.core.Tool.FILL -> {
                    At(subX + 12f, subY, subW - 60f, 40f) {
                        BarSlider(tools.threshold, Modifier.fillMaxSize()) {
                            s.setFillThreshold(it)
                            vm.changed()
                        }
                    }
                    At(subX + subW - 44f, subY, 36f, 40f) {
                        Canvas(Modifier.fillMaxSize().clickable {
                            popover = null
                            vm.openSettings(toFill = true)
                        }) { drawIcon(Icon.MORE, Color.White) }
                    }
                }
                liquifyShown -> {
                    At(subX + 8f, subY, subW - 16f, 40f) {
                        Box(
                            Modifier.fillMaxSize().clickable {
                                popover = if (popover == Popover.LIQUIFY) null else Popover.LIQUIFY
                                anchor = Offset(w / 2f, subY + 40f)
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            Label("Liquify Options", 12f, Color.White, semibold = true)
                        }
                    }
                }
                editShapeShown -> {
                    EditShapeButton(s, vm, w, subY)
                }
            }
        }

        LaunchedEffect(vm.panelKeys) {
            when (vm.panelShortcut) {
                Shortcut.ColourPicker -> {
                    popover = Popover.COLOUR
                    anchor = Offset(rightDockX + rightDockW / 2f, dockTop + 24f)
                }
                Shortcut.DrawingLayerList -> layersOpen = !layersOpen
                Shortcut.Properties -> propertiesOpen = !propertiesOpen
                Shortcut.CloseMenu -> popover = null
                else -> {}
            }
        }

        // =====================================================================
        // 2. LEFT FLOATING CAPSULE DOCK (Tools + Dual Vertical Size & Strength Sliders)
        // =====================================================================
        val boneBar = remember(version) { s.boneBar() }
        val meshBar = remember(version) { s.meshBar() }
        if (boneBar != null || meshBar != null) {
            Box(Modifier.offset((toolsDockX - 2f).dp, 0.dp)) {
                if (boneBar != null) BoneToolBar(s, vm, boneBar) { popover = null }
                if (meshBar != null) MeshToolBar(s, vm, meshBar) { popover = null }
            }
        } else {
            val toolList = tools()
            val showDualSliders = !tools.resting && tools.tool.hasBrush() && availableDockH >= 230f
            val slidersSectionH = if (showDualSliders) 126f else 0f
            val toolBtnSize = 40f
            val toolGap = 4f
            val desiredToolsH = toolList.size * (toolBtnSize + toolGap) + 12f
            val totalLeftDockH = (desiredToolsH + slidersSectionH).coerceAtMost(availableDockH)
            val toolsAreaH = (totalLeftDockH - slidersSectionH - 12f).coerceAtLeast(44f)
            val toolsContentH = toolList.size * (toolBtnSize + toolGap)
            var toolScroll by remember { mutableFloatStateOf(0f) }
            val ts = scrollWithin(toolScroll, toolsContentH, toolsAreaH)

            Box(
                Modifier
                    .offset(toolsDockX.dp, dockTop.dp)
                    .size(leftDockW.dp, totalLeftDockH.dp)
                    .shadow(12.dp, RoundedCornerShape(24.dp))
                    .background(GlassSurface, RoundedCornerShape(24.dp))
                    .border(1.dp, GlassBorder, RoundedCornerShape(24.dp))
                    .blockTouches(),
            )

            Window(toolsDockX + 6f, dockTop + 6f, toolBtnSize, toolsAreaH, onScroll = { d ->
                toolScroll = scrollWithin(ts + d, toolsContentH, toolsAreaH)
            }) {
                toolList.forEachIndexed { i, tool ->
                    val ty = dockTop + 6f + i * (toolBtnSize + toolGap) - ts
                    val selected = tool == tools.tool && !tools.resting
                    At(toolsDockX + 6f, ty, toolBtnSize, toolBtnSize) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(13.dp))
                                .background(if (selected) GlassPillActive else Color.Transparent)
                                .then(
                                    if (selected) Modifier.border(1.dp, Color(0x40FFFFFF), RoundedCornerShape(13.dp))
                                    else Modifier
                                )
                                .clickable {
                                    val again = s.tapTool(tool)
                                    if (again && tool == io.github.artcraftandroid.tooncraft.core.Tool.SMUDGE && s.liquifyActive()) {
                                        popover = if (popover == Popover.LIQUIFY) null else Popover.LIQUIFY
                                        anchor = Offset(toolsDockX + leftDockW / 2f, ty + toolBtnSize / 2f)
                                    } else if (again && tool.hasBrush()) {
                                        if (popover == Popover.BRUSHES) {
                                            popover = null
                                        } else {
                                            s.openBrushLibrary()
                                            popover = Popover.BRUSHES
                                            anchor = Offset(toolsDockX + leftDockW / 2f, ty + toolBtnSize / 2f)
                                        }
                                    } else if (again && tool == io.github.artcraftandroid.tooncraft.core.Tool.PATH) {
                                        popover = if (popover == Popover.ADD_SHAPE) null else Popover.ADD_SHAPE
                                        anchor = Offset(toolsDockX + leftDockW / 2f, ty + toolBtnSize / 2f)
                                    } else if (popover == Popover.BRUSHES || popover == Popover.ADD_SHAPE || popover == Popover.LIQUIFY) {
                                        popover = null
                                    }
                                    vm.changed()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Canvas(Modifier.size(21.dp)) {
                                drawIcon(
                                    toolIcon(tool),
                                    if (selected) Color.White else Color.White.copy(alpha = 0.72f),
                                    Color.Transparent,
                                )
                            }
                        }
                    }
                }
            }

            if (showDualSliders) {
                val sliderTopY = dockTop + totalLeftDockH - slidersSectionH
                Box(
                    Modifier
                        .offset((toolsDockX + 10f).dp, (sliderTopY + 2f).dp)
                        .size((leftDockW - 20f).dp, 1.dp)
                        .background(Color(0x24FFFFFF)),
                )
                val singleSliderW = 18f
                val sliderH = slidersSectionH - 16f
                val leftSliderX = toolsDockX + 6f
                val rightSliderX = toolsDockX + leftDockW - 6f - singleSliderW

                At(leftSliderX, sliderTopY + 8f, singleSliderW, sliderH) {
                    VerticalBarSlider(
                        value = tools.size,
                        checkered = false,
                        modifier = Modifier.fillMaxSize(),
                        onPress = {
                            val opened = sliderPreviewPressed(s, false, leftSliderX + leftDockW, sliderTopY + 8f, 120f)
                            if (opened != null) {
                                popover = null
                                sliderPreview = opened
                            }
                        },
                        onLift = { sliderPreview = sliderPreviewLifted(sliderPreview, false, it) },
                    ) {
                        s.setBrushSize(it)
                        vm.changed()
                    }
                }

                At(rightSliderX, sliderTopY + 8f, singleSliderW, sliderH) {
                    VerticalBarSlider(
                        value = tools.strength,
                        checkered = true,
                        modifier = Modifier.fillMaxSize(),
                        onPress = {
                            val opened = sliderPreviewPressed(s, true, rightSliderX + leftDockW, sliderTopY + 8f, 120f)
                            if (opened != null) {
                                popover = null
                                sliderPreview = opened
                            }
                        },
                        onLift = { sliderPreview = sliderPreviewLifted(sliderPreview, true, it) },
                    ) {
                        s.setBrushStrength(it)
                        vm.changed()
                    }
                }
            }
        }

        // =====================================================================
        // 3. RIGHT FLOATING COMPACT CAPSULE (Color Wheel + Layers + Properties)
        // =====================================================================
        val trashShown = remember(vm.version, propertiesOpen, propertiesTab) {
            s.trashShown(if (propertiesOpen) propertiesTab == 1 else null)
        }
        val selected = remember(vm.version) { s.hasSelection() }
        val rightBtnCount = 3 + (if (trashShown) 1 else 0) + (if (selected) 1 else 0)
        val rightDockH = (rightBtnCount * 44f + 12f).coerceAtMost(availableDockH)

        At(rightDockX, dockTop, rightDockW, rightDockH) {
            Column(
                Modifier
                    .fillMaxSize()
                    .shadow(12.dp, RoundedCornerShape(24.dp))
                    .background(GlassSurface, RoundedCornerShape(24.dp))
                    .border(1.dp, GlassBorder, RoundedCornerShape(24.dp))
                    .blockTouches()
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val stops = remember(vm.version) { s.wellGradient(true) }
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable {
                            if (s.colourPanelFloating()) {
                                s.closeColourPanel()
                                vm.changed()
                            } else {
                                popover = if (popover == Popover.COLOUR) null else Popover.COLOUR
                                anchor = Offset(rightDockX + rightDockW / 2f, dockTop + 26f)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.size(28.dp)) {
                        if (stops.isEmpty()) {
                            drawCircle(rgb(tools.colour), radius = 13f * density)
                        } else {
                            gradientWell(stops, 13f * density)
                        }
                        drawCircle(
                            Color.White.copy(alpha = 0.85f),
                            radius = 13.5f * density,
                            style = Stroke(width = 1.6f * density),
                        )
                    }
                }

                Box(
                    Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (layersOpen) GlassPillActive else Color.Transparent)
                        .clickable { layersOpen = !layersOpen },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.size(20.dp)) {
                        drawIcon(
                            Icon.LAYERS,
                            if (layersOpen) Color.White else Color.White.copy(alpha = 0.78f),
                            Color.Transparent,
                        )
                    }
                }

                Box(
                    Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (propertiesOpen) GlassPillActive else Color.Transparent)
                        .clickable { propertiesOpen = !propertiesOpen },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.size(20.dp)) {
                        drawIcon(
                            Icon.PROPERTIES,
                            if (propertiesOpen) Color.White else Color.White.copy(alpha = 0.78f),
                            Color.Transparent,
                        )
                    }
                }

                if (trashShown) {
                    Box(
                        Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                s.trash(if (propertiesOpen) propertiesTab == 1 else null)
                                vm.changed()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(Modifier.size(19.dp)) {
                            drawIcon(Icon.TRASH, AccentBlue, Color.Transparent)
                        }
                    }
                }

                if (selected) {
                    Box(
                        Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                s.clearSelection()
                                vm.changed()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(Modifier.size(19.dp)) {
                            drawIcon(Icon.CLEAR_SELECTION, Color.White.copy(alpha = 0.85f), Color.Transparent)
                        }
                    }
                }
            }
        }

        // =====================================================================
        // 4. DOCKED LAYERS & PROPERTIES PANELS
        // =====================================================================
        val panelTop = dockTop
        val panelBottom = h - effectiveTimelineH - 6f
        val basePanelX = if (leftHanded) {
            rightDockX + rightDockW + 8f
        } else {
            rightDockX - z.panelWidth - 8f
        }
        val panelShift = basePanelX - (w - z.sideBar - z.panelWidth)
        val panelColumn = if ((layersOpen || propertiesOpen) && !full) (z.panelWidth + rightDockW + 16f) * density else 0f
        SideEffect {
            val before = s.viewMap()
            if (leftHanded) s.setPanelColumn(panelColumn, 0f) else s.setPanelColumn(0f, panelColumn)
            if (s.viewMap() != before) vm.changed()
        }
        val split = if (layersOpen && propertiesOpen) {
            val rows = remember(vm.version) { s.drawingLayers().size }
            panelTop + minOf(z.panelRow * rows + z.panelHeader, (panelBottom - panelTop) / 2f)
        } else {
            panelBottom
        }
        Box(Modifier.offset(panelShift.dp, 0.dp)) {
            if (layersOpen) LayersPanel(s, vm, w, h, panelTop, split)
            if (propertiesOpen) {
                PropertiesPanel(s, vm, w, if (layersOpen) split else panelTop, panelBottom, propertiesTab, onTab = { propertiesTab = it }, onEffectMenu = { row, header, x, y ->
                    effectMenu = row to header
                    popover = Popover.EFFECT_MENU
                    anchor = Offset(x + panelShift, y)
                }) { x, y ->
                    popover = Popover.COLOUR
                    anchor = Offset(x + panelShift, y)
                }
            }
        }

        // =====================================================================
        // 5. TIMELINE DOCK + FLOATING CANVAS STATUS CHIPS (FPS & Collapse)
        // =====================================================================
        if (!timelineHidden) {
            Timeline(s, vm, w, h - timelineH, timelineH, tl, renamingRow, onRenamed = { renamingRow = null }, onFps = { popover = if (popover == Popover.FPS) null else Popover.FPS }, onSettings = { which, x, y ->
                popover = which
                anchor = Offset(x, y)
            }, onRowMenu = { row, x, y ->
                menuRow = row
                popover = Popover.ROW_MENU
                anchor = Offset(x, y)
            }, onKeyRowMenu = { x, y ->
                popover = Popover.KEY_ROW_MENU
                anchor = Offset(x, y)
            }, onCellMenu = { row, x, y ->
                menuRow = row
                popover = Popover.CELL_MENU
                anchor = Offset(x, y)
            }, hierarchyOpen = popover == Popover.HIERARCHY, curvesOpen = popover == Popover.EASING, onHierarchy = {
                popover = if (popover == Popover.HIERARCHY) null else Popover.HIERARCHY
            }, onHierarchyButton = { hierarchyButton = it }, onCursorMenu = { x, y ->
                popover = Popover.CURSOR_MENU
                anchor = Offset(x, y)
            }, onMarkerInfo = { i, x, y ->
                markerIndex = i
                markerAnchor = Offset(x, y)
                pendingInfo = null
                popover = Popover.MARKER_INFO
            }, pendingInfo = pendingInfo, onInfoAnchor = { x, y ->
                markerAnchor = Offset(x, y)
                pendingInfo = null
            })
        }

        val chipRowY = if (timelineHidden) (h - 38f) else (h - timelineH - 36f)
        val chipGroupW = 122f
        val chipGroupX = (w - chipGroupW - 10f).coerceAtLeast(8f)
        At(chipGroupX, chipRowY, chipGroupW, 28f) {
            Row(
                Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .height(28.dp)
                        .shadow(6.dp, RoundedCornerShape(10.dp))
                        .background(GlassSurface, RoundedCornerShape(10.dp))
                        .border(1.dp, GlassBorder, RoundedCornerShape(10.dp))
                        .blockTouches()
                        .clickable { popover = if (popover == Popover.FPS) null else Popover.FPS }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Label("${tl.fps} fps", 11f, Color.White.copy(alpha = 0.9f), semibold = true)
                }

                Box(
                    Modifier
                        .size(28.dp)
                        .shadow(6.dp, RoundedCornerShape(10.dp))
                        .background(GlassSurface, RoundedCornerShape(10.dp))
                        .border(1.dp, GlassBorder, RoundedCornerShape(10.dp))
                        .blockTouches()
                        .clickable {
                            timelineHidden = !timelineHidden
                            vm.changed()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.size(12.dp)) {
                        val u = density
                        val path = Path().apply {
                            if (timelineHidden) {
                                moveTo(2f * u, 8f * u)
                                lineTo(6f * u, 4f * u)
                                lineTo(10f * u, 8f * u)
                            } else {
                                moveTo(2f * u, 4f * u)
                                lineTo(6f * u, 8f * u)
                                lineTo(10f * u, 4f * u)
                            }
                        }
                        drawPath(
                            path,
                            Color.White.copy(alpha = 0.9f),
                            style = Stroke(width = 1.8f * u, cap = StrokeCap.Round),
                        )
                    }
                }
            }
        }

        LaunchedEffect(tl.expanded) { if (!tl.expanded && popover == Popover.HIERARCHY) popover = null }

        val crumb = remember(vm.version) { s.symbolPath() }
        if (crumb != null && !full) Crumb(s, vm, crumb)
        BackupReminder(s, vm, w, h, shown = !full)
        if (helpOpen) {
            HelpCard(w, h, onClose = { helpOpen = false }, onShareLog = {
                helpOpen = false
                io.github.artcraftandroid.tooncraft.LogShare.share(context) { vm.logTrouble = it }
            }, onPage = { row, ask ->
                helpOpen = false
                vm.openHelp(row, ask)
            })
        }
        HelpPages(vm, w, h)
        if (vm.leaving) LeavingBox(vm.leavingShown)
        vm.saveTrouble?.let { t ->
            Alert(w, h, t.title, t.message, listOf("OK" to false) + listOfNotNull(t.leave?.let { it to true })) { picked ->
                vm.saveTrouble = null
                if (picked == 1) vm.leaveUnsaved()
            }
        }
        vm.canvasTrouble?.let { t -> Alert(w, h, t.title, t.message, listOf("OK" to false)) { vm.canvasTrouble = null } }
        vm.logTrouble?.let { m -> Alert(w, h, "Share Log", m, listOf("OK" to false)) { vm.logTrouble = null } }
        LaunchedEffect(Unit) {
            s.editorShown()
            vm.changed()
        }
        QuickGuideCard(s, vm, w, h)
        PluginPanelView(vm, w, h)
        DrawnPanelView(vm, w, h)
        WebPanelView(vm, w, h)
        SafeModeAsk(vm, w, h)

        vm.canvasNotice?.let { (n, count) -> NoticeBox(n, count) { vm.canvasNotice = null } }

        if (colourShown) ColourPopover(s, vm, w, h, anchor.x, anchor.y) { if (popover == Popover.COLOUR) popover = null }
        when (popover) {
            Popover.MENU -> MenuPopover(s.guideMenu(), w, pluginMenuRows(vm), onPick = { item ->
                when (item) {
                    "Projects" -> vm.toProjects()
                    "Library" -> vm.openLibrary()
                    "Settings" -> vm.openSettings(toFill = false)
                    "Export" -> vm.openExport()
                    "Help" -> helpOpen = true
                    "Flip Canvas X" -> s.flipCanvas(true)
                    "Flip Canvas Y" -> s.flipCanvas(false)
                    "Enable Guides" -> s.toggleGuides()
                    "Enable Ruler" -> s.toggleRuler()
                    "Edit Guides" -> {
                        s.editGuides()
                        propertiesOpen = true
                    }
                }
                vm.changed()
                popover = null
            }) { popover = null }
            Popover.FPS -> FpsPopover(s, vm, w, h, tl) { popover = null }
            Popover.EASING -> EasingPopover(s, vm, w, anchor.x, anchor.y) { popover = null }
            Popover.ONION -> OnionPopover(s, vm, w, h, anchor.x, anchor.y) { popover = null }
            Popover.LOOP -> LoopPopover(s, vm, w, h, anchor.x, anchor.y) { popover = null }
            Popover.COLOUR -> {}
            Popover.ADD_ROW_MENU -> {
                val groups = s.rowAddMenu().map { g -> g.map { it to rowAddLabel(it) } }
                MenuAbove(w, anchor.x, anchor.y, 230f, groups, onClose = { popover = null }, screenH = h) { item ->
                    popover = null
                    when (item) {
                        io.github.artcraftandroid.tooncraft.core.RowAddItem.AUDIO -> addAudio = true
                        io.github.artcraftandroid.tooncraft.core.RowAddItem.VIDEO,
                        io.github.artcraftandroid.tooncraft.core.RowAddItem.IMAGE,
                        io.github.artcraftandroid.tooncraft.core.RowAddItem.IMAGE_SEQUENCE,
                        -> addMedia = item
                        else -> s.rowAdd(item)
                    }
                    vm.changed()
                }
            }
            Popover.ROW_MENU -> {
                val row = tl.rows.firstOrNull { it.index.toInt() == menuRow }
                val groups: List<List<Pair<Any, String>>> = s.rowMenu(menuRow.toUInt()).map { g -> g.map { it as Any to rowActionLabel(it) } } + pluginGroup(vm, io.github.artcraftandroid.tooncraft.core.PluginPlace.ROW)
                val header = Bounds(anchor.x - z.layerColumn / 2f, anchor.y, z.layerColumn, z.timelineRow)
                TimelineMenu(TimelineMenuKind.ROW, header, w, h, 230f, groups, onClose = { popover = null }, icon = { if (it is RowAction) rowActionIcon(it) else Icon.SETTINGS_PLUGINS }) { action ->
                    popover = null
                    if (action is io.github.artcraftandroid.tooncraft.core.PluginAction) {
                        vm.plugins.runAction(action.key)
                        vm.pluginsChanged()
                    } else if (action == RowAction.RENAME) {
                        val name = row?.name ?: tl.paperName.takeIf { menuRow == tl.paperIndex.toInt() }
                        if (name != null) renamingRow = menuRow to name
                    } else if (action is RowAction) {
                        s.rowAction(menuRow.toUInt(), action)
                        vm.changed()
                    }
                }
            }
            Popover.KEY_ROW_MENU -> {
                val groups = s.keyRowMenu().map { g -> g.map { it to keyRowActionLabel(it) } }
                if (groups.isEmpty()) {
                    popover = null
                } else {
                    MenuAbove(w, anchor.x, anchor.y, 250f, groups, onClose = { popover = null }, screenH = h) { action ->
                        popover = null
                        s.keyRowAction(action)
                        vm.changed()
                    }
                }
            }
            Popover.KEY_MENU -> {
                val groups = s.keyMenu().map { g -> g.map { it to keyMenuActionLabel(it) } }
                if (groups.isEmpty()) {
                    popover = null
                } else {
                    MenuAbove(w, anchor.x, anchor.y, 230f, groups, onClose = { popover = null }, screenH = h) { action ->
                        popover = null
                        s.keyMenuAction(action)
                        vm.changed()
                    }
                }
            }
            Popover.DRAWING_MENU -> {
                val groups: List<List<Pair<Any, String>>> = s.drawingMenu().map { g -> g.map { it as Any to drawingActionLabel(it) } } + pluginGroup(vm, io.github.artcraftandroid.tooncraft.core.PluginPlace.DRAWING)
                MenuAbove(w, anchor.x, anchor.y, 230f, groups, onClose = { popover = null }, screenH = h) { action ->
                    popover = null
                    if (action is io.github.artcraftandroid.tooncraft.core.PluginAction) {
                        vm.plugins.runAction(action.key)
                        vm.pluginsChanged()
                    } else if (action is io.github.artcraftandroid.tooncraft.core.DrawingAction) {
                        s.drawingAction(action)
                        vm.changed()
                    }
                }
            }
            Popover.SCENES -> ScenesPopover(s, vm, w, h) { popover = null }
            Popover.HIERARCHY -> HierarchyPopover(s, vm, w, h, hierarchyButton.x, hierarchyButton.y) { popover = null }
            Popover.CELL_MENU -> {
                val words = remember(vm.version, menuRow) { s.rowCellMenu(menuRow.toUInt()) }
                if (words == null) {
                    popover = null
                } else {
                    MenuAbove(w, anchor.x, anchor.y, hierarchySizes().cellMenuWidth, listOf(listOf(Unit to words)), onClose = { popover = null }, screenH = h) {
                        popover = Popover.HIERARCHY
                    }
                }
            }
            Popover.TIMELINE_HEIGHT -> MenuAbove(
                w, anchor.x, anchor.y, 300f, listOf(listOf(Unit to resetTimelineHeightLabel())), onClose = { popover = null },
                pad = Look.sizes.actionMenuPad, labelX = Look.sizes.actionLabelX,
            ) {
                popover = null
                s.resetTimelineHeight()
                vm.changed()
            }
            Popover.CURSOR_MENU -> CursorMenuPopover(s, vm, w, anchor.x, anchor.y, onInfo = { i, first ->
                markerIndex = i
                pendingInfo = i to first
                popover = Popover.MARKER_INFO
            }) { popover = null }
            Popover.MARKER_INFO -> {
                val i = markerIndex
                if (i == null) {
                    popover = null
                } else if (pendingInfo == null) {
                    MarkerInfoPopover(s, vm, w, markerAnchor.x, markerAnchor.y, i, onColour = { x, y ->
                        if (s.editMarkerColour(i)) {
                            markerBack = i
                            popover = Popover.COLOUR
                            anchor = Offset(x, y)
                            vm.changed()
                        }
                    }) { popover = null }
                }
            }
            Popover.EFFECT_MENU -> {
                val m = effectMenu
                if (m == null) popover = null else EffectMenuPopover(s, vm, h, m.first, m.second, anchor.x, anchor.y) { popover = null }
            }
            Popover.BRUSHES -> BrushLibraryPopover(s, vm, w, h, anchor.y) { popover = null }
            Popover.LIQUIFY -> LiquifyPopover(s, vm, w, h, anchor.y) { popover = null }
            Popover.SCALING_MODES -> ScalingModeList(s, vm, w, anchor.x, anchor.y) { popover = null }
            Popover.RESIZING_FILTERS -> ResizingFilterList(s, vm, w, anchor.x, anchor.y) { popover = null }
            Popover.SELECTION_MODES -> SelectionModeList(s, vm, w, anchor.x, anchor.y) { popover = null }
            Popover.SELECTION_MORE -> SelectionMoreMenu(s, vm, w, anchor.x, anchor.y, onSoftEdge = { popover = Popover.SOFT_EDGE }) { popover = null }
            Popover.SOFT_EDGE -> SoftEdgePopover(s, vm, w) { popover = null }
            Popover.ADD_SHAPE -> AddShapePopover(s, vm, w, h, anchor.y) { popover = null }
            Popover.PATH_MODES -> PathModeList(s, vm, w, anchor.x, anchor.y) { popover = null }
            null -> {
                TransformMenuPopover(s, vm, w)
                TextMenuPopover(s, vm, w)
            }
        }
        sliderPreview?.let { at -> SliderPreviewPopover(s, vm, w, at) { sliderPreview = null } }
        val scalingAsk = remember(version) { s.scalingPrompt() }
        if (scalingAsk != null) {
            Alert(w, h, scalingAsk.title, scalingAsk.message, listOf("Cancel" to false, scalingAsk.confirm to true)) { choice ->
                s.answerScalingPrompt(choice == 1)
                vm.changed()
            }
        }
        SoundLayer(s, vm, version, w, h, addAudio) { addAudio = false }
        MediaLayer(s, vm, w, h, addMedia) { addMedia = null }
        val warpAsk = remember(version) { s.warpPrompt() }
        if (warpAsk != null) {
            val buttons = mutableListOf("Cancel" to false, "Add Effect" to true)
            if (warpAsk.editContents) buttons.add("Edit Layer Contents" to true)
            Alert(w, h, warpAsk.title, warpAsk.message, buttons) { choice ->
                s.answerWarpPrompt(
                    when (choice) {
                        1 -> io.github.artcraftandroid.tooncraft.core.WarpAnswer.ADD_EFFECT
                        2 -> io.github.artcraftandroid.tooncraft.core.WarpAnswer.EDIT_LAYER_CONTENTS
                        else -> io.github.artcraftandroid.tooncraft.core.WarpAnswer.CANCEL
                    },
                )
                vm.changed()
            }
        }
        val migrateAsk = remember(version) { s.migratePrompt() }
        if (migrateAsk != null) {
            Alert(w, h, migrateAsk.title, migrateAsk.message, listOf("Cancel" to false, migrateAsk.confirm to false)) { choice ->
                s.answerMigratePrompt(choice == 1)
                vm.changed()
            }
        }
        val curvesAlert = remember(version) { s.curvesAlert() }
        if (curvesAlert != null) {
            Alert(w, h, curvesAlert, "", listOf("OK" to false)) {
                s.dismissCurvesAlert()
                vm.changed()
            }
        }
        val lockedAsk = remember(version) { s.lockedGroupPrompt() }
        if (lockedAsk != null) {
            Alert(w, h, lockedAsk.title, lockedAsk.message, listOf("Cancel" to false, lockedAsk.confirm to true)) { choice ->
                s.answerLockedGroupPrompt(choice == 1)
                vm.changed()
            }
        }
        val settingsTab = vm.settingsTab
        if (settingsTab != null) SettingsSheet(s, vm, w, h, settingsTab, vm.settingsToFill) { vm.settingsTab = null }
        val libraryPicker = rememberSystemLibraryPicker { files -> takeLibraryFiles(s, vm, files) }
        if (vm.clipLibrary) ClipLibrarySheet(s, vm, w, h, libraryPicker) { vm.closeLibrary() }
        val brushEditor = remember(version) { s.brushEditor() }
        if (brushEditor != null) BrushEditorScreen(s, vm, brushEditor, w, h)
        if (vm.exporting) ExportScreen(s, vm, w, h) {
            vm.exporting = false
            vm.changed()
        }
        // an import's progress sheet over all of it
        ImportLayer(s, vm, w, h) { vm.closeLibrary() }
    }
}

@Composable
private fun TopBar(
    s: Session,
    vm: CanvasViewModel,
    w: Float,
    tools: ToolState,
    labels: Boolean,
    onLabels: () -> Unit,
    onMenu: () -> Unit,
    onFullscreen: () -> Unit,
    onFillMore: () -> Unit,
    onScalingModes: (Float, Float) -> Unit,
    onResizingFilters: (Float, Float) -> Unit,
    onSelectionModes: (Float, Float) -> Unit,
    onSelectionMore: (Float, Float) -> Unit,
    onPathModes: (Float, Float) -> Unit,
    onSliderPress: (Boolean, Float, Float, Float) -> Unit,
    onSliderLift: (Boolean, BarSliderLift) -> Unit,
) {
    val t = Look.theme
    val z = Look.sizes
    if (w > z.wideScreen) {
        // wide: the menu's first items as words, where the core puts them
        for (word in wideBarWords()) {
            val text = word.label
            At(word.x, 0f, word.width, z.topBar) {
                Box(Modifier.fillMaxSize().clickable {
                    when (text) {
                        "Actions" -> onMenu()
                        "Projects" -> vm.toProjects()
                        "Library" -> vm.openLibrary()
                    }
                }, contentAlignment = Alignment.Center) {
                    Label(text, 16f, rgb(t.icon))
                }
            }
        }
    } else {
        At(0f, 0f, z.button, z.button) { IconButton(Icon.BURGER, modifier = Modifier.fillMaxSize(), onClick = onMenu) }
    }
    At(w - z.fullscreen - z.fullscreenInset, z.fullscreenInset, z.fullscreen, z.fullscreen) {
        Canvas(Modifier.fillMaxSize().clickable(onClick = onFullscreen)) { drawIcon(Icon.FULLSCREEN, rgb(t.foreground).copy(alpha = 0.2f)) }
    }
    // no tool in hand (put down for an effect): no options
    if (tools.resting) return
    if (tools.tool == io.github.artcraftandroid.tooncraft.core.Tool.POINTER) {
        TransformOptions(s, vm, w, onScalingModes, onResizingFilters)
        return
    }
    if (tools.tool == io.github.artcraftandroid.tooncraft.core.Tool.SELECTION) {
        SelectionOptions(s, vm, w, onSelectionModes, onSelectionMore)
        return
    }
    if (tools.tool == io.github.artcraftandroid.tooncraft.core.Tool.PATH) {
        PathOptions(s, vm, w, onPathModes)
        return
    }
    if (!tools.tool.hasOptions()) return
    val fill = tools.tool == io.github.artcraftandroid.tooncraft.core.Tool.FILL
    // narrow or wide (a screen wider than the reference's portrait): the core's sizes and gaps
    val bl = remember(w) { barLooks(w) }
    val sw = bl.sliderWidth
    val strengthRight = w - z.fullscreen - z.fullscreenInset - 23f
    // the fill tool's More sits where the strength slider ends, its Threshold slider before it
    val moreW = bl.moreWidth
    val strengthLeft = if (fill) strengthRight - moreW else strengthRight - sw
    val sizeLeft = if (fill) strengthLeft - bl.moreGap - sw else strengthLeft - bl.sliderGap - sw
    val names = if (fill) listOf("Threshold", "More") else listOf("Size", "Strength")
    val secondW = if (fill) moreW else sw
    val drop = if (labels) z.labelsSliderDrop else 0f
    // the smudge tool's Liquify button before the sliders, on a pixel layer
    val liquifyButton = remember(vm.version) { s.liquifyButton() }
    val liquifyShown = tools.tool == io.github.artcraftandroid.tooncraft.core.Tool.SMUDGE && liquifyButton.shown
    // the brush's or eraser's Edit Shape button there, after a stroke Shape Assist made a shape of
    val editShape = remember(vm.version) { s.editShapeButton() }
    val editShapeShown = editShape.shown &&
        (tools.tool == io.github.artcraftandroid.tooncraft.core.Tool.BRUSH || tools.tool == io.github.artcraftandroid.tooncraft.core.Tool.ERASER)
    val firstLeft = if (liquifyShown || editShapeShown) liquifyOptionLeft(w, w) else sizeLeft
    if (labels) {
        val tabLeft = firstLeft - bl.tabBefore
        Canvas(Modifier.offset((tabLeft - 10f).dp, 0.dp).size((w - z.sideBar - tabLeft + 10f).dp, (z.topBar + z.labelsTab).dp).blockTouches()) {
            val u = density
            val fill = rgb(t.background2)
            drawRoundRect(fill, topLeft = Offset(10f * u, 0f), size = Size(size.width - 10f * u, size.height), cornerRadius = CornerRadius(18f * u))
            drawRect(fill, topLeft = Offset(10f * u, 0f), size = Size(size.width - 10f * u, size.height / 2))
            drawRect(fill, topLeft = Offset(size.width / 2, 0f), size = Size(size.width / 2, size.height))
            // the concave corner joining the bar
            val r = 10f * u
            val top = z.topBar * u
            drawPath(
                Path().apply {
                    moveTo(0f, top)
                    lineTo(r, top)
                    lineTo(r, top + r)
                    arcTo(androidx.compose.ui.geometry.Rect(Offset(-r, top), Size(2 * r, 2 * r)), 0f, -90f, false)
                    close()
                },
                fill,
            )
        }
        At(sizeLeft, z.labelsTextY - 12f, sw, 24f) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Label(names[0], bl.labelSize, rgb(t.foreground), semibold = bl.labelSemibold) } }
        At(strengthLeft, z.labelsTextY - 12f, secondW, 24f) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Label(names[1], bl.labelSize, rgb(t.foreground), semibold = bl.labelSemibold) } }
    }
    if (fill) {
        At(sizeLeft, drop, sw, z.topBar) {
            BarSlider(tools.threshold, Modifier.fillMaxSize()) {
                s.setFillThreshold(it)
                vm.changed()
            }
        }
        At(strengthLeft, drop, moreW, z.topBar) {
            Canvas(Modifier.fillMaxSize().clickable(onClick = onFillMore)) { drawIcon(Icon.MORE, rgb(t.foreground)) }
        }
    } else {
        // each opens its preview while held (kept after a tap on the knob)
        At(sizeLeft, drop, sw, z.topBar) {
            BarSlider(
                tools.size,
                Modifier.fillMaxSize(),
                onPress = { onSliderPress(false, sizeLeft, drop + z.topBar, sw) },
                onLift = { onSliderLift(false, it) },
            ) {
                s.setBrushSize(it)
                vm.changed()
            }
        }
        At(strengthLeft, drop, sw, z.topBar) {
            BarSlider(
                tools.strength,
                Modifier.fillMaxSize(),
                onPress = { onSliderPress(true, strengthLeft, drop + z.topBar, sw) },
                onLift = { onSliderLift(true, it) },
            ) {
                s.setBrushStrength(it)
                vm.changed()
            }
        }
        if (liquifyShown) LiquifyButton(s, vm, w, drop, labels) {}
        if (editShapeShown) EditShapeButton(s, vm, w, drop)
    }
    At(firstLeft - bl.arrowBefore - 12.5f, (z.topBar - 38f) / 2f, 25f, 38f) {
        Canvas(Modifier.fillMaxSize().clickable(onClick = onLabels)) {
            val c = center
            val u = density
            val p = if (labels) {
                Path().apply {
                    moveTo(c.x - 5.5f * u, c.y - 2.5f * u)
                    lineTo(c.x + 5.5f * u, c.y - 2.5f * u)
                    lineTo(c.x, c.y + 5f * u)
                    close()
                }
            } else {
                Path().apply {
                    moveTo(c.x - 5f * u, c.y - 5.5f * u)
                    lineTo(c.x + 5f * u, c.y)
                    lineTo(c.x - 5f * u, c.y + 5.5f * u)
                    close()
                }
            }
            drawPath(p, rgb(t.icon))
        }
    }
}

/** Whether the tool shows options in the top bar: the brush tools' sliders, the fill tool's Threshold and More. */
private fun io.github.artcraftandroid.tooncraft.core.Tool.hasOptions(): Boolean =
    hasBrush() || this == io.github.artcraftandroid.tooncraft.core.Tool.FILL

private fun io.github.artcraftandroid.tooncraft.core.Tool.hasBrush(): Boolean = when (this) {
    io.github.artcraftandroid.tooncraft.core.Tool.BRUSH,
    io.github.artcraftandroid.tooncraft.core.Tool.ERASER,
    io.github.artcraftandroid.tooncraft.core.Tool.SMUDGE,
    -> true
    else -> false
}

/**
 * The top bar's slider: a 4-unit track filled left of a 30-unit thumb. A press on the knob holds it
 * where taken, elsewhere it jumps there; up or down from the track it moves finer; let go, the
 * lift's last moment is dropped (the core's grip). [onPress] and [onLift] say when it is taken and
 * how it was let go.
 */
/**
 * Procreate-style vertical capsule slider for Brush Size and Opacity/Strength inside the left dock.
 */
@Composable
fun VerticalBarSlider(
    value: Float,
    checkered: Boolean = false,
    modifier: Modifier,
    onPress: () -> Unit = {},
    onLift: (BarSliderLift) -> Unit = {},
    onChange: (Float) -> Unit,
) {
    val change by rememberUpdatedState(onChange)
    val pressed by rememberUpdatedState(onPress)
    val lifted by rememberUpdatedState(onLift)
    Canvas(
        modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val u = density
                val pad = 8f * u
                val usable = (size.height - 2f * pad).coerceAtLeast(1f)
                fun toVal(py: Float) = (1f - ((py - pad) / usable)).coerceIn(0f, 1f)
                down.consume()
                var current = toVal(down.position.y)
                change(current)
                pressed()
                val released = drag(down.id) {
                    current = toVal(it.position.y)
                    change(current)
                    it.consume()
                }
                lifted(BarSliderLift(current, released))
            }
        },
    ) {
        val u = density
        val pad = 8f * u
        val trackW = 5f * u
        val cx = size.width / 2f
        val topY = pad
        val bottomY = size.height - pad
        val trackH = (bottomY - topY).coerceAtLeast(1f)
        val v = value.coerceIn(0f, 1f)
        val knobY = bottomY - v * trackH

        drawRoundRect(
            color = if (checkered) Color(0x38FFFFFF) else Color(0x28FFFFFF),
            topLeft = Offset(cx - trackW / 2f, topY),
            size = Size(trackW, trackH),
            cornerRadius = CornerRadius(trackW / 2f),
        )

        val fillH = (bottomY - knobY).coerceAtLeast(0f)
        if (fillH > 0f) {
            drawRoundRect(
                color = if (checkered) Color(0xCCFFFFFF) else Color(0xB8FFFFFF),
                topLeft = Offset(cx - trackW / 2f, knobY),
                size = Size(trackW, fillH),
                cornerRadius = CornerRadius(trackW / 2f),
            )
        }

        val knobR = 6.5f * u
        drawCircle(Color.Black.copy(alpha = 0.35f), radius = knobR + u, center = Offset(cx, knobY + u))
        drawCircle(Color(0xFF14141A), radius = knobR, center = Offset(cx, knobY))
        drawCircle(Color.White, radius = knobR, center = Offset(cx, knobY), style = Stroke(width = 1.8f * u))
    }
}

@Composable
fun BarSlider(value: Float, modifier: Modifier, onPress: () -> Unit = {}, onLift: (BarSliderLift) -> Unit = {}, onChange: (Float) -> Unit) {
    val t = Look.theme
    val z = Look.sizes
    val change by rememberUpdatedState(onChange)
    val pressed by rememberUpdatedState(onPress)
    val lifted by rememberUpdatedState(onLift)
    val now by rememberUpdatedState(value)
    val growth by rememberUpdatedState(LocalTouchGrowth.current)
    Canvas(
        modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val pen = down.type == PointerType.Stylus
                val u = density
                val width = size.width / u
                val middle = size.height / u / 2f
                var grip = barSliderGrip(width, now, down.position.x / u, down.position.y / u - middle, nowSeconds(), growth)
                down.consume()
                change(grip.t)
                pressed()
                val released = drag(down.id) {
                    grip = barSliderFollow(grip, width, it.position.x / u, it.position.y / u - middle, nowSeconds())
                    change(grip.t)
                    it.consume()
                }
                if (released) {
                    val lift = barSliderLift(grip, nowSeconds(), pen)
                    if (lift.value != grip.t) change(lift.value)
                    lifted(lift)
                } else {
                    lifted(BarSliderLift(grip.t, false))
                }
            }
        },
    ) {
        val u = density
        val half = z.sliderThumb / 2f * u
        val y = size.height / 2
        val track = z.sliderTrack * u
        val x = barSliderKnobX(size.width / u, value.coerceIn(0f, 1f)) * u
        drawRoundRect(rgb(t.sliderTrack), topLeft = Offset(0f, y - track / 2), size = Size(size.width, track), cornerRadius = CornerRadius(track / 2))
        drawRoundRect(rgb(t.sliderFill), topLeft = Offset(0f, y - track / 2), size = Size(x, track), cornerRadius = CornerRadius(track / 2))
        drawCircle(Color.Black.copy(alpha = 0.16f), radius = half, center = Offset(x, y + u))
        drawCircle(rgb(t.sliderFill), radius = half, center = Offset(x, y))
    }
}

@Composable
private fun RightBar(
    s: Session,
    vm: CanvasViewModel,
    w: Float,
    tools: ToolState,
    properties: Boolean?,
    layersOpen: Boolean,
    propertiesOpen: Boolean,
    onLayers: () -> Unit,
    onProperties: () -> Unit,
    onColour: () -> Unit,
) {
    val t = Look.theme
    val z = Look.sizes
    val x = w - z.sideBar
    At(x, z.topBar, z.button, z.button) {
        // a path layer's gradient: its colours evenly spaced across the disc
        val stops = remember(vm.version) { s.wellGradient(true) }
        Canvas(Modifier.fillMaxSize().clickable(onClick = onColour)) {
            if (stops.isEmpty()) drawCircle(rgb(tools.colour), radius = 15f * density) else gradientWell(stops, 15f * density)
            drawCircle(Color(0xFF707070), radius = 15f * density, style = androidx.compose.ui.graphics.drawscope.Stroke(width = density))
        }
    }
    At(x, z.topBar + z.button, z.button, z.button) { IconButton(Icon.LAYERS, on = layersOpen, modifier = Modifier.fillMaxSize(), onClick = onLayers) }
    At(x, z.topBar + 2 * z.button, z.button, z.button) { IconButton(Icon.PROPERTIES, on = propertiesOpen, modifier = Modifier.fillMaxSize(), onClick = onProperties) }
    // the trash: the effect selected in the open Properties panel, else the drawing
    val trashShown = remember(vm.version, properties) { s.trashShown(properties) }
    if (trashShown) {
        At(x, z.topBar + 3 * z.button, z.button, z.button) {
            IconButton(Icon.TRASH, modifier = Modifier.fillMaxSize()) {
                s.trash(properties)
                vm.changed()
            }
        }
    }
    // with a selection, the button letting it go, below the trash
    val selected = remember(vm.version) { s.hasSelection() }
    if (selected) {
        At(x, z.topBar + (if (trashShown) 4 else 3) * z.button, z.button, z.button) {
            IconButton(Icon.CLEAR_SELECTION, modifier = Modifier.fillMaxSize()) {
                s.clearSelection()
                vm.changed()
            }
        }
    }
    At(x, z.topBar + z.undoY, z.button, z.button) {
        IconButton(Icon.UNDO, enabled = tools.canUndo, modifier = Modifier.fillMaxSize()) {
            s.undo()
            vm.changed()
        }
    }
    At(x, z.topBar + z.redoY, z.button, z.button) {
        IconButton(Icon.REDO, enabled = tools.canRedo, modifier = Modifier.fillMaxSize()) {
            s.redo()
            vm.changed()
        }
    }
}

/** A popover's card: the panel colour, a thin edge, corners 14. */
fun Modifier.popoverCard(): Modifier =
    background(GlassSurfaceElevated, RoundedCornerShape(16.dp)).border(1.dp, GlassBorder, RoundedCornerShape(16.dp))

/**
 * A popover's arrow beside its card: its tip at ([tipX], [tipY]), [depth] deep, its base [half] each way on the card's
 * side; pointing left (the card right of its source) or right ([pointsRight]: the card left of it).
 */
@Composable
fun SideArrow(tipX: Float, tipY: Float, depth: Float, half: Float, pointsRight: Boolean) {
    val t = Look.theme
    val across = depth + 1.5f
    At(if (pointsRight) tipX - across else tipX, tipY - half, across, 2 * half) {
        Canvas(Modifier.fillMaxSize()) {
            val (base, tip) = if (pointsRight) 0f to size.width else size.width to 0f
            val p = Path().apply {
                moveTo(base, 0f)
                lineTo(tip, size.height / 2)
                lineTo(base, size.height)
                close()
            }
            drawPath(p, rgb(t.background3))
            val edge = if (pointsRight) base + density else base - density
            drawLine(rgb(t.popoverBorder), Offset(edge, 0f), Offset(tip, size.height / 2), density)
            drawLine(rgb(t.popoverBorder), Offset(tip, size.height / 2), Offset(edge, size.height), density)
        }
    }
}

/** Taps outside a popover close it; taps on it stay with it. */
@Composable
fun Scrim(onClose: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Box(Modifier.fillMaxSize().clickable(interactionSource = source, indication = null, onClick = onClose))
}

/**
 * The editor's menu (the core's rows and card), hung by its arrow under the burger, or on a wide
 * screen ([w] across) under Actions, without Projects and Library: each row's icon and label.
 */
@Composable
private fun MenuPopover(words: GuideMenu, w: Float, plugins: List<Pair<String, () -> Unit>>, onPick: (String) -> Unit, onClose: () -> Unit) {
    val t = Look.theme
    val z = Look.sizes
    Scrim(onClose)
    val wide = w > z.wideScreen
    val tipX = if (wide) wideBarWords().last().let { it.x + it.width / 2f } else z.button / 2f
    val tip = Offset(tipX, z.topBar)
    // the plugins' rows after the app's own, a group of their own
    val own = editorMenu(wide).size
    val rows = io.github.artcraftandroid.tooncraft.core.editorMenuWith(wide, plugins.map { it.first })
    val card = io.github.artcraftandroid.tooncraft.core.editorMenuCardWith(tip.x, tip.y, w, wide, plugins.size.toUInt())
    // the guides' and the ruler's rows say what a tap does now (the core's words)
    val shown = { item: String -> if (item == "Enable Guides") words.guides else if (item == "Enable Ruler") words.ruler else item }
    Box(Modifier.offset(card.x.dp, card.y.dp).size(card.width.dp, card.height.dp).popoverCard().blockTouches())
    val half = z.editorMenuArrowHalf
    At(tip.x - half, tip.y, 2 * half, card.y - tip.y + 1f) {
        Canvas(Modifier.fillMaxSize()) {
            val u = density
            val left = Offset(0f, size.height - 0.5f * u)
            val right = Offset(2 * half * u, size.height - 0.5f * u)
            val top = Offset(half * u, 0f)
            val path = Path().apply {
                moveTo(left.x, left.y)
                lineTo(top.x, top.y)
                lineTo(right.x, right.y)
                close()
            }
            drawPath(path, rgb(t.background3))
            drawLine(rgb(t.popoverBorder), left, top, u)
            drawLine(rgb(t.popoverBorder), top, right, u)
        }
    }
    var y = card.y + z.menuPad
    rows.forEachIndexed { i, row ->
        if (i > 0 && rows[i - 1].group != row.group) {
            Box(Modifier.offset(card.x.dp, (y + z.menuGap).dp).size(card.width.dp, 1.dp).background(rgb(t.separator)))
            y += 2 * z.menuGap + 1f
        }
        val top = y
        Box(
            Modifier.offset(card.x.dp, top.dp).size(card.width.dp, z.menuRow.dp).clickable {
                val plugin = plugins.getOrNull(i - own)
                if (plugin != null) {
                    plugin.second()
                    onClose()
                } else {
                    onPick(row.label)
                }
            },
        )
        At(card.x + z.editorMenuIconX - row.iconBox / 2f, top + z.menuRow / 2f - row.iconBox / 2f, row.iconBox, row.iconBox) {
            Canvas(Modifier.fillMaxSize()) { drawIcon(row.icon, rgb(t.menuLabel), rgb(t.background3)) }
        }
        At(card.x + z.editorMenuLabelX, top, card.width - z.editorMenuLabelX, z.menuRow) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) { Label(shown(row.label), z.editorMenuLabel, rgb(t.menuLabel)) }
        }
        y += z.menuRow
    }
}

@Composable
private fun FpsPopover(s: Session, vm: CanvasViewModel, w: Float, h: Float, tl: TimelineInfo, onClose: () -> Unit) {
    val t = Look.theme
    Scrim(onClose)
    val left = w - 310f
    val top = h - 50f - 80f - 14f
    Box(Modifier.offset(left.dp, top.dp).size(300.dp, 80.dp).popoverCard().blockTouches())
    At(left + 14f, top + 14f, 60f, 25f) { Label("FPS", 20f, rgb(t.foreground), semibold = true) }
    At(left + 300f - 14f - 40f, top + 14f, 40f, 25f) { Label(tl.fps.toString(), 18f, rgb(t.foreground)) }
    val change by rememberUpdatedState { v: Float ->
        s.setFps((1f + v * 59f).let { kotlin.math.round(it) }.toInt().toUInt())
        vm.changed()
    }
    At(left + 14f, top + 40f, 300f - 28f, 30f) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(Unit) {
                fun at(x: Float) = (x / size.width).coerceIn(0f, 1f)
                awaitEachGesture {
                    val down = awaitFirstDown()
                    change(at(down.position.x))
                    drag(down.id) {
                        change(at(it.position.x))
                        it.consume()
                    }
                }
            },
        ) {
            val u = density
            val y = size.height / 2
            val x = size.width * (tl.fps.toFloat() - 1f) / 59f
            drawRoundRect(rgb(t.cardTrack), topLeft = Offset(0f, y - 2 * u), size = Size(size.width, 4 * u), cornerRadius = CornerRadius(2 * u))
            drawRoundRect(rgb(t.sliderFill), topLeft = Offset(0f, y - 2 * u), size = Size(x, 4 * u), cornerRadius = CornerRadius(2 * u))
            drawCircle(rgb(t.sliderFill), radius = 6 * u, center = Offset(x, y))
        }
    }
}

/** The breadcrumb while a symbol is open: the clip it was entered from, an arrow, the symbol's
 *  name; a press on its left half goes back (dimming the name while held). */
@Composable
private fun Crumb(s: Session, vm: CanvasViewModel, path: SymbolPath) {
    val t = Look.theme
    val z = Look.sizes
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current.density
    val style = TextStyle(fontSize = units(z.crumbLabel), fontFamily = Look.family)
    val wide = { text: String -> measurer.measure(text, style).size.width / density }
    val l = crumbLayout(wide(path.parent), wide(path.current))
    var held by remember { mutableStateOf(false) }
    val label = rgb(t.foreground).copy(alpha = 0.7f)
    Box(
        Modifier.offset(z.crumbX.dp, z.crumbY.dp).size(l.width.dp, z.crumbHeight.dp)
            .background(rgb(t.background4).copy(alpha = 0.92f), RoundedCornerShape(z.crumbRadius.dp)).blockTouches(),
    )
    val name: @Composable (String, Float, Float, Color) -> Unit = { text, x, w, colour ->
        At(z.crumbX + x, z.crumbY, w, z.crumbHeight) {
            Box(Modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.CenterStart) { Label(text, z.crumbLabel, colour) }
        }
    }
    name(path.parent, l.arrowX - l.parentWidth - 12f, l.parentWidth, label.copy(alpha = if (held) 0.35f else 0.7f))
    At(z.crumbX + l.arrowX + z.crumbArrow / 2f - 1.5f * z.crumbArrow, z.crumbY + z.crumbHeight / 2f - 1.5f * z.crumbArrow, 3f * z.crumbArrow, 3f * z.crumbArrow) {
        Canvas(Modifier.fillMaxSize()) { drawIcon(Icon.DISCLOSURE_CLOSED, label, rgb(t.background4)) }
    }
    name(path.current, l.currentX, l.currentWidth, label)
    At(z.crumbX, z.crumbY, l.arrowX + z.crumbArrow / 2f, z.crumbHeight) {
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        held = true
                        tryAwaitRelease()
                        held = false
                    },
                    onTap = { if (s.leaveSymbol()) vm.changed() },
                )
            },
        )
    }
}

/**
 * The keyboard's height (pixels) as it will be once it has come up or gone (the inset its animation
 * ends at, as the system tells the keyboard's end frame), so the editor moves with it in one go.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun keyboardComing(units: androidx.compose.ui.unit.Density): Int =
    androidx.compose.foundation.layout.WindowInsets.imeAnimationTarget.getBottom(units)

/** A notice over the top of the canvas: whole for the core's hold time, then fading over its own
 *  time on the system's ease in and out; [count] tells one notice from the next of the same words. */
/** Over the editor while leaving it waits on its save: takes every touch; once [shown], says it is saving, where notices show. */
@Composable
private fun LeavingBox(shown: Boolean) {
    val t = Look.theme
    val z = Look.sizes
    val text = remember { io.github.artcraftandroid.tooncraft.core.leavingNotice().text }
    Box(Modifier.fillMaxSize().blockTouches())
    if (!shown) return
    Box(Modifier.fillMaxWidth().offset(0.dp, (z.topBar + z.noticeY - z.noticeHeight / 2f).dp), contentAlignment = Alignment.TopCenter) {
        Box(
            Modifier.height(z.noticeHeight.dp)
                .background(rgb(t.background0), RoundedCornerShape(z.noticeRadius.dp))
                .padding(horizontal = z.noticePadding.dp),
            contentAlignment = Alignment.Center,
        ) { Label(text, z.noticeText, rgb(t.foreground)) }
    }
}

@Composable
private fun NoticeBox(n: Notice, count: Int, onGone: () -> Unit) {
    val t = Look.theme
    val z = Look.sizes
    val fade = remember(count) { Animatable(1f) }
    LaunchedEffect(count) {
        val c = noticeEase()
        fade.animateTo(
            0f,
            tween(
                (n.fadeSeconds * 1000f).toInt(),
                delayMillis = (n.holdSeconds * 1000f).toInt(),
                easing = CubicBezierEasing(c[0], c[1], c[2], c[3]),
            ),
        )
        onGone()
    }
    Box(Modifier.fillMaxWidth().offset(0.dp, (z.topBar + z.noticeY - z.noticeHeight / 2f).dp), contentAlignment = Alignment.TopCenter) {
        Box(
            Modifier.height(z.noticeHeight.dp)
                .background(rgb(t.background0).copy(alpha = fade.value), RoundedCornerShape(z.noticeRadius.dp))
                .padding(horizontal = z.noticePadding.dp),
            contentAlignment = Alignment.Center,
        ) { Label(n.text, z.noticeText, rgb(t.foreground).copy(alpha = fade.value)) }
    }
}
