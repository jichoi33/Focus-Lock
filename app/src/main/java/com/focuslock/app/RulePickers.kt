@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)

package com.focuslock.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap

@Composable
internal fun appChoices(activity: MainActivity, allowlist: Boolean): List<AppCatalog.Entry>? {
    val picker = activity.appPicker
    val apps by produceState<List<AppCatalog.Entry>?>(null, picker, picker.revision, allowlist) {
        value = picker.choices(activity, allowlist)
    }
    return apps
}

@Composable
internal fun appCount(activity: MainActivity, selected: Set<String>, allowlist: Boolean): String {
    if (selected.isEmpty()) return "0"
    val apps = appChoices(activity, allowlist) ?: return "…"
    return remember(apps, selected) { apps.count { it.id in selected }.toString() }
}

@Composable
internal fun LoadApps(activity: MainActivity, title: String, close: () -> Unit,
                     allowlist: Boolean, content: @Composable (List<AppCatalog.Entry>) -> Unit) {
    val loaded = appChoices(activity, allowlist)
    if (loaded == null) FocusDialog(title, close) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    } else content(loaded)
}

private enum class AppFilter(val label: String) {
    All("All"), User("User apps"), System("System apps");

    fun matches(app: AppCatalog.Entry) = when (this) {
        All -> true
        User -> !app.system
        System -> app.system
    }
}

@Composable
private fun AppPickerFrame(
    title: String, action: String, close: () -> Unit, apply: () -> Unit,
    filters: @Composable () -> Unit, search: @Composable () -> Unit,
    results: @Composable (Boolean) -> Unit
) {
    Dialog(onDismissRequest = close, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false
    )) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().imePadding(),
                contentAlignment = Alignment.TopCenter) {
                val compact = maxHeight < 400.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                Column(Modifier.widthIn(max = 640.dp).fillMaxSize().padding(
                    horizontal = if (compact) 8.dp else 20.dp, vertical = if (compact) 2.dp else 12.dp
                ), verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 8.dp)) {
                    if (!compact) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                        IconButton(onClick = close) { Symbol("Close", "Close") }
                    }
                    // Keep the same text field focused as the keyboard resizes the window.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (compact) IconButton(onClick = close) { Symbol("Close", "Close") }
                        Box(Modifier.weight(1f)) { search() }
                        if (compact) TextButton(onClick = apply) { Text(action) }
                    }
                    if (!compact) filters()
                    Box(Modifier.weight(1f)) { results(compact) }
                    if (!compact) PrimaryButton(action, apply)
                }
            }
        }
    }
}

