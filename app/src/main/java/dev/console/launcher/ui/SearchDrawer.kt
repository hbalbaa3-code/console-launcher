package dev.console.launcher.ui

import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.layout.heightIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.text.style.TextAlign
import dev.console.launcher.data.AppEntry
import dev.console.launcher.data.Command
import dev.console.launcher.data.Commands
import dev.console.launcher.data.Calls
import dev.console.launcher.data.Enter
import dev.console.launcher.data.EnterTarget
import dev.console.launcher.data.PhoneEntry
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import dev.console.launcher.data.SysAction
import dev.console.launcher.data.SystemActions
import dev.console.launcher.data.frequentKeys
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.console.launcher.data.AppIndex
import dev.console.launcher.data.LayoutState
import dev.console.launcher.data.Search
import dev.console.launcher.ui.theme.LocalType
import dev.console.launcher.ui.theme.Palette
import dev.console.launcher.ui.theme.glow
import dev.console.launcher.ui.theme.Shapes
import kotlinx.coroutines.launch
import dev.console.launcher.i18n.tr

@Composable
fun SearchDrawer(vm: LauncherViewModel, index: AppIndex, layout: LayoutState) {
    AnimatedVisibility(
        visible = vm.drawerOpen,
        enter = fadeIn(MotionSpec.fast()) + slideInVertically(MotionSpec.enter()) { it / 12 },
        exit = fadeOut(MotionSpec.exit()) + slideOutVertically(MotionSpec.exit()) { it / 16 },
    ) {
        val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
        androidx.compose.runtime.CompositionLocalProvider(LocalThumbFlip provides thumbFlip(layout.hand != "left", rtl, layout.thumbList)) {
            DrawerContent(vm, index, layout)
        }
    }
}

