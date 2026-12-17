package cc.limy.plan.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.limy.plan.data.Note
import cc.limy.plan.data.NoteCategory
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private sealed class NoteFilter {
    data object All : NoteFilter()
    data object Favorite : NoteFilter()
    data object Uncategorized : NoteFilter()
    data class Category(val id: Long) : NoteFilter()
}

private data class CategoryDialogState(
    val mode: String,
    val id: Long?,
    val parentId: Long?,
    val name: String,
)

private data class FlatCategory(val category: NoteCategory, val depth: Int)

private fun flattenCategories(categories: List<NoteCategory>): List<FlatCategory> {
    val activeIds = categories.map { it.id }.toSet()
    val result = mutableListOf<FlatCategory>()
    fun walk(parentId: Long?, depth: Int) {
        categories
            .filter { category ->
                val effectiveParent = category.parentId?.takeIf { it in activeIds && it != category.id }
                effectiveParent == parentId
            }
            .sortedWith(compareBy({ it.sortOrder }, { it.id }))
            .forEach { category ->
                result += FlatCategory(category, depth)
                walk(category.id, depth + 1)
            }
    }
    walk(null, 0)
    return result
}

private fun noteDisplayTitle(note: Note): String = note.title.trim().ifEmpty { "无标题记事" }

private fun noteSnippet(note: Note): String =
    note.content.replace(Regex("\\s+"), " ").trim().ifEmpty { "暂无内容" }

private fun formatNoteTime(iso: String): String {
    if (iso.isBlank()) return "刚刚"
    return runCatching {
        val date = Instant.parse(iso).atZone(ZoneId.systemDefault())
        val now = LocalDate.now()
        when {
            date.toLocalDate() == now -> date.format(DateTimeFormatter.ofPattern("HH:mm"))
            date.year == now.year -> "${date.monthValue}月${date.dayOfMonth}日"
            else -> "${date.year}年${date.monthValue}月${date.dayOfMonth}日"
        }
    }.getOrDefault("")
}

private fun categoryLabel(item: FlatCategory): String {
    val prefix = if (item.depth > 0) "　".repeat(item.depth - 1) + "└ " else ""
    return prefix + item.category.name
}

