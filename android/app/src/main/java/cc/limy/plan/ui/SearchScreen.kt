package cc.limy.plan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import cc.limy.plan.data.Note
import java.time.LocalDate

@Composable
fun SearchScreen(vm: AppViewModel, state: UiState) {
    var query by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    val keyword = query.trim()
    val todoResults = if (keyword.isBlank()) emptyList() else state.todos.filter {
        it.title.contains(keyword, ignoreCase = true)
    }.sortedByDescending { it.date }
    val noteResults = if (keyword.isBlank()) emptyList() else state.notes.filter { note ->
        note.title.contains(keyword, ignoreCase = true) ||
            noteHtmlPlainText(note.content).contains(keyword, ignoreCase = true) ||
            note.tags.any { it.contains(keyword, ignoreCase = true) }
    }.sortedWith(
        compareByDescending<Note> { it.pinned }
            .thenByDescending { it.updatedAt }
            .thenByDescending { it.id }
    )

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { vm.closeSearch() }) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = "返回")
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester),
                    placeholder = { Text("搜索待办、记事标题、正文、标签…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                )
                Spacer(Modifier.width(8.dp))
            }
            if (keyword.isBlank()) {
                Column(
                    Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.height(80.dp))
                    Text(
                        "输入关键词，找待办和记事",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Text(
                    "${todoResults.size + noteResults.size} 条结果",
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (todoResults.isNotEmpty()) {
                        item { ResultSection("待办") }
                        items(todoResults, key = { "t${it.id}" }) { todo ->
                            ResultRow(
                                type = "待办",
                                title = highlight(todo.title, keyword),
                                subtitle = "${todo.date}${if (todo.done) " · 已完成" else ""}",
                                onClick = {
                                    vm.closeSearch()
                                    vm.openDay(LocalDate.parse(todo.date))
                                },
                            )
                        }
                    }
                    if (noteResults.isNotEmpty()) {
                        item { ResultSection("记事") }
                        items(noteResults, key = { "n${it.id}" }) { note ->
                            val clean = noteHtmlPlainText(note.content)
                            val title = note.title.trim().ifEmpty { "无标题记事" }
                            val categoryName = state.noteCategories.firstOrNull { it.id == note.categoryId }?.name ?: "未分类"
                            val titleMatches = note.title.contains(keyword, ignoreCase = true)
                            ResultRow(
                                type = "记事",
                                title = highlight(title, keyword),
                                subtitle = buildString {
                                    append(categoryName)
                                    if (note.tags.isNotEmpty()) append(" · #${note.tags.joinToString(" #")}")
                                    if (!titleMatches && clean.isNotBlank()) {
                                        append(" · ")
                                        append(snippetAround(clean, keyword))
                                    }
                                },
                                onClick = {
                                    vm.closeSearch()
                                    vm.openNote(note.id)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultSection(title: String) {
    Text(
        title,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 4.dp),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ResultRow(
    type: String,
    title: androidx.compose.ui.text.AnnotatedString,
    subtitle: String,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Text(
                        type,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
    }
}

private fun snippetAround(text: String, keyword: String, radius: Int = 24): String {
    val index = text.indexOf(keyword, ignoreCase = true)
    if (index < 0) return text.take(60)
    val start = (index - radius).coerceAtLeast(0)
    val end = (index + keyword.length + radius).coerceAtMost(text.length)
    return (if (start > 0) "…" else "") + text.substring(start, end) + (if (end < text.length) "…" else "")
}

private fun highlight(text: String, keyword: String): androidx.compose.ui.text.AnnotatedString = buildAnnotatedString {
    if (keyword.isBlank()) { append(text); return@buildAnnotatedString }
    var start = 0
    while (true) {
        val index = text.indexOf(keyword, start, ignoreCase = true)
        if (index < 0) { append(text.substring(start)); break }
        append(text.substring(start, index))
        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = androidx.compose.ui.graphics.Color.Unspecified)) {
            append(text.substring(index, index + keyword.length))
        }
        start = index + keyword.length
    }
}
