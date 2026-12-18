package ai.antigem.ui.ide

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import ai.antigem.data.daemon.FileSaveResult
import ai.antigem.data.daemon.IdeApiClient
import ai.antigem.data.daemon.IdeDaemonManager
import ai.antigem.data.daemon.SearchMatch
import ai.antigem.data.daemon.computeSha256
import ai.antigem.data.ide.CompiledSearchQuery
import ai.antigem.data.ide.FileMatchGroup
import ai.antigem.data.ide.LineChange
import ai.antigem.data.ide.ProjectSearch
import ai.antigem.data.ide.ProjectSearchOptions
import ai.antigem.i18n.L
import ai.antigem.theme.AppColors
import ai.antigem.theme.ClaudeTerracotta
import ai.antigem.ui.components.a11yMinTouchTarget
import ai.antigem.ui.components.rememberTalkBackOn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_PREVIEW_FILES = 200
private const val MAX_PREVIEW_BYTES = 32L * 1024 * 1024

data class PlannedFileReplace(
    val path: String,
    val relativePath: String,
    val originalContent: String,
    val newContent: String,
    val matchCount: Int,
    val changes: List<LineChange>
)

data class ReplacementPreview(val files: List<PlannedFileReplace>) {
    val totalMatches: Int get() = files.sumOf { it.matchCount }
}

/** Kept in [ProjectSidebar] so switching sidebar tabs does not lose the query or results. */
@Stable
class ProjectSearchUiState {
    var projectPath by mutableStateOf<String?>(null)
    var query by mutableStateOf("")
    var replacement by mutableStateOf("")
    var caseSensitive by mutableStateOf(false)
    var useRegex by mutableStateOf(false)
    var matches by mutableStateOf<List<SearchMatch>>(emptyList())
    var hasSearched by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var replacing by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var preview by mutableStateOf<ReplacementPreview?>(null)
    var resultQuery by mutableStateOf<String?>(null)
    var resultOptions by mutableStateOf<ProjectSearchOptions?>(null)
    var generation = 0

    val currentOptions: ProjectSearchOptions get() = ProjectSearchOptions(caseSensitive = caseSensitive, regex = useRegex)
    val resultsAreCurrent: Boolean
        get() = !loading && matches.isNotEmpty() && resultQuery == query && resultOptions == currentOptions

    /** Drops results and bumps the generation so in-flight work for a previous project is ignored. */
    fun resetForProject(path: String?) {
        projectPath = path
        generation++
        matches = emptyList()
        hasSearched = false
        loading = false
        replacing = false
        error = null
        preview = null
        resultQuery = null
        resultOptions = null
    }
}

