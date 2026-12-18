package dev.console.launcher.ui

import dev.console.launcher.R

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
            .pane(tr(R.string.search_apps_and_commands))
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
                            ActionRow(glyph = "☎", label = tr(R.string.type_a_name_or_a_number), tag = tr(R.string.call), enterTarget = false, onClick = {})
                        }
                        Calls.isNumber(t) -> {
                            item(key = "call:number") {
                                ActionRow(glyph = "☎", label = tr(R.string.call_0, t), tag = tr(R.string.phone), enterTarget = true, onClick = { call(t) })
                            }
                            itemsIndexed(callMatches, key = { i, c -> "call:n:$i:" + c.number }) { _, c ->
                                ActionRow(glyph = "☎", label = c.name + " · " + c.number, tag = c.label.uppercase(), enterTarget = false, onClick = { call(c.number) })
                            }
                        }
                        !canReadContacts -> item(key = "call:allow") {
                            ActionRow(
                                glyph = "☎",
                                label = tr(R.string.allow_contacts_to_call_people_by_name_they_s),
                                tag = tr(R.string.allow),
                                enterTarget = true,
                                onClick = { contactsPermission.launch(android.Manifest.permission.READ_CONTACTS) },
                            )
                        }
                        callMatches.isEmpty() -> item(key = "call:none") {
                            ActionRow(glyph = "☎", label = tr(R.string.no_contact_matches_0, t), tag = tr(R.string.call), enterTarget = false, onClick = {})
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
                    item(key = "h:call") { GroupHeader(tr(R.string.call), callMatches.size.takeIf { it > 0 }) }
                } else if (command != null) {
                    item(key = "cmd") { CommandRow(command, onRun = { run(command) }) }
                }
                if (numberQuery != null) {
                    item(key = "num:dial") {
                        ActionRow(glyph = "#", label = tr(R.string.dial_0, numberQuery), tag = tr(R.string.dialer), enterTarget = enter == EnterTarget.DIAL, onClick = { dial(numberQuery) })
                    }
                    itemsIndexed(numberMatches, key = { i, c -> "num:$i:" + c.number }) { _, c ->
                        ActionRow(glyph = "☎", label = c.name + " · " + c.number, tag = c.label.uppercase(), enterTarget = false, onClick = { call(c.number) })
                    }
                    if (!canReadContacts) {
                        item(key = "num:allow") {
                            ActionRow(
                                glyph = "☎",
                                label = tr(R.string.allow_contacts_to_put_names_to_numbers_they),
                                tag = tr(R.string.allow),
                                enterTarget = false,
                                onClick = { contactsPermission.launch(android.Manifest.permission.READ_CONTACTS) },
                            )
                        }
                    }
                    item(key = "h:number") { GroupHeader(tr(R.string.contacts), numberMatches.size.takeIf { it > 0 }) }
                }
                val withRecents = recents.isNotEmpty() && pick == null
                if (withRecents) {
                    items(recents, key = { "recent:" + it.key }) { app ->
                        DrawerRow(app = app, enterTarget = false, vm = vm, onActivate = { bounds -> activate(app, bounds) })
                    }
                    item(key = "h:recent") { GroupHeader(tr(R.string.recent)) }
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
                if (withRecents) item(key = "h:all") { GroupHeader(tr(R.string.all_apps), results.size) }
                else if (query.isNotEmpty() && results.isNotEmpty()) item(key = "h:apps") { GroupHeader(tr(R.string.apps), results.size) }
                if (actions.isNotEmpty() || webQuery != null) {
                    itemsIndexed(actions, key = { _, a -> "act:" + a.id }) { i, a ->
                        ActionRow(
                            glyph = "⚙",
                            label = tr(a.label),
                            tag = if (a.id.startsWith("console")) tr(R.string.console) else tr(R.string.settings),
                            enterTarget = i == 0 && enter == EnterTarget.ACTION,
                            onClick = { runAction(a) },
                        )
                    }
                    if (webQuery != null) {
                        item(key = "act:web") {
                            ActionRow(
                                glyph = "⌕",
                                label = tr(R.string.search_the_web_for_0, webQuery),
                                tag = tr(R.string.web),
                                enterTarget = enter == EnterTarget.WEB,
                                onClick = { run(Command.Web(webQuery)) },
                            )
                        }
                    }
                    item(key = "h:actions") { GroupHeader(tr(R.string.actions)) }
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
        // Status register. A tip in command mode gets its own line under the label (two lines at
        // most), so a long tip never runs into COMMAND; the count/hint on the right keeps a fixed
        // gap and shrinks before the label does.
        val flash = vm.flash
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    when {
                        pick != null -> tr(R.string.assign_0_1, layout.tab(pick.tabId)?.name ?: "TAB", (pick.slot + 1).toString().padStart(2, '0'))
                        command != null -> tr(R.string.command)
                        else -> tr(R.string.index)
                    },
                    style = type.header.copy(color = if (pick != null || command != null) Palette.Amber else Palette.Dim),
                    maxLines = 1,
                )
                Spacer(Modifier.width(12.dp))
                Spacer(Modifier.weight(1f))
                if (command == null) {
                    val none = results.isEmpty() && actions.isEmpty() && query.isNotEmpty()
                    BasicText(
                        when {
                            numberQuery != null && results.isEmpty() -> tr(R.string.number_enter_opens_the_dialer)
                            none -> tr(R.string.no_app_enter_searches_the_web)
                            results.isEmpty() && query.isNotEmpty() -> tr(R.string.no_app)
                            else -> uiDigits("${results.size}/${index.apps.size}")
                        },
                        style = type.monoSmall.copy(color = if (results.isEmpty() && query.isNotEmpty()) Palette.Amber else Palette.Phosphor),
                        maxLines = 2,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
            if (command != null && flash != null) {
                BasicText(
                    flash.text,
                    style = type.monoSmall.copy(color = if (flash.alert) Palette.Alert else Palette.Phosphor),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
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
                            FitText(listOf(tr(R.string.search_apps_or_commands), tr(R.string.search_2)), style = type.value.copy(color = Palette.Faint, fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), maxLines = 1)
                        }
                        inner()
                    }
                },
            )
            if (query.isNotEmpty()) {
                BracketButton(tr(R.string.clr), onClick = { vm.updateQuery("") })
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
            BracketButton(tr(R.string.esc), onClick = vm::closeDrawer)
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
