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
    val todos = state.todos.filter { it.date == dateKey }
        .sortedWith(compareBy({ it.done }, { it.sortOrder }))
    var todoTitle by remember(dateKey) { mutableStateOf("") }

    val close: () -> Unit = { vm.closeDay() }

    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = sheetState,
        modifier = Modifier.fillMaxHeight(),
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { BottomSheetDefaults.DragHandle() },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .imePadding()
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
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "待办 ${todos.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "${todos.count { !it.done }} 项未完成",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(10.dp))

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
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    Text(
                        "这一天还没有待办，在上方输入一条吧。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 18.dp),
                    )
                }
            } else {
                LazyColumn(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    items(todos, key = { it.id }) { todo ->
                        DayTodoRow(vm, state, todo)
                    }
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
