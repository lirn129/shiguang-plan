package cc.limy.plan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import cc.limy.plan.data.Todo
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DaySheet(vm: AppViewModel, state: UiState, dateKey: String) {
    val date = runCatching { LocalDate.parse(dateKey) }.getOrNull() ?: return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var tab by remember(dateKey, state.dayTab) {
        mutableIntStateOf(if (state.dayTab == "note") 1 else 0)
    }
    val todos = state.todos.filter { it.date == dateKey }
        .sortedWith(compareBy({ it.done }, { it.sortOrder }))
    val initialNote = state.notes[dateKey].orEmpty()
    var noteText by remember(dateKey) { mutableStateOf(initialNote) }
    var noteSaved by remember(dateKey) { mutableStateOf(if (initialNote.isBlank()) "自动保存" else "已保存") }
    var todoTitle by remember(dateKey) { mutableStateOf("") }

    LaunchedEffect(noteText) {
        if (noteText != (state.notes[dateKey].orEmpty())) {
            kotlinx.coroutines.delay(600)
            vm.saveNote(dateKey, noteText)
            noteSaved = "已保存"
        }
    }

    val close: () -> Unit = {
        if (tab == 1 && noteText != state.notes[dateKey].orEmpty()) {
            vm.saveNote(dateKey, noteText)
        }
        vm.closeDay()
    }

    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { BottomSheetDefaults.DragHandle() },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            "${date.dayOfMonth}",
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "${date.monthValue} 月 · ${weekdayCn(date)}",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(bottom = 5.dp),
                        )
                    }
                    Text(
                        relativeLabel(date),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = close) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭")
                }
            }
            Spacer(Modifier.height(8.dp))
            TabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.surface) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("待办 ${todos.size}") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("记事") })
            }
            Spacer(Modifier.height(10.dp))
            if (tab == 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = todoTitle,
                        onValueChange = { todoTitle = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("添加一条待办，回车保存…") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            vm.addTodo(dateKey, todoTitle, state.statuses.firstOrNull()?.id)
                            todoTitle = ""
                        }),
                    )
                    Spacer(Modifier.width(8.dp))
                    FilledIconButton(
                        onClick = {
                            vm.addTodo(dateKey, todoTitle, state.statuses.firstOrNull()?.id)
                            todoTitle = ""
                        },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "添加")
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (todos.isEmpty()) {
                    Text(
                        "这一天还没有待办，在上方输入一条吧。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 18.dp),
                    )
                } else {
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(todos, key = { it.id }) { todo ->
                            DayTodoRow(vm, state, todo)
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it; noteSaved = "保存中…" },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 220.dp, max = 360.dp),
                    placeholder = { Text("写给今天，写给自己…") },
                    shape = RoundedCornerShape(14.dp),
                )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        "${noteText.length} 字",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        noteSaved,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun DayTodoRow(vm: AppViewModel, state: UiState, todo: Todo) {
    var menuOpen by remember { mutableStateOf(false) }
    val status = state.statuses.firstOrNull { it.id == todo.statusId }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(20.dp)
                .clip(CircleShape)
                .border(
                    1.5.dp,
                    if (todo.done) androidx.compose.ui.graphics.Color.Transparent else MaterialTheme.colorScheme.outline,
                    CircleShape,
                )
                .background(if (todo.done) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent)
                .clickable { vm.toggleTodo(todo.id, !todo.done) },
            contentAlignment = Alignment.Center,
        ) {
            if (todo.done) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(12.dp),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            todo.title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            textDecoration = if (todo.done) TextDecoration.LineThrough else null,
            color = if (todo.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
        Box {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = (status?.let { colorFromHex(it.color) } ?: MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.13f),
                modifier = Modifier.clickable { menuOpen = true },
            ) {
                Text(
                    status?.name ?: "无状态",
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = status?.let { colorFromHex(it.color) } ?: MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                state.statuses.forEach { item ->
                    DropdownMenuItem(
                        text = { Text(item.name) },
                        onClick = {
                            menuOpen = false
                            vm.setTodoStatus(todo.id, item.id)
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text("无状态") },
                    onClick = {
                        menuOpen = false
                        vm.setTodoStatus(todo.id, null)
                    },
                )
            }
        }
        IconButton(onClick = { vm.deleteTodo(todo.id) }, modifier = Modifier.size(34.dp)) {
            Icon(
                Icons.Rounded.DeleteOutline,
                contentDescription = "删除",
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
