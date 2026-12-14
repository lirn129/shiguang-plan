package cc.limy.plan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

@Composable
fun MonthScreen(vm: AppViewModel, state: UiState) {
    val year = state.year
    val month = state.month
    val today = LocalDate.now()
    val cells = monthCells(year, month)
    val monthTodos = state.todos.count {
        val d = runCatching { LocalDate.parse(it.date) }.getOrNull()
        d != null && d.year == year && d.monthValue == month
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { vm.navigate(-1) }) {
                Icon(Icons.Rounded.ChevronLeft, contentDescription = "上个月")
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "${month} 月",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "$year 年 · $monthTodos 项安排",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { vm.navigate(1) }) {
                Icon(Icons.Rounded.ChevronRight, contentDescription = "下个月")
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            WEEKDAYS_SHORT.forEach { label ->
                Text(
                    label,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            cells.chunked(7).forEach { week ->
                Row(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    week.forEach { date ->
                        MonthCell(
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            date = date,
                            inMonth = date.monthValue == month,
                            isToday = date == today,
                            state = state,
                            onClick = { vm.openDay(date) },
                            onClickNote = { vm.openDay(date, "note") },
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        TextButton(
            onClick = { vm.goToday() },
            modifier = Modifier.align(Alignment.CenterHorizontally),
        ) { Text("回到今天") }
    }
}

@Composable
private fun MonthCell(
    modifier: Modifier,
    date: LocalDate,
    inMonth: Boolean,
    isToday: Boolean,
    state: UiState,
    onClick: () -> Unit,
    onClickNote: () -> Unit,
) {
    val key = date.toString()
    val todos = state.todos.filter { it.date == key }
    val noteText = state.notes[key].orEmpty().trim()
    val hasNote = noteText.isNotBlank()
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier
            .clip(shape)
            .background(
                when {
                    !inMonth -> MaterialTheme.colorScheme.background
                    isToday -> MaterialTheme.colorScheme.primaryContainer
                    else -> MaterialTheme.colorScheme.surface
                }
            )
            .border(
                1.dp,
                when {
                    !inMonth -> MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                    isToday -> MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                    else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                },
                shape,
            )
            .then(if (inMonth) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(5.dp),
    ) {
        Column {
            Text(
                "${date.dayOfMonth}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                color = when {
                    !inMonth -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                    isToday -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurface
                },
            )
            if (inMonth && todos.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                todos.take(2).forEach { todo ->
                    val color = statusColor(state.statuses, todo.statusId) ?: MaterialTheme.colorScheme.primary
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (todo.done) color.copy(alpha = 0.35f) else color)
                    )
                    Spacer(Modifier.height(2.dp))
                }
                if (todos.size > 2) {
                    Text(
                        "+${todos.size - 2}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else if (inMonth && hasNote) {
                Spacer(Modifier.height(2.dp))
                Text(
                    noteText.replace(Regex("\\s+"), " "),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onClickNote),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, lineHeight = 10.sp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (inMonth && hasNote) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
            )
        }
    }
}