@Composable
private fun DrawerContent(vm: LauncherViewModel, index: AppIndex, layout: LayoutState) {
    val type = LocalType.current
    val haptics = rememberHaptics()
    val view = LocalView.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val query = vm.query
    val pick = vm.pickTarget
    val command = remember(query) { Commands.parse(query) ?: Commands.implicit(query) }
    // "call …" still lists apps below the contacts, so an app named "Call Recorder" stays reachable.
    val ranked = remember(query, index, layout.launchCounts, layout.hiddenApps, command) {
        if (command != null && command !is Command.Call) emptyList()
        else Search.filterScored(Search.visible(index.apps, layout.hiddenApps, query), query, layout.launchCounts)
    }
    val results = remember(ranked) { ranked.map { it.second } }
    // Settings shortcuts and the web fallback: actions, listed after the apps.
    val actions = remember(query, command) {
        if (command != null || pick != null) emptyList() else SystemActions.match(query)
    }
    // A bare number ("0100 12…"): whose it is, and the dialer. Not a web search.
    val numberQuery = query.trim().takeIf { command == null && pick == null && Calls.isNumberQuery(it) }
    val webQuery = query.trim().takeIf { command == null && pick == null && numberQuery == null && it.length >= 2 }
    // Empty prompt: the apps used most lately, above the full list.
    val recents = remember(query, layout.frecency, layout.hiddenApps, index) {
        if (query.isNotEmpty()) emptyList()
        else layout.frequentKeys().asSequence().mapNotNull { index.resolve(it) }.filter { it.key !in layout.hiddenApps }.distinctBy { it.key }.take(4).toList()
    }
    val ctx = androidx.compose.ui.platform.LocalContext.current

    // ---- call X ------------------------------------------------------------------------
    val callCmd = command as? Command.Call
    var contactsRev by remember { mutableIntStateOf(0) }
    var contacts by remember { mutableStateOf<List<PhoneEntry>>(emptyList()) }
    val canReadContacts = remember(contactsRev) { Calls.canReadContacts(ctx) }
    val wantsContacts = callCmd != null || numberQuery != null
    LaunchedEffect(wantsContacts, contactsRev) {
        if (wantsContacts && canReadContacts && contacts.isEmpty()) contacts = Calls.load(ctx)
    }
    val callingCode = remember { Calls.homeCallingCode(ctx) }
    val contactsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { contactsRev++ }
    var pendingNumber by remember { mutableStateOf<String?>(null) }
    val callPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        pendingNumber?.let { if (vm.placeCall(it, direct = granted)) haptics.confirm() }
        pendingNumber = null
    }
    val callRanked = remember(callCmd, contacts) {
        val t = callCmd?.target.orEmpty()
        when {
            t.isEmpty() -> emptyList()
            Calls.isNumber(t) -> Calls.matchNumber(contacts, t, callingCode).map { Search.CONTAINS to it }
            else -> Calls.matchRanked(contacts, t)
        }
    }
    val callMatches = remember(callRanked) { callRanked.map { it.second } }
    val numberMatches = remember(numberQuery, contacts) {
        numberQuery?.let { Calls.matchNumber(contacts, it, callingCode) } ?: emptyList()
    }

    fun call(number: String) {
        if (Calls.canCall(ctx)) {
            if (vm.placeCall(number, direct = true)) haptics.confirm() else haptics.reject()
        } else {
            // First call ever: ask once. If refused, every later call opens the dialer instead.
            pendingNumber = number
            callPermission.launch(android.Manifest.permission.CALL_PHONE)
        }
    }

    /** The dialer with the number filled in; nothing is called until you press call there. */
    fun dial(number: String) {
        if (vm.placeCall(number, direct = false)) haptics.confirm() else haptics.reject()
    }

    fun runAction(a: SysAction) {
        haptics.confirm()
        if (a.id.startsWith("console:")) a.id.split(':').let { (_, group, row) -> vm.openSettingsAt(group, row) }
        else if (a.id == "console") vm.openSettings()
        else if (a.id == "qibla") vm.openQibla() else {
            dev.console.launcher.ui.SystemShortcuts.open(ctx, a.id)
            vm.closeDrawerSoon()
        }
    }

    // Text + cursor live here so a prefix pill or a command reset puts the cursor at the end.
    var field by remember { mutableStateOf(TextFieldValue(query, TextRange(query.length))) }
    if (field.text != query) field = TextFieldValue(query, TextRange(query.length))

    fun run(cmd: Command) {
        if (vm.runCommand(cmd)) haptics.confirm() else haptics.reject()
    }

    // Keyboard up on the first frame.
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { focus.requestFocus() }
        keyboard?.show()
    }
    LaunchedEffect(query) { if (listState.firstVisibleItemIndex > 0) listState.scrollToItem(0) }

    // Dragging the list (by finger, not programmatically) puts the keyboard away.
    val hideOnDrag = remember(keyboard) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y != 0f) keyboard?.hide()
                return Offset.Zero
            }
        }
    }

    fun activate(app: AppEntry, bounds: BoundsRef?) {
        if (pick != null) {
            haptics.confirm()
            vm.assignPicked(app)
        } else {
            val (rect, options) = launchArgs(view, bounds?.value)
            if (vm.launch(app, rect, options)) haptics.confirm() else haptics.reject()
        }
    }

    val enter = Enter.choose(
        query = query,
        isCall = callCmd != null,
        isCommand = command != null,
        topAppTier = ranked.firstOrNull()?.first,
        isNumber = numberQuery != null,
        hasActions = actions.isNotEmpty(),
        hasWeb = webQuery != null,
    )

    /** Enter runs [enter] (see [Enter.choose]); the same value puts the ↵ on one row. */
    fun submit() {
        val app = ranked.firstOrNull()
        when (enter) {
            EnterTarget.CALL -> {
                val target = callCmd?.target.orEmpty()
                // Enter rings straight away only for a full number or one clear contact with one
                // number; anything less certain opens the dialer filled in, so a weak match or a
                // half-typed number never rings anyone by itself.
                val direct = Calls.directTarget(callRanked)
                when {
                    Calls.isNumber(target) -> if (Calls.isFullNumber(target)) call(target) else dial(target)
                    direct != null -> call(direct.number)
                    callMatches.isNotEmpty() -> dial(callMatches.first().number)
                    !canReadContacts && target.isNotEmpty() -> contactsPermission.launch(android.Manifest.permission.READ_CONTACTS)
                    else -> haptics.reject()
                }
            }
            EnterTarget.COMMAND -> command?.let { run(it) }
            EnterTarget.APP -> app?.let { activate(it.second, null) }
            EnterTarget.DIAL -> numberQuery?.let { dial(it) }
            EnterTarget.ACTION -> actions.firstOrNull()?.let { runAction(it) }
            EnterTarget.WEB -> webQuery?.let { run(Command.Web(it)) }
            EnterTarget.NONE -> haptics.reject()
        }
    }

    // Auto-launch: an ordinary query that leaves exactly one *strong* match (see
    // Search.uniqueStrongMatch). At most once per drawer opening; any keystroke inside the
    // grace period restarts this effect, which cancels the pending launch.
    var autoLaunched by remember { mutableStateOf(false) }
    LaunchedEffect(query, ranked, layout.autoLaunch, pick) {
        if (autoLaunched || !layout.autoLaunch || pick != null || command != null || actions.isNotEmpty()) return@LaunchedEffect
        val target = Search.uniqueStrongMatch(ranked, query) ?: return@LaunchedEffect
        kotlinx.coroutines.delay(180) // let a fast typist finish the word
        autoLaunched = true
        activate(target, null)
    }


    Column(
        Modifier
            .fillMaxSize()
            .blockTouchesBelow()
            .pane(tr("Search apps and commands"))
            .background(Palette.Canvas)
            .systemBarsPadding()
            .imePadding()
            .padding(horizontal = 16.dp),
    ) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val showRail = query.isEmpty() && results.size > 20
            val railLeft = layout.hand == "left"
            // The list grows up from the prompt (reverseLayout): what you reach for first
            // (the command, the best match, RECENT) sits right above the thumb. Items are
            // emitted nearest-first, so each header comes after the rows it heads.
            var bubble by remember { mutableStateOf<Char?>(null) }
            val browsing = query.isEmpty()
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().nestedScroll(hideOnDrag),
                contentPadding = PaddingValues.Absolute(
                    top = 12.dp,
                    right = if (showRail && !railLeft) 38.dp else 0.dp,
                    left = if (showRail && railLeft) 38.dp else 0.dp,
                ),
                reverseLayout = true,
                verticalArrangement = Arrangement.Bottom,
            ) {
                if (callCmd != null) {
                    val t = callCmd.target
                    when {
                        t.isEmpty() -> item(key = "call:hint") {
                            ActionRow(glyph = "☎", label = tr("type a name or a number…"), tag = tr("CALL"), enterTarget = false, onClick = {})
                        }
                        Calls.isNumber(t) -> {
                            item(key = "call:number") {
                                ActionRow(glyph = "☎", label = tr("CALL {0}", t), tag = tr("PHONE"), enterTarget = true, onClick = { call(t) })
                            }
                            itemsIndexed(callMatches, key = { i, c -> "call:n:$i:" + c.number }) { _, c ->
                                ActionRow(glyph = "☎", label = c.name + " · " + c.number, tag = c.label.uppercase(), enterTarget = false, onClick = { call(c.number) })
                            }
                        }
                        !canReadContacts -> item(key = "call:allow") {
                            ActionRow(
                                glyph = "☎",
                                label = tr("ALLOW CONTACTS TO CALL PEOPLE BY NAME · THEY STAY ON THE PHONE"),
                                tag = tr("ALLOW"),
                                enterTarget = true,
                                onClick = { contactsPermission.launch(android.Manifest.permission.READ_CONTACTS) },
                            )
                        }
                        callMatches.isEmpty() -> item(key = "call:none") {
                            ActionRow(glyph = "☎", label = tr("NO CONTACT MATCHES “{0}”", t), tag = tr("CALL"), enterTarget = false, onClick = {})
                        }
                        else -> itemsIndexed(callMatches, key = { i, c -> "call:$i:" + c.number }) { i, c ->
                            ActionRow(
                                glyph = "☎",
                                label = c.name + " · " + c.number,
                                tag = c.label.uppercase(),
                                enterTarget = i == 0,
                                onClick = { call(c.number) },
                            )
                        }
                    }
                    item(key = "h:call") { GroupHeader(tr("CALL"), callMatches.size.takeIf { it > 0 }) }
                } else if (command != null) {
                    item(key = "cmd") { CommandRow(command, onRun = { run(command) }) }
                }
                if (numberQuery != null) {
                    item(key = "num:dial") {
                        ActionRow(glyph = "#", label = tr("DIAL {0}", numberQuery), tag = tr("DIALER"), enterTarget = enter == EnterTarget.DIAL, onClick = { dial(numberQuery) })
                    }
                    itemsIndexed(numberMatches, key = { i, c -> "num:$i:" + c.number }) { _, c ->
                        ActionRow(glyph = "☎", label = c.name + " · " + c.number, tag = c.label.uppercase(), enterTarget = false, onClick = { call(c.number) })
                    }
                    if (!canReadContacts) {
                        item(key = "num:allow") {
                            ActionRow(
                                glyph = "☎",
                                label = tr("ALLOW CONTACTS TO PUT NAMES TO NUMBERS · THEY STAY ON THE PHONE"),
                                tag = tr("ALLOW"),
                                enterTarget = false,
                                onClick = { contactsPermission.launch(android.Manifest.permission.READ_CONTACTS) },
                            )
                        }
                    }
                    item(key = "h:number") { GroupHeader(tr("CONTACTS"), numberMatches.size.takeIf { it > 0 }) }
                }
                val withRecents = recents.isNotEmpty() && pick == null
                if (withRecents) {
                    items(recents, key = { "recent:" + it.key }) { app ->
                        DrawerRow(app = app, enterTarget = false, vm = vm, onActivate = { bounds -> activate(app, bounds) })
                    }
                    item(key = "h:recent") { GroupHeader(tr("RECENT")) }
                }
                // Browsing reads A to Z downwards, so it's emitted Z first; a search keeps the
                // best match nearest the prompt.
                val listed = if (browsing) results.asReversed() else results
                itemsIndexed(listed, key = { _, app -> app.key }) { i, app ->
                    DrawerRow(
                        app = app,
                        enterTarget = !browsing && i == 0 && enter == EnterTarget.APP,
                        vm = vm,
                        onActivate = { bounds -> activate(app, bounds) },
                    )
                }
                if (withRecents) item(key = "h:all") { GroupHeader(tr("ALL APPS"), results.size) }
                else if (query.isNotEmpty() && results.isNotEmpty()) item(key = "h:apps") { GroupHeader(tr("APPS"), results.size) }
                if (actions.isNotEmpty() || webQuery != null) {
                    itemsIndexed(actions, key = { _, a -> "act:" + a.id }) { i, a ->
                        ActionRow(
                            glyph = "⚙",
                            label = tr(a.label),
                            tag = if (a.id.startsWith("console")) tr("CONSOLE") else tr("SETTINGS"),
                            enterTarget = i == 0 && enter == EnterTarget.ACTION,
                            onClick = { runAction(a) },
                        )
                    }
                    if (webQuery != null) {
                        item(key = "act:web") {
                            ActionRow(
                                glyph = "⌕",
                                label = tr("SEARCH THE WEB FOR “{0}”", webQuery),
                                tag = tr("WEB"),
                                enterTarget = enter == EnterTarget.WEB,
                                onClick = { run(Command.Web(webQuery)) },
                            )
                        }
                    }
                    item(key = "h:actions") { GroupHeader(tr("ACTIONS")) }
                }
            }
            if (showRail) {
                val letters = remember(results) { results.map { it.section }.distinct() }
                LetterRail(
                    letters = letters,
                    onLetter = { letter ->
                        // Rows are emitted RECENT first, then Z to A: land on the letter's last
                        // app at the bottom, so the whole letter shows above it.
                        val below = if (recents.isNotEmpty() && pick == null) recents.size + 1 else 0
                        val last = results.indexOfLast { it.section == letter }
                        if (last >= 0) scope.launch { listState.scrollToItem(below + results.size - 1 - last) }
                    },
                    onActive = { bubble = it },
                    // The thumb's edge in both languages (SETTINGS → HAND), not the reading side.
                    modifier = Modifier.align(if (railLeft) androidx.compose.ui.AbsoluteAlignment.CenterLeft else androidx.compose.ui.AbsoluteAlignment.CenterRight),
                )
                // The letter under the thumb, big enough to read past the thumb.
                bubble?.let { c ->
                    Box(
                        Modifier
                            .align(if (railLeft) androidx.compose.ui.AbsoluteAlignment.CenterLeft else androidx.compose.ui.AbsoluteAlignment.CenterRight)
                            .absolutePadding(right = if (railLeft) 0.dp else 60.dp, left = if (railLeft) 60.dp else 0.dp)
                            .size(72.dp)
                            .background(Palette.CardRaised, Shapes.Tile)
                            .border(1.dp, Palette.Amber, Shapes.Tile),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(c.toString(), style = type.display.copy(color = Palette.Amber, fontSize = (40f * type.scale).sp))
                    }
                }
            }
        }
        // Status register
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                when {
                    pick != null -> tr("ASSIGN → {0}/{1}", layout.tab(pick.tabId)?.name ?: "TAB", (pick.slot + 1).toString().padStart(2, '0'))
                    command != null -> tr("COMMAND")
                    else -> tr("INDEX")
                },
                style = type.header.copy(color = if (pick != null || command != null) Palette.Amber else Palette.Dim),
            )
            Spacer(Modifier.weight(1f))
            val flash = vm.flash
            if (command != null) {
                if (flash != null) {
                    BasicText(flash.text, style = type.monoSmall.copy(color = if (flash.alert) Palette.Alert else Palette.Phosphor), maxLines = 1)
                }
            } else {
                val none = results.isEmpty() && actions.isEmpty() && query.isNotEmpty()
                BasicText(
                    when {
                        numberQuery != null && results.isEmpty() -> tr("NUMBER · ENTER OPENS THE DIALER")
                        none -> tr("NO APP · ENTER SEARCHES THE WEB")
                        results.isEmpty() && query.isNotEmpty() -> tr("NO APP")
                        else -> uiDigits("${results.size}/${index.apps.size}")
                    },
                    style = type.monoSmall.copy(color = if (results.isEmpty() && query.isNotEmpty()) Palette.Amber else Palette.Phosphor),
                )
            }
        }

        // Prompt: at the bottom, under the thumb, right above the keyboard.
        Row(
            Modifier
                .padding(bottom = 12.dp)
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .panel(border = Palette.Amber)
                .padding(start = 14.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(">", style = type.value.copy(color = Palette.Amber, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold).glow())
            Spacer(Modifier.width(10.dp))
            BasicTextField(
                value = field,
                onValueChange = {
                    field = it
                    vm.updateQuery(it.text)
                },
                singleLine = true,
                textStyle = type.value.copy(color = Palette.Text),
                cursorBrush = SolidColor(Palette.Amber),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Go,
                ),
                keyboardActions = KeyboardActions(onGo = { submit() }),
                modifier = Modifier.weight(1f).focusRequester(focus),
                decorationBox = { inner ->
                    Box {
                        if (query.isEmpty()) {
                            // The same words as the bar on home.
                            FitText(listOf(tr("Search apps or commands"), tr("Search")), style = type.value.copy(color = Palette.Faint, fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), maxLines = 1)
                        }
                        inner()
                    }
                },
            )
            if (query.isNotEmpty()) {
                BracketButton(tr("CLR"), onClick = { vm.updateQuery("") })
            } else {
                listOf("=", ":w", ":t").forEach { prefix ->
                    PrefixPill(prefix) {
                        haptics.scrub()
                        vm.updateQuery("$prefix ")
                        runCatching { focus.requestFocus() }
                        keyboard?.show()
                    }
                }
            }
            BracketButton(tr("ESC"), onClick = vm::closeDrawer)
        }

    }
}