@Composable
fun NotesScreen(vm: AppViewModel, state: UiState) {
    var filter by remember { mutableStateOf<NoteFilter>(NoteFilter.All) }
    var query by remember { mutableStateOf("") }
    var tagFilter by remember { mutableStateOf<String?>(null) }
    var showCategories by remember { mutableStateOf(false) }
    var categoryDialog by remember { mutableStateOf<CategoryDialogState?>(null) }
    var deletingCategory by remember { mutableStateOf<NoteCategory?>(null) }
    val scope = rememberCoroutineScope()

    val activeNote = state.notes.firstOrNull { it.id == state.activeNoteId }
    val flat = remember(state.noteCategories) { flattenCategories(state.noteCategories) }
    val activeCategoryIds = remember(state.noteCategories) { state.noteCategories.map { it.id }.toSet() }

    LaunchedEffect(state.noteCategories) {
        val current = filter
        if (current is NoteFilter.Category && state.noteCategories.none { it.id == current.id }) {
            filter = NoteFilter.All
        }
    }

    val allTags = remember(state.notes) {
        state.notes.flatMap { it.tags }.distinct().sorted()
    }
    LaunchedEffect(allTags) {
        if (tagFilter != null && !allTags.contains(tagFilter)) tagFilter = null
    }

    val filterTitle = when (val current = filter) {
        NoteFilter.All -> "全部记事"
        NoteFilter.Favorite -> "收藏"
        NoteFilter.Uncategorized -> "未分类"
        is NoteFilter.Category -> state.noteCategories.firstOrNull { it.id == current.id }?.name ?: "分类"
    }

    val scopedNotes = remember(state.notes, state.noteCategories, filter) {
        when (val current = filter) {
            NoteFilter.All -> state.notes
            NoteFilter.Favorite -> state.notes.filter { it.favorite }
            NoteFilter.Uncategorized -> state.notes.filter { it.categoryId == null || it.categoryId !in activeCategoryIds }
            is NoteFilter.Category -> {
                val ids = categoryDescendantIds(state.noteCategories, current.id).toSet()
                state.notes.filter { it.categoryId != null && it.categoryId in ids }
            }
        }
    }
    val filteredNotes = remember(scopedNotes, query, tagFilter) {
        var list = scopedNotes
        if (tagFilter != null) list = list.filter { tagFilter in it.tags }
        val keyword = query.trim()
        if (keyword.isNotEmpty()) {
            list = list.filter { note ->
                note.title.contains(keyword, ignoreCase = true) ||
                    note.content.contains(keyword, ignoreCase = true) ||
                    note.tags.any { it.contains(keyword, ignoreCase = true) }
            }
        }
        list.sortedWith(
            compareByDescending<Note> { it.pinned }
                .thenByDescending { it.updatedAt }
                .thenByDescending { it.id }
        )
    }

    fun newNoteCategoryId(): Long? = when (val current = filter) {
        is NoteFilter.Category -> current.id
        else -> null
    }

    if (activeNote != null) {
        NoteEditorScreen(vm, state, activeNote, flat)
    } else {
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        filterTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "${filteredNotes.size} 篇记事",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(
                    onClick = { showCategories = true },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("分类")
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { vm.createNote(newNoteCategoryId()) },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("新建")
                }
            }

            Spacer(Modifier.height(10.dp))

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("搜索记事标题、正文、标签") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "清空", modifier = Modifier.size(16.dp))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
            )

            if (allTags.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(
                        selected = tagFilter == null,
                        onClick = { tagFilter = null },
                        label = { Text("全部标签") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    )
                    allTags.forEach { tag ->
                        FilterChip(
                            selected = tagFilter == tag,
                            onClick = { tagFilter = if (tagFilter == tag) null else tag },
                            label = { Text("#$tag") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            if (filteredNotes.isEmpty()) {
                Column(
                    Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.height(64.dp))
                    Box(
                        Modifier
                            .size(60.dp)
                            .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(18.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Edit,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        if (query.isNotBlank() || tagFilter != null) "没有匹配的记事" else "这里还没有记事",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (query.isNotBlank() || tagFilter != null) "换个关键词或清除筛选试试" else "记事不再绑定日期，随时记录想法和笔记",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (query.isBlank() && tagFilter == null) {
                        Spacer(Modifier.height(14.dp))
                        Button(onClick = { vm.createNote(newNoteCategoryId()) }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("新建记事")
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(filteredNotes, key = { it.id }) { note ->
                        NoteListCard(
                            note = note,
                            categoryName = state.noteCategories.firstOrNull { it.id == note.categoryId }?.name ?: "未分类",
                            onClick = { vm.selectNote(note.id) },
                        )
                    }
                }
            }
        }
    }

    if (showCategories) {
        CategorySheet(
            state = state,
            filter = filter,
            onDismiss = { showCategories = false },
            onSelect = { selected ->
                filter = selected
                showCategories = false
            },
            onNewRoot = {
                showCategories = false
                categoryDialog = CategoryDialogState("create", null, null, "")
            },
            onNewChild = { category ->
                showCategories = false
                categoryDialog = CategoryDialogState("create", null, category.id, "")
            },
            onEdit = { category ->
                showCategories = false
                categoryDialog = CategoryDialogState("edit", category.id, category.parentId, category.name)
            },
            onDelete = { category ->
                showCategories = false
                deletingCategory = category
            },
        )
    }

    categoryDialog?.let { dialog ->
        CategoryEditDialog(
            dialog = dialog,
            categories = state.noteCategories,
            onDismiss = { categoryDialog = null },
            onSave = { name, parentId ->
                scope.launch {
                    val ok = if (dialog.mode == "create") {
                        vm.createNoteCategory(name, parentId)
                    } else {
                        val id = dialog.id
                        if (id != null) vm.updateNoteCategory(id, name, parentId) else false
                    }
                    if (ok) categoryDialog = null
                }
            },
        )
    }

    deletingCategory?.let { category ->
        val ids = categoryDescendantIds(state.noteCategories, category.id)
        val idSet = ids.toSet()
        val childCount = ids.size - 1
        val noteCount = state.notes.count { it.categoryId != null && it.categoryId in idSet }
        val suffix = if (childCount > 0) "及其 $childCount 个子分类" else ""
        val message = if (noteCount > 0) {
            "删除分类「${category.name}」${suffix}后，该分类下的 $noteCount 篇记事将移动到「未分类」。"
        } else {
            "确定删除分类「${category.name}」${suffix}吗？"
        }
        AlertDialog(
            onDismissRequest = { deletingCategory = null },
            title = { Text("删除分类") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = {
                    deletingCategory = null
                    val current = filter
                    if (current is NoteFilter.Category && current.id in idSet) filter = NoteFilter.Uncategorized
                    scope.launch { vm.deleteNoteCategory(category.id) }
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deletingCategory = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun NoteListCard(note: Note, categoryName: String, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    noteDisplayTitle(note),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (note.pinned) {
                    Icon(
                        Icons.Rounded.PushPin,
                        contentDescription = "已置顶",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                }
                if (note.favorite) {
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        Icons.Rounded.Star,
                        contentDescription = "已收藏",
                        tint = Color(0xFFF59E0B),
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                noteSnippet(note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                Text(
                    "${formatNoteTime(note.updatedAt)} · $categoryName",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                note.tags.take(3).forEach { tag ->
                    Spacer(Modifier.width(5.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            "#$tag",
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                        )
                    }
                }
                if (note.tags.size > 3) {
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "+${note.tags.size - 3}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoteEditorScreen(
    vm: AppViewModel,
    state: UiState,
    note: Note,
    flat: List<FlatCategory>,
) {
    var tagInput by remember(note.id) { mutableStateOf("") }
    var categoryMenu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val categoryName = state.noteCategories.firstOrNull { it.id == note.categoryId }?.name ?: "未分类"

    Column(
        Modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.selectNote(null) }) {
                Icon(Icons.Rounded.ArrowBack, contentDescription = "返回记事列表")
            }
            Text(
                "记事",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { vm.toggleNotePinned(note.id) }) {
                Icon(
                    Icons.Rounded.PushPin,
                    contentDescription = if (note.pinned) "取消置顶" else "置顶记事",
                    tint = if (note.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(onClick = { vm.toggleNoteFavorite(note.id) }) {
                Icon(
                    Icons.Rounded.Star,
                    contentDescription = if (note.favorite) "取消收藏" else "收藏记事",
                    tint = if (note.favorite) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(21.dp),
                )
            }
            IconButton(onClick = { confirmDelete = true }) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = "删除记事",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(21.dp),
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 4.dp),
        ) {
            Text(
                "分类",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(8.dp))
            Box {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.clickable { categoryMenu = true },
                ) {
                    Row(
                        Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(4.dp))
                        Text(categoryName, style = MaterialTheme.typography.labelMedium)
                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                }
                DropdownMenu(expanded = categoryMenu, onDismissRequest = { categoryMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("未分类") },
                        onClick = {
                            categoryMenu = false
                            vm.moveNoteToCategory(note.id, null)
                        },
                    )
                    flat.forEach { item ->
                        DropdownMenuItem(
                            text = { Text(categoryLabel(item)) },
                            onClick = {
                                categoryMenu = false
                                vm.moveNoteToCategory(note.id, item.category.id)
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Text(
                "更新于 ${formatNoteTime(note.updatedAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(6.dp))

        BasicTextField(
            value = note.title,
            onValueChange = { vm.updateNoteTitle(note.id, it) },
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            textStyle = MaterialTheme.typography.headlineSmall.copy(
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
            ),
            singleLine = true,
            decorationBox = { inner ->
                Box {
                    if (note.title.isEmpty()) {
                        Text(
                            "无标题记事",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        )
                    }
                    inner()
                }
            },
        )

        Spacer(Modifier.height(4.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            note.tags.forEach { tag ->
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Row(
                        Modifier.padding(start = 9.dp, end = 3.dp, top = 3.dp, bottom = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "#$tag",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Spacer(Modifier.width(2.dp))
                        Box(
                            Modifier
                                .size(18.dp)
                                .clickable { vm.removeNoteTag(note.id, tag) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "移除标签",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                                modifier = Modifier.size(12.dp),
                            )
                        }
                    }
                }
            }
            BasicTextField(
                value = tagInput,
                onValueChange = { value ->
                    if (value.endsWith(",") || value.endsWith("，")) {
                        vm.addNoteTag(note.id, value.dropLast(1))
                        tagInput = ""
                    } else {
                        tagInput = value.take(24)
                    }
                },
                modifier = Modifier
                    .widthIn(min = 130.dp)
                    .padding(vertical = 4.dp),
                textStyle = TextStyle(
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 13.sp,
                ),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    vm.addNoteTag(note.id, tagInput)
                    tagInput = ""
                }),
                decorationBox = { inner ->
                    Box {
                        if (tagInput.isEmpty()) {
                            Text(
                                "添加标签，回车确认",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            )
                        }
                        inner()
                    }
                },
            )
        }

        HorizontalDivider(
            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
        )

        BasicTextField(
            value = note.content,
            onValueChange = { vm.updateNoteContent(note.id, it) },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(vertical = 8.dp),
            textStyle = MaterialTheme.typography.bodyLarge.copy(
                color = MaterialTheme.colorScheme.onSurface,
                lineHeight = 25.sp,
            ),
            decorationBox = { inner ->
                Box {
                    if (note.content.isEmpty()) {
                        Text(
                            "开始写点什么…",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        )
                    }
                    inner()
                }
            },
        )

        Row(
            Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "${note.content.length} 字",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "自动保存",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除记事") },
            text = { Text("确定删除「${noteDisplayTitle(note)}」吗？此操作无法撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    vm.deleteNote(note.id)
                    vm.selectNote(null)
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategorySheet(
    state: UiState,
    filter: NoteFilter,
    onDismiss: () -> Unit,
    onSelect: (NoteFilter) -> Unit,
    onNewRoot: () -> Unit,
    onNewChild: (NoteCategory) -> Unit,
    onEdit: (NoteCategory) -> Unit,
    onDelete: (NoteCategory) -> Unit,
) {
    val flat = remember(state.noteCategories) { flattenCategories(state.noteCategories) }
    val activeIds = remember(state.noteCategories) { state.noteCategories.map { it.id }.toSet() }
    val favoriteCount = state.notes.count { it.favorite }
    val uncategorizedCount = state.notes.count { it.categoryId == null || it.categoryId !in activeIds }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "记事分类",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onNewRoot) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("新建分类")
                }
            }
            Spacer(Modifier.height(4.dp))
            LazyColumn(Modifier.heightIn(max = 440.dp)) {
                item {
                    CategorySmartRow(
                        icon = Icons.Rounded.FolderOpen,
                        label = "全部记事",
                        count = state.notes.size,
                        selected = filter == NoteFilter.All,
                        onClick = { onSelect(NoteFilter.All) },
                    )
                }
                item {
                    CategorySmartRow(
                        icon = Icons.Rounded.Star,
                        label = "收藏",
                        count = favoriteCount,
                        selected = filter == NoteFilter.Favorite,
                        onClick = { onSelect(NoteFilter.Favorite) },
                    )
                }
                item {
                    CategorySmartRow(
                        icon = Icons.Rounded.Inbox,
                        label = "未分类",
                        count = uncategorizedCount,
                        selected = filter == NoteFilter.Uncategorized,
                        onClick = { onSelect(NoteFilter.Uncategorized) },
                    )
                }
                item {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 6.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                    )
                }
                if (flat.isEmpty()) {
                    item {
                        Text(
                            "还没有自定义分类，点击右上角「新建分类」创建",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 16.dp, horizontal = 4.dp),
                        )
                    }
                }
                items(flat, key = { it.category.id }) { item ->
                    val selected = filter is NoteFilter.Category && filter.id == item.category.id
                    val noteCount = state.notes.count {
                        it.categoryId != null && it.categoryId in categoryDescendantIds(state.noteCategories, item.category.id)
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(NoteFilter.Category(item.category.id)) }
                            .background(
                                if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                RoundedCornerShape(10.dp),
                            )
                            .padding(start = (8 + item.depth * 16).dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            item.category.name,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            noteCount.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        IconButton(onClick = { onNewChild(item.category) }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.CreateNewFolder, contentDescription = "新建子分类", modifier = Modifier.size(17.dp))
                        }
                        IconButton(onClick = { onEdit(item.category) }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.Edit, contentDescription = "编辑分类", modifier = Modifier.size(17.dp))
                        }
                        IconButton(onClick = { onDelete(item.category) }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除分类", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategorySmartRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                RoundedCornerShape(10.dp),
            )
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(17.dp),
        )
        Spacer(Modifier.width(9.dp))
        Text(
            label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        )
        Text(
            count.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CategoryEditDialog(
    dialog: CategoryDialogState,
    categories: List<NoteCategory>,
    onDismiss: () -> Unit,
    onSave: (String, Long?) -> Unit,
) {
    var name by remember(dialog) { mutableStateOf(dialog.name) }
    var parentId by remember(dialog) { mutableStateOf(dialog.parentId) }
    var parentMenu by remember { mutableStateOf(false) }
    val flat = remember(categories) { flattenCategories(categories) }
    val excluded = remember(dialog, categories) {
        dialog.id?.let { categoryDescendantIds(categories, it).toSet() } ?: emptySet()
    }
    val options = flat.filter { it.category.id !in excluded }
    val parentName = parentId?.let { id -> categories.firstOrNull { it.id == id }?.name } ?: "无（顶层分类）"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (dialog.mode == "edit") "编辑分类" else if (dialog.parentId != null) "新建子分类" else "新建分类") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("分类名称") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "上级分类",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Box {
                    OutlinedButton(
                        onClick = { parentMenu = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(parentName, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    DropdownMenu(
                        expanded = parentMenu,
                        onDismissRequest = { parentMenu = false },
                        modifier = Modifier.heightIn(max = 320.dp),
                    ) {
                        DropdownMenuItem(
                            text = { Text("无（顶层分类）") },
                            onClick = {
                                parentId = null
                                parentMenu = false
                            },
                        )
                        options.forEach { item ->
                            DropdownMenuItem(
                                text = { Text(categoryLabel(item)) },
                                onClick = {
                                    parentId = item.category.id
                                    parentMenu = false
                                },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name, parentId) },
                enabled = name.isNotBlank(),
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