@Composable
fun ProjectSearchPanel(
    projectPath: String?,
    state: ProjectSearchUiState,
    onOpenResult: (path: String, line: Int) -> Unit,
    modifier: Modifier = Modifier,
    scope: CoroutineScope = rememberCoroutineScope(),
) {
    val context = LocalContext.current
    val talkBackOn = rememberTalkBackOn()
    val groups = remember(state.matches, projectPath) { ProjectSearch.groupMatches(state.matches, projectPath.orEmpty()) }
    val currentOptions = state.currentOptions

    LaunchedEffect(projectPath) {
        if (state.projectPath != projectPath) {
            state.resetForProject(projectPath)
        }
    }

    fun runSearch() {
        val path = projectPath
        val q = state.query
        if (path.isNullOrBlank() || q.isEmpty()) return
        val options = state.currentOptions
        when (val compiled = ProjectSearch.compile(q, options)) {
            is CompiledSearchQuery.Invalid -> {
                state.generation++
                state.loading = false
                state.replacing = false
                state.error = L.ide.projectSearch.invalidRegex(compiled.message)
                state.matches = emptyList()
                state.preview = null
                state.resultQuery = null
                state.resultOptions = null
                state.hasSearched = true
                return
            }
            CompiledSearchQuery.Empty -> return
            is CompiledSearchQuery.Ok -> Unit
        }
        val gen = ++state.generation
        state.loading = true
        state.replacing = false
        state.error = null
        state.hasSearched = true
        // Never let Replace All act on the previous query's file list while the new search runs.
        state.matches = emptyList()
        state.preview = null
        state.resultQuery = null
        state.resultOptions = null
        scope.launch {
            val result = IdeApiClient.searchCode(q, path, caseSensitive = options.caseSensitive, regex = options.regex)
            if (gen != state.generation) return@launch
            state.matches = result
            state.resultQuery = q
            state.resultOptions = options
            state.loading = false
        }
    }

    fun buildPreview(onlyGroup: FileMatchGroup? = null) {
        // Use the query/options that produced the shown matches, never a newer unsubmitted draft query.
        val q = state.resultQuery ?: return
        val options = state.resultOptions ?: return
        if (q.isEmpty()) return
        val compiled = when (val c = ProjectSearch.compile(q, options)) {
            is CompiledSearchQuery.Ok -> c
            is CompiledSearchQuery.Invalid -> {
                state.error = L.ide.projectSearch.invalidRegex(c.message)
                return
            }
            CompiledSearchQuery.Empty -> return
        }
        val targetGroups = if (onlyGroup != null) listOf(onlyGroup) else groups
        if (targetGroups.isEmpty()) return
        val replacement = state.replacement
        val gen = state.generation
        state.replacing = true
        state.error = null
        scope.launch {
            val planned = ArrayList<PlannedFileReplace>()
            var failure: String? = null
            var totalBytes = 0L
            var checkedFiles = 0
            try {
                for (group in targetGroups) {
                    if (checkedFiles >= MAX_PREVIEW_FILES) {
                        failure = L.ide.projectSearch.tooManyFiles(MAX_PREVIEW_FILES, (MAX_PREVIEW_BYTES / (1024 * 1024)).toInt())
                        break
                    }
                    checkedFiles++
                    val content = IdeApiClient.readFile(group.path)
                    if (content == null) {
                        failure = L.ide.projectSearch.readFailed(group.relativePath)
                        break
                    }
                    totalBytes += content.length.toLong() * 2
                    if (totalBytes > MAX_PREVIEW_BYTES) {
                        failure = L.ide.projectSearch.tooManyFiles(MAX_PREVIEW_FILES, (MAX_PREVIEW_BYTES / (1024 * 1024)).toInt())
                        break
                    }
                    val result = withContext(Dispatchers.Default) {
                        ProjectSearch.replaceAll(content, compiled.regex, replacement, options.regex)
                    }
                    if (result.error != null) {
                        failure = L.ide.projectSearch.invalidReplacement(result.error)
                        break
                    }
                    if (result.matchCount > 0) {
                        planned += PlannedFileReplace(
                            group.path, group.relativePath, content, result.content, result.matchCount, result.changes
                        )
                    }
                }
            } finally {
                state.replacing = false
            }
            if (gen != state.generation) return@launch
            when {
                failure != null -> state.error = failure
                planned.isEmpty() -> state.error = L.ide.projectSearch.noChanges
                else -> state.preview = ReplacementPreview(planned)
            }
        }
    }

    fun applyPreview(plan: ReplacementPreview) {
        state.preview = null
        state.replacing = true
        state.error = null
        val gen = state.generation
        scope.launch {
            var replacedFiles = 0
            var replacedMatches = 0
            var failed = 0
            try {
                for (file in plan.files) {
                    if (gen != state.generation) break
                    val expectedHash = withContext(Dispatchers.Default) { computeSha256(file.originalContent) }
                    val result = IdeApiClient.saveFileDetailed(
                        path = file.path,
                        content = file.newContent,
                        expectedHash = expectedHash,
                        force = false
                    )
                    if (result is FileSaveResult.Success) {
                        replacedFiles++
                        replacedMatches += file.matchCount
                        IdeDaemonManager.updateTabFromDisk(file.path, file.newContent, result.hash)
                    } else {
                        failed++
                    }
                }
            } finally {
                state.replacing = false
            }
            if (gen != state.generation) return@launch
            if (failed > 0 || replacedFiles > 0) {
                val message = when {
                    replacedFiles == 0 && failed > 0 -> L.ide.projectSearch.replaceFailed
                    failed > 0 -> L.ide.projectSearch.replacedWithFailures(replacedMatches, replacedFiles, failed)
                    else -> L.ide.projectSearch.replacedResult(replacedMatches, replacedFiles)
                }
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            }
            if (replacedFiles > 0) runSearch()
        }
    }

    if (projectPath.isNullOrBlank()) {
        Box(modifier = modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
            Text(
                text = L.ide.projectSearch.openProjectToSearch,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    Column(modifier = modifier.fillMaxSize()) {
        OutlinedTextField(
            value = state.query,
            onValueChange = { state.query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(L.ide.projectSearch.searchPlaceholder, fontSize = 13.sp) },
            textStyle = TextStyle(fontSize = 13.5.sp, fontFamily = FontFamily.Monospace),
            singleLine = true,
            shape = RoundedCornerShape(8.dp),
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(17.dp)) },
            trailingIcon = if (state.query.isNotEmpty()) {
                {
                    IconButton(
                        onClick = {
                            state.generation++
                            state.query = ""
                            state.matches = emptyList()
                            state.hasSearched = false
                            state.loading = false
                            state.replacing = false
                            state.error = null
                            state.preview = null
                            state.resultQuery = null
                            state.resultOptions = null
                        },
                        modifier = Modifier.a11yMinTouchTarget(talkBackOn).size(30.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = L.common.clear, modifier = Modifier.size(15.dp))
                    }
                }
            } else null,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { if (!state.loading && !state.replacing) runSearch() })
        )
        Spacer(modifier = Modifier.height(4.dp))
        OutlinedTextField(
            value = state.replacement,
            onValueChange = { state.replacement = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(L.ide.projectSearch.replacePlaceholder, fontSize = 13.sp) },
            textStyle = TextStyle(fontSize = 13.5.sp, fontFamily = FontFamily.Monospace),
            singleLine = true,
            shape = RoundedCornerShape(8.dp),
            leadingIcon = { Icon(Icons.Default.FindReplace, contentDescription = null, modifier = Modifier.size(17.dp)) }
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SearchToggleChip(L.ide.screen.aa, L.ide.projectSearch.matchCase, state.caseSensitive, talkBackOn) {
                state.caseSensitive = !state.caseSensitive
            }
            SearchToggleChip(".*", L.ide.projectSearch.useRegex, state.useRegex, talkBackOn) {
                state.useRegex = !state.useRegex
            }
            Spacer(modifier = Modifier.weight(1f))
            Button(
                onClick = { runSearch() },
                enabled = state.query.isNotEmpty() && !state.loading && !state.replacing,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier.height(34.dp)
            ) {
                if (state.loading) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Text(L.ide.projectSearch.search, fontSize = 12.sp)
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (state.matches.isNotEmpty()) {
                Text(
                    text = L.ide.projectSearch.matchCount(state.matches.size),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            OutlinedButton(
                onClick = { buildPreview() },
                enabled = state.resultsAreCurrent && state.query.isNotEmpty() && !state.replacing && !state.loading,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier.height(32.dp)
            ) {
                Icon(Icons.Default.FindReplace, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(L.ide.projectSearch.replaceAll, fontSize = 11.5.sp)
            }
        }
        state.error?.let { error ->
            Text(
                text = error,
                color = MaterialTheme.colorScheme.error,
                fontSize = 11.5.sp,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        if (state.hasSearched && !state.loading && state.matches.isEmpty() && state.error == null) {
            Box(
                modifier = Modifier.fillMaxWidth().weight(1f).padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = L.ide.projectSearch.noMatches,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f).padding(top = 2.dp)) {
                groups.forEach { group ->
                    item(key = "file:${group.path}") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = group.relativePath,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = L.ide.projectSearch.matchCount(group.matches.size),
                                    fontSize = 10.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { buildPreview(group) },
                                enabled = state.resultsAreCurrent && !state.replacing && !state.loading,
                                modifier = Modifier.a11yMinTouchTarget(talkBackOn).size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FindReplace,
                                    contentDescription = L.ide.projectSearch.replaceInFile,
                                    tint = ClaudeTerracotta,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                    items(group.matches.size, key = { index -> "${group.path}:${group.matches[index].lineNumber}:$index" }) { index ->
                        val match = group.matches[index]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenResult(group.path, match.lineNumber) }
                                .padding(horizontal = 4.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = match.lineNumber.toString(),
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.End,
                                modifier = Modifier.width(34.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = match.lineText.ifEmpty { " " },
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }

    state.preview?.let { plan ->
        AlertDialog(
            onDismissRequest = { if (!state.replacing) state.preview = null },
            title = { Text(L.ide.projectSearch.replacePreviewTitle, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = L.ide.projectSearch.replacePreviewSummary(plan.totalMatches, plan.files.size),
                        fontWeight = FontWeight.Medium
                    )
                    plan.files.forEachIndexed { index, file ->
                        if (index > 0) Spacer(modifier = Modifier.height(10.dp))
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = file.relativePath,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = L.ide.projectSearch.matchCount(file.matchCount),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        file.changes.forEach { change ->
                            Text(
                                text = "${change.lineNumber}: ${change.before.trim().take(120)}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = AppColors.danger,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "-> ${change.after.trim().take(120)}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = AppColors.info,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { applyPreview(plan) },
                    enabled = !state.replacing,
                    colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta)
                ) {
                    Text(L.ide.projectSearch.replace)
                }
            },
            dismissButton = {
                TextButton(onClick = { state.preview = null }, enabled = !state.replacing) {
                    Text(L.common.cancel)
                }
            }
        )
    }
}

@Composable
private fun SearchToggleChip(
    label: String,
    contentDescription: String,
    selected: Boolean,
    talkBackOn: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier
            .a11yMinTouchTarget(talkBackOn)
            .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onClick() })
            .semantics { this.contentDescription = contentDescription }
    ) {
        Box(modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp), contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