/** True when the drawer's app rows are laid out from the side opposite the reading start. */
internal val LocalThumbFlip = androidx.compose.runtime.staticCompositionLocalOf { false }

/**
 * Whether app rows flip to sit under the thumb: only when [thumbList] is on and the hand's side
 * isn't already where reading starts (English with the right hand flips; Arabic doesn't).
 */
internal fun thumbFlip(handRight: Boolean, readingRtl: Boolean, thumbList: Boolean): Boolean =
    thumbList && handRight != readingRtl

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DrawerRow(
    app: AppEntry,
    enterTarget: Boolean,
    vm: LauncherViewModel,
    onActivate: (BoundsRef) -> Unit,
) {
    val type = LocalType.current
    val haptics = rememberHaptics()
    val bounds = remember { BoundsRef() }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var menu by remember { mutableStateOf(false) }
    val active = pressed || enterTarget || menu

    // App names under the thumb (SETTINGS → HAND): the row is laid out from the thumb's side.
    val reading = androidx.compose.ui.platform.LocalLayoutDirection.current
    val rowDirection = if (LocalThumbFlip.current) {
        if (reading == androidx.compose.ui.unit.LayoutDirection.Rtl) androidx.compose.ui.unit.LayoutDirection.Ltr else androidx.compose.ui.unit.LayoutDirection.Rtl
    } else reading
    Box {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides rowDirection) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp) // the Android minimum target (grows with large text); 54dp showed fewer apps per screen
                .pressIn(pressed)
                .onGloballyPositioned { bounds.value = it.boundsInRoot() }
                // On an INK page the Enter row is printed in reverse: an ink block, paper text.
                .background(if (enterTarget && Palette.ink) Palette.Amber else if (active) Palette.Card else Color.Transparent, Shapes.Tile)
                .border(1.dp, if (enterTarget) Palette.Amber.copy(alpha = 0.55f) else Color.Transparent, Shapes.Tile)
                .combinedClickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = { onActivate(bounds) },
                    onLongClick = {
                        haptics.longPress()
                        menu = true
                    },
                )
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (IconLook.shown) {
                AppIcon(app, size = 26.dp, active = active)
                Spacer(Modifier.width(14.dp))
            }
            BasicText(
                app.label,
                style = type.mono.copy(fontSize = type.listLabel.fontSize * 0.94f, color = if (enterTarget && Palette.ink) Palette.OnTag else if (active) Palette.Amber else Palette.Text),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (app.isOtherProfile) {
                BasicText("W", style = type.monoSmall.copy(color = if (enterTarget && Palette.ink) Palette.OnTag else Palette.Amber))
                Spacer(Modifier.width(6.dp))
            }
            if (enterTarget) EnterKey(inverse = Palette.ink)
        }
        }
        AppMenu(expanded = menu, onDismiss = { menu = false }, app = app, vm = vm, bounds = bounds)
    }
}

