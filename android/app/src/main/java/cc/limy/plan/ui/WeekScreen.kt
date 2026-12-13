package cc.limy.plan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate

@Composable
fun WeekScreen(vm: AppViewModel, state: UiState) {
    val days = weekDays(state.weekStart)
    val weekTodos = state.todos.count { it.date in days.map { d -> d.toString() } }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { vm.navigate(-1) }) {
                    Icon(Icons.Rounded.ChevronLeft, contentDescription = "上一周")
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "第 ${isoWeekNumber(state.weekStart)} 周",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "${weekRangeLabel(state.weekStart)} · $weekTodos 项待办",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { vm.navigate(1) }) {
                    Icon(Icons.Rounded.ChevronRight, contentDescription = "下一周")
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.goToday() }, modifier = Modifier.weight(1f)) { Text("回到本周") }
            }
        }
        items(days.size) { index ->
            WeekDayCard(vm, state, days[index])
        }
    }
}

@Composable
private fun WeekDayCard(vm: AppViewModel, state: UiState, date: LocalDate) {
    val key = date.toString()
    val todos = state.todos.filter { it.date == key }
        .sortedWith(compareBy({ it.done }, { it.sortOrder }))
    val note = state.notes[key].orEmpty()
    val isToday = date == LocalDate.now()
    ShiguangCard(onClick = { vm.openDay(date) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(52.dp)) {
                Text(
                    weekdayCn(date),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    date.dayOfMonth.toString(),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                if (todos.isEmpty() && note.isBlank()) {
                    Text(
                        "这一天还空着",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    if (todos.isNotEmpty()) {
                        Text(
                            "${todos.count { !it.done }} 项待办",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(2.dp))
                    }
                    todos.take(4).forEach { todo ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val color = statusColor(state.statuses, todo.statusId) ?: MaterialTheme.colorScheme.primary
                            Box(
                                Modifier
                                    .size(5.dp)
                                    .clip(androidx.compose.foundation.shape.CircleShape)
                                    .background(color)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                todo.title,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                textDecoration = if (todo.done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                                color = if (todo.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    if (todos.size > 4) {
                        Text(
                            "+${todos.size - 4} 项",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (note.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "记事：${note.replace("\n", " ")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (isToday) {
                Spacer(Modifier.width(6.dp))
                Surface(
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Text(
                        "今天",
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }
    }
}