@Composable
internal fun AppPickerDialog(
    activity: MainActivity,
    title: String,
    applications: List<AppCatalog.Entry>,
    initialSelection: Set<String>,
    close: () -> Unit,
    action: String = "Done",
    allowBulkSelection: Boolean = false,
    applySelection: (Set<String>) -> Unit
) {
    var pending by rememberSaveable(title, stateSaver = Saver<Set<String>, ArrayList<String>>(
        save = { ArrayList(it) }, restore = { it.toSet() }
    )) { mutableStateOf(initialSelection) }
    val installed = remember(applications) { applications.mapTo(mutableSetOf()) { it.id } }
    val selection = remember(pending, installed) { pending.intersect(installed) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val iconCache = activity.appPicker.icons
    val requestClose = { if (selection == initialSelection) close() else confirmDiscard = true }
    var filter by rememberSaveable { mutableStateOf(AppFilter.All) }
    var selectedOnly by rememberSaveable { mutableStateOf(false) }
    var allQuery by rememberSaveable { mutableStateOf("") }
    var selectedQuery by rememberSaveable { mutableStateOf("") }
    val allListState = rememberLazyListState()
    val selectedListState = rememberLazyListState()
    val query = (if (selectedOnly) selectedQuery else allQuery).trim()
    val filtered = remember(applications, query, filter, if (selectedOnly) selection else null) {
        applications.filter { entry ->
            filter.matches(entry) && (!selectedOnly || entry.id in selection) &&
                (query.isEmpty() || entry.label.contains(query, ignoreCase = true) ||
                    entry.searchLabel.contains(query, ignoreCase = true) || entry.id.contains(query, ignoreCase = true))
        }
    }
    val changeQuery: (String) -> Unit = {
        if (selectedOnly) {
            selectedQuery = it
            selectedListState.requestScrollToItem(0)
        } else {
            allQuery = it
            allListState.requestScrollToItem(0)
        }
    }
    val filters: @Composable () -> Unit = {
        Column {
            ChoiceStrip(listOf("All apps", "Selected (${selection.size})"), if (selectedOnly) 1 else 0) {
                selectedOnly = it == 1
            }
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val shortLabels = LocalConfiguration.current.screenWidthDp < 360 * LocalDensity.current.fontScale
                AppFilter.entries.forEach { option ->
                    val label = if (shortLabels) option.label.removeSuffix(" apps") else option.label
                    FilterChip(selected = filter == option, onClick = {
                        filter = option
                        allListState.requestScrollToItem(0)
                        selectedListState.requestScrollToItem(0)
                    }, label = { Text(label, style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                        modifier = Modifier.weight(if (option == AppFilter.All) .56f else 1f)
                            .semantics { role = Role.RadioButton })
                }
            }
        }
    }
    AppPickerFrame(title, action, requestClose, { applySelection(selection) }, filters, search = {
        OutlinedTextField(
            if (selectedOnly) selectedQuery else allQuery,
            changeQuery,
            leadingIcon = { Symbol("Search") },
            placeholder = { Text(if (selectedOnly) "Search selected" else "Search apps") },
            colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant),
            trailingIcon = if ((if (selectedOnly) selectedQuery else allQuery).isEmpty()) null else ({
                IconButton(onClick = { changeQuery("") }) {
                    Symbol("Close", "Clear search")
                }
            }),
            singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)
        )
    }) { compact ->
        LazyColumn(
            state = if (selectedOnly) selectedListState else allListState,
            modifier = Modifier.fillMaxSize()
        ) {
            if (compact) item { filters() }
            if (filtered.isEmpty()) item {
                Caption(when {
                    selectedOnly && selection.isEmpty() -> "No apps selected yet."
                    query.isNotEmpty() -> "No apps match your search."
                    filter != AppFilter.All -> "No apps match this filter."
                    else -> "No apps available."
                }, Modifier.padding(vertical = 16.dp))
            }
            if (filtered.isNotEmpty() && (allowBulkSelection || selectedOnly)) {
                item {
                    val ids = remember(filtered) { filtered.mapTo(mutableSetOf()) { it.id } }
                    val allSelected = selection.containsAll(ids)
                    val verb = if (allSelected) "Deselect" else "Select"
                    val label = when {
                        query.isNotEmpty() -> "$verb search results"
                        filter != AppFilter.All -> "$verb filtered apps"
                        else -> "$verb all"
                    }
                    TextButton(onClick = {
                        pending = RuleSelection.toggleApps(selection, ids, query.isNotEmpty() || filter != AppFilter.All)
                    }, modifier = Modifier.fillMaxWidth()) { Text(label) }
                    InsetDivider()
                }
            }
            items(filtered, key = { it.id }) { entry ->
                val icon by produceState(iconCache.get(entry.id), entry.id) {
                    if (value == null) value = withContext(Dispatchers.IO) {
                        runCatching { activity.packageManager.getApplicationIcon(entry.id)
                            .toBitmap(72, 72).asImageBitmap() }.getOrNull()?.also { iconCache.put(entry.id, it) }
                    }
                }
                val checked = entry.id in selection
                Row(Modifier.fillMaxWidth().clip(FocusDesign.segment)
                    .background(if (checked) MaterialTheme.colorScheme.primaryContainer.copy(.7f)
                        else MaterialTheme.colorScheme.surface)
                    .toggleable(checked, role = Role.Checkbox) { value ->
                    pending = if (value) selection + entry.id else selection - entry.id
                }.padding(horizontal = 13.dp, vertical = 9.dp).heightIn(min = 42.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                    icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(30.dp)) }
                        ?: Spacer(Modifier.size(30.dp))
                    Column(Modifier.weight(1f)) {
                        Text(entry.label, style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal)
                        if (entry.label != entry.id) Caption(entry.id)
                        if (!entry.available) Caption("Disabled")
                    }
                    Checkbox(checked, onCheckedChange = null)
                }
            }
        }
    }
    if (confirmDiscard) DiscardSelection(close) { confirmDiscard = false }
}

@Composable
private fun DiscardSelection(discard: () -> Unit, keep: () -> Unit) {
    AlertDialog(onDismissRequest = keep,
        title = { Text("Discard changes?") },
        confirmButton = { TextButton(onClick = discard) { Text("Discard") } },
        dismissButton = { TextButton(onClick = keep) { Text("Keep editing") } })
}

@Composable
internal fun SitesDialog(
    title: String,
    initialSites: Set<String>,
    close: () -> Unit,
    action: String = "Done",
    applySites: (Set<String>) -> Unit
) {
    var input by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initialSites.joinToString("\n")))
    }
    var errorLine by rememberSaveable { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val requestClose = {
        if (input.text == initialSites.joinToString("\n")) close() else confirmDiscard = true
    }
    FocusDialog(title, requestClose, {
        val hosts = mutableSetOf<String>()
        var offset = 0
        errorLine = 0
        for ((index, line) in input.text.lineSequence().withIndex()) {
            val start = offset
            if (line.isNotBlank()) {
                val host = BlockRules.domain(line.trim())
                if (host.isEmpty()) {
                    errorLine = index + 1
                    focus.requestFocus()
                    input = input.copy(selection = TextRange(start, start + line.length))
                    break
                }
                hosts.add(host)
            }
            offset = start + line.length
            if (input.text.getOrNull(offset) == '\r') offset++
            if (input.text.getOrNull(offset) == '\n') offset++
        }
        if (errorLine == 0) applySites(hosts)
    }, action) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val pages = remember(input.text) {
                input.text.lineSequence().map { RuleSelection.pageDomain(it) }.filter { it.isNotEmpty() }.distinct().toList()
            }
            when (pages.size) {
                0 -> Caption("One domain per line. Includes subdomains.")
                1 -> Text("Blocks all of ${pages.first()} and its subdomains.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                else -> Text("These links block all ${pages.size} domains and their subdomains.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            }
            OutlinedTextField(input, {
                if (it.text != input.text) errorLine = 0
                input = it
            }, placeholder = { Text("youtube.com\nreddit.com") }, minLines = 3, maxLines = 6,
                isError = errorLine != 0,
                supportingText = if (errorLine != 0) ({ Text("Check the address on line $errorLine.") }) else null,
                modifier = Modifier.fillMaxWidth().focusRequester(focus), shape = RoundedCornerShape(14.dp))
        }
    }
    if (confirmDiscard) DiscardSelection(close) { confirmDiscard = false }
}