/** `[=]` `[:w]` `[:t]`: one tap inserts the command prefix. */
@Composable
private fun PrefixPill(prefix: String, onClick: () -> Unit) {
    val type = LocalType.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    BasicText(
        "[$prefix]",
        style = type.chip.copy(color = if (pressed) Palette.Amber else Palette.Dim),
        modifier = Modifier
            .sizeIn(minWidth = 40.dp, minHeight = 48.dp)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClickLabel = tr("Insert {0}", prefix), onClick = onClick)
            .wrapContentSize()
            .padding(horizontal = 4.dp),
    )
}

/** The top match slot while a prompt command is typed: live result / action preview. */
@Composable
private fun CommandRow(cmd: Command, onRun: () -> Unit) {
    val type = LocalType.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val ready = when (cmd) {
        is Command.Calc -> cmd.value != null
        is Command.Web -> cmd.query.isNotBlank()
        is Command.Note -> cmd.text.isNotBlank()
        is Command.Call -> false
        is Command.Help -> false
        is Command.Timer -> cmd.seconds != null
        is Command.Alarm -> cmd.time != null
    }
    Box(Modifier.fillMaxWidth().pressIn(pressed && ready)) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .background(if (pressed) Palette.CardRaised else Palette.Card, Shapes.Tile)
            .border(1.dp, if (ready) Palette.LineActive else Palette.Line, Shapes.Tile)
            .clickable(interactionSource = interaction, indication = null, enabled = ready, onClick = onRun)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        when (cmd) {
            is Command.Calc -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(tr("CALC"), style = type.readoutLabel)
                    Spacer(Modifier.weight(1f))
                    // The key named in words: a drawn ↵ read as a speck.
                    if (ready) BasicText(tr("TAP OR ENTER TO COPY"), style = type.readoutLabel)
                }
                Spacer(Modifier.height(2.dp))
                BasicText(uiDigits(cmd.expr.ifEmpty { "…" }), style = type.monoSmall)
                // The answer is the point: big, phosphor, shrinking to fit a long number.
                val big = type.display.fontSize * 0.86f
                BasicText(
                    uiDigits("= " + (cmd.shown ?: "…")),
                    style = type.readout.copy(color = if (ready) Palette.Phosphor else Palette.Faint, textAlign = TextAlign.End),
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = type.readout.fontSize, maxFontSize = big, stepSize = 1.sp),
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                )
            }
            is Command.Web -> {
                BasicText(tr("WEB SEARCH · ENTER TO OPEN"), style = type.readoutLabel)
                Spacer(Modifier.height(4.dp))
                BasicText(cmd.query.ifEmpty { tr("type a query…") }, style = type.mono.copy(color = if (ready) Palette.Text else Palette.Faint), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            is Command.Call -> {}
            is Command.Note -> {
                BasicText(tr("NOTE TO SCRATCHPAD · ENTER TO LOG"), style = type.readoutLabel)
                Spacer(Modifier.height(4.dp))
                BasicText(
                    if (ready) "[" + java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm", java.util.Locale.US)) + "] " + cmd.text else tr("type a thought…"),
                    style = type.mono.copy(color = if (ready) Palette.Text else Palette.Faint),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            is Command.Timer -> {
                BasicText(tr("TIMER · CLOCK APP · ENTER TO START"), style = type.readoutLabel)
                Spacer(Modifier.height(4.dp))
                when {
                    // Read at a glance, at the size of a calculator answer: "10 MIN · ENDS 18:15".
                    cmd.seconds != null -> BigPreview(
                        tr(
                            "{0} · ENDS {1}",
                            Commands.timerWords(cmd.seconds),
                            Commands.alarmText(java.time.LocalTime.now().plusSeconds(cmd.seconds.toLong()), UiPrefs.clock24h),
                        ),
                    )
                    // Grey while the text can still become a length; a ▲ tag once it can't.
                    cmd.typed.isEmpty() || Commands.couldBeMinutes(cmd.typed) -> BasicText(
                        if (cmd.typed.isEmpty()) tr("type minutes… timer 10") else tr("MINUTES, 1 TO 1440 · timer 10, timer 1.5"),
                        style = type.mono.copy(color = Palette.Faint),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    else -> Tag(tr("MINUTES, 1 TO 1440 · timer 10, timer 1.5"))
                }
            }
            is Command.Alarm -> {
                BasicText(tr("ALARM · CLOCK APP · ENTER TO SET"), style = type.readoutLabel)
                Spacer(Modifier.height(4.dp))
                val at = cmd.time
                when {
                    // "07:30 · IN 13 H 25 MIN", in the 12 or 24-hour setting.
                    at != null -> {
                        val (h, m) = Commands.untilAlarm(java.time.LocalTime.now(), at)
                        BigPreview(tr("{0} · IN {1}", Commands.alarmText(at, UiPrefs.clock24h), dev.console.launcher.i18n.Words.span(h * 60 + m)))
                    }
                    cmd.typed.isEmpty() || Commands.couldBeTime(cmd.typed) -> BasicText(
                        if (cmd.typed.isEmpty()) tr("type a time… alarm 7:30 am") else tr("KEEP TYPING · 7:30 am, 7 pm or 19:30"),
                        style = type.mono.copy(color = Palette.Faint),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    else -> Tag(tr("NOT A TIME · 7:30 am, 7 pm or 19:30"))
                }
            }
            is Command.Help -> {
                if (cmd.unknown != null) {
                    BasicText(tr("UNKNOWN COMMAND :{0}", cmd.unknown), style = type.readoutLabel.copy(color = Palette.Alert))
                    Spacer(Modifier.height(4.dp))
                }
                BasicText(tr("COMMANDS"), style = type.readoutLabel)
                Spacer(Modifier.height(4.dp))
                listOf(
                    tr("= 2*(3+4)") to tr("Work it out, then tap to copy the answer"),
                    tr(":c 12%5") to tr("Here % means the remainder"),
                    tr("5k mi to km") to tr("Convert length, weight, temperature, data and more"),
                    tr(":w query") to tr("Search the web"),
                    tr(":t text") to tr("Add a note with the time to the scratchpad"),
                    tr("2500+14%") to tr("No = needed, and % and VAT work too"),
                    tr("0100 123") to tr("Type a number to see whose it is"),
                    tr("bluetooth") to tr("Open a setting by its name"),
                    tr("call ahmed") to tr("Call a contact or a number"),
                    tr("timer 10") to tr("Start a timer in the Clock app"),
                    tr("alarm 7:30 am") to tr("Set an alarm in the Clock app"),
                ).forEach { (k, v) ->
                    // The command over a short line: no fixed key column to overflow.
                    Column(Modifier.padding(vertical = 4.dp)) {
                        BasicText(k, style = type.mono.copy(color = Palette.Amber))
                        BasicText(v, style = type.monoSmall)
                    }
                }
            }
        }
    }
    // The preview row carries the Enter key once Enter would run it.
    if (ready && cmd !is Command.Calc) {
        Box(Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 12.dp)) { EnterKey() }
    }
    }
}

