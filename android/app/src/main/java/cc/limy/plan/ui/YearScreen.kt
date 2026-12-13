package cc.limy.plan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

@Composable
fun YearScreen(vm: AppViewModel, state: UiState) {
    val year = state.year
    val yearTodos = state.todos.count {
        runCatching { LocalDate.parse(it.date).year == year }.getOrDefault(false)
    }
    val activeMonths = (1..12).count { month ->
        state.todos.any {
            val d = runCatching { LocalDate.parse(it.date) }.getOrNull()
            d != null && d.year == year && d.monthValue == month
        } || state.notes.keys.any {
            val d = runCatching { LocalDate.parse(it) }.getOrNull()
            d != null && d.year == year && d.monthValue == month
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { vm.navigate(-1) }) {
                Icon(Icons.Rounded.ChevronLeft, contentDescription = "上一年")
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "$year 年",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "$yearTodos 项待办 · $activeMonths 个月有安排",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { vm.navigate(1) }) {
                Icon(Icons.Rounded.ChevronRight, contentDescription = "下一年")
            }
        }
        Spacer(Modifier.height(6.dp))
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items((1..12).toList()) { month ->
                MonthMiniCard(
                    year = year,
                    month = month,
                    state = state,
                    onClick = { vm.openMonth(year, month) },
                )
            }
        }
    }
}

@Composable
private fun MonthMiniCard(year: Int, month: Int, state: UiState, onClick: () -> Unit) {
    val cells = monthCells(year, month)
    val monthTodos = state.todos.count {
        val d = runCatching { LocalDate.parse(it.date) }.getOrNull()
        d != null && d.year == year && d.monthValue == month
    }
    val today = LocalDate.now()

    ShiguangCard(onClick = onClick) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "$month 月",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            Text(
                if (monthTodos > 0) "$monthTodos 项" else "空闲",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(6.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            cells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { date ->
                        val inMonth = date.monthValue == month
                        val key = date.toString()
                        val todos = state.todos.filter { it.date == key && !it.done }
                        val note = state.notes[key]?.isNotBlank() == true
                        val isToday = date == today
                        Box(
                            Modifier
                                .weight(1f)
                                .height(19.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    date.dayOfMonth.toString(),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                                    color = when {
                                        !inMonth -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
                                        isToday -> MaterialTheme.colorScheme.primary
                                        todos.isNotEmpty() -> MaterialTheme.colorScheme.onSurface
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                                if (inMonth) {
                                    if (todos.isNotEmpty()) {
                                        val color = statusColor(state.statuses, todos.first().statusId)
                                            ?: MaterialTheme.colorScheme.primary
                                        Box(
                                            Modifier
                                                .size(3.dp)
                                                .clip(CircleShape)
                                                .background(color)
                                        )
                                    } else if (note) {
                                        Box(
                                            Modifier
                                                .size(3.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                                        )
                                    } else {
                                        Spacer(Modifier.height(3.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