/** "APPS ────────── 12": label, a hairline to the edge, and the count, so groups read apart. */
@Composable
private fun GroupHeader(text: String, count: Int? = null) {
    val type = LocalType.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 2.dp, end = 2.dp, top = 12.dp, bottom = 4.dp)
            .semantics(mergeDescendants = true) { heading() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(text, style = type.readoutLabel.copy(color = Palette.Dim))
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f).height(1.dp).background(Palette.Line))
        if (count != null) {
            Spacer(Modifier.width(8.dp))
            BasicText(uiDigits(count.toString()), style = type.readoutLabel)
        }
    }
}

/** An executable action (settings screen, web search): glyph instead of an app icon. */
@Composable
private fun ActionRow(glyph: String, label: String, tag: String, enterTarget: Boolean, onClick: () -> Unit) {
    val type = LocalType.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val active = pressed || enterTarget
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .background(if (active) Palette.Card else Color.Transparent, Shapes.Tile)
            .border(1.dp, if (enterTarget) Palette.Amber.copy(alpha = 0.55f) else Color.Transparent, Shapes.Tile)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(28.dp), contentAlignment = Alignment.Center) {
            BasicText(glyph, style = type.mono.copy(color = if (active) Palette.Amber else Palette.Dim))
        }
        Spacer(Modifier.width(14.dp))
        BasicText(
            label,
            style = type.mono.copy(fontSize = type.listLabel.fontSize * 0.94f, color = if (active) Palette.Amber else Palette.Text),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        // A tag says what kind of row this is; brackets are kept for buttons.
        BasicText(tag, style = type.label)
        if (enterTarget) {
            Spacer(Modifier.width(6.dp))
            EnterKey()
        }
    }
}

/** A command's result in big phosphor type, shrinking to fit; the size of a calculator answer. */
@Composable
private fun BigPreview(text: String) {
    val type = LocalType.current
    BasicText(
        uiDigits(text),
        style = type.title.copy(color = Palette.Phosphor),
        maxLines = 1,
        softWrap = false,
        autoSize = TextAutoSize.StepBased(minFontSize = type.readout.fontSize, maxFontSize = type.title.fontSize, stepSize = 1.sp),
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
    )
}

/** What Enter on the keyboard will run: one amber key cap, on exactly one row. */
@Composable
private fun EnterKey(inverse: Boolean = false) {
    val type = LocalType.current
    BasicText(
        "↵",
        style = type.chip.copy(color = if (inverse) Palette.Amber else Palette.Canvas),
        modifier = Modifier
            .background(if (inverse) Palette.OnTag else Palette.Amber, Shapes.Tile)
            .padding(horizontal = 6.dp, vertical = 1.dp)
            .semantics { contentDescription = tr("Enter runs this") },
    )
}

/** A–Z scrubber. Touch and drag; ticks once per letter crossed. */
@Composable
private fun LetterRail(letters: List<Char>, onLetter: (Char) -> Unit, onActive: (Char?) -> Unit = {}, modifier: Modifier = Modifier) {
    val type = LocalType.current
    val haptics = rememberHaptics()
    var active by remember { mutableStateOf<Char?>(null) }
    var heightPx by remember { mutableIntStateOf(1) }

    fun select(y: Float) {
        if (letters.isEmpty()) return
        val i = (y / heightPx * letters.size).toInt().coerceIn(0, letters.lastIndex)
        val c = letters[i]
        if (c != active) {
            active = c
            onActive(c)
            haptics.scrub()
            onLetter(c)
        }
    }

    Column(
        modifier
            .width(44.dp) // 24 dp looked right but was hard to hit; the letters stay centred
            .onSizeChanged { heightPx = it.height.coerceAtLeast(1) }
            .pointerInput(letters) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    select(down.position.y)
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: break
                        if (!change.pressed) break
                        select(change.position.y)
                        change.consume()
                    }
                    active = null
                    onActive(null)
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        letters.forEach { c ->
            BasicText(
                c.toString(),
                style = type.monoSmall.copy(
                    fontSize = (10f * type.scale).sp,
                    color = if (c == active) Palette.Amber else Palette.Faint,
                ),
                modifier = Modifier.padding(vertical = 1.5.dp),
            )
        }
    }
}
