package cc.limy.plan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import cc.limy.plan.data.Note
import cc.limy.plan.data.Todo
import cc.limy.plan.data.todayKey
import java.time.LocalDate

private val QUOTES = listOf(
    "把日子过成自己喜欢的样子。",
    "慢慢来，比较快。",
    "认真生活，就能找到藏起来的糖果。",
    "今天也要好好吃饭，好好休息。",
    "一点一点，把想做的事变成做过的事。",
    "留一点空白，给不期而遇的惊喜。",
)

@Composable
fun HomeScreen(vm: AppViewModel, state: UiState) {
    val today = LocalDate.now()
    val todayKey = todayKey()
    val todayTodos = state.todos.filter { it.date == todayKey }
        .sortedWith(compareBy({ it.done }, { it.sortOrder }))
    val doneToday = todayTodos.count { it.done }
    val monthTodos = state.todos.count {
        val d = runCatching { LocalDate.parse(it.date) }.getOrNull()
        d != null && d.year == today.year && d.monthValue == today.monthValue
    }
    val quote = QUOTES[today.dayOfYear % QUOTES.size]
    val hour = java.time.LocalTime.now().hour
    val greeting = when {
        hour < 6 -> "夜深了"
        hour < 9 -> "早上好"
        hour < 12 -> "上午好"
        hour < 14 -> "中午好"
        hour < 18 -> "下午好"
        else -> "晚上好"
    }
    val upcoming = (1..7).map { today.plusDays(it.toLong()) }
        .map { date -> date to state.todos.filter { it.date == date.toString() && !it.done } }
        .filter { it.second.isNotEmpty() }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            HeroCard(
                date = today,
                greeting = greeting,
                quote = quote,
                todayCount = todayTodos.size,
                doneCount = doneToday,
                monthCount = monthTodos,
                onAddTodo = { vm.openDay(today) },
                onAddNote = { vm.createNote() },
                onOpenMonth = { vm.setView(ViewMode.MONTH) },
                onOpenYear = { vm.setView(ViewMode.YEAR) },
            )
        }
        item {
            TodayCard(
                vm = vm,
                state = state,
                today = today,
                todos = todayTodos,
            )
        }
        item {
            RecentNotesCard(vm, state)
        }
        item {
            MiniMonthCard(
                state = state,
                year = today.year,
                month = today.monthValue,
                onOpenDay = { vm.openDay(it) },
                onOpenMonth = { vm.setView(ViewMode.MONTH) },
            )
        }
        item {
            UpcomingCard(state = state, upcoming = upcoming, onOpenDay = { vm.openDay(it) })
        }
    }
}

@Composable
private fun HeroCard(
    date: LocalDate,
    greeting: String,
    quote: String,
    todayCount: Int,
    doneCount: Int,
    monthCount: Int,
    onAddTodo: () -> Unit,
    onAddNote: () -> Unit,
    onOpenMonth: () -> Unit,
    onOpenYear: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        primary.copy(alpha = 0.14f),
                        MaterialTheme.colorScheme.surface,
                        secondary.copy(alpha = 0.10f),
                    )
                )
            )
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), shape)
            .padding(18.dp),
    ) {
        Text(
            "${date.year} 年 ${date.monthValue} 月 ${date.dayOfMonth} 日 · ${weekdayCn(date)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            buildAnnotatedString {
                append("$greeting，")
                withStyle(SpanStyle(color = primary)) { append("今天也要好好的") }
            },
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "「$quote」",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                buildAnnotatedString {
                    append("今天 "); withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("$todayCount") }
                    append(" 项待办"); append(" · "); append("已完成 ")
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("$doneCount") }
                    append(" · 本月 "); withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("$monthCount") }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onAddTodo, shape = RoundedCornerShape(12.dp)) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(4.dp))
                Text("新建待办")
            }
            OutlinedButton(onClick = onAddNote, shape = RoundedCornerShape(12.dp)) {
                Icon(Icons.Rounded.EditNote, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(4.dp))
                Text("新建记事")
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(onClick = onOpenMonth, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                Icon(Icons.Rounded.Today, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(3.dp))
                Text("打开月历", style = MaterialTheme.typography.labelMedium)
            }
            TextButton(onClick = onOpenYear, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                Text("全年总览", style = MaterialTheme.typography.labelMedium)
                Icon(Icons.Rounded.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(15.dp))
            }
        }
    }
}

@Composable
private fun TodayCard(vm: AppViewModel, state: UiState, today: LocalDate, todos: List<Todo>) {
    ShiguangCard {
        SectionTitle(
            "今日待办",
            if (todos.isEmpty()) "还没有安排" else "${todos.count { !it.done }} 项未完成",
            action = {
                TextButton(onClick = { vm.openDay(today) }) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                    Text("添加", style = MaterialTheme.typography.labelMedium)
                }
            },
        )
        Spacer(Modifier.height(6.dp))
        if (todos.isEmpty()) {
            EmptyState(
                icon = { Icon(Icons.Rounded.Coffee, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                title = "今天还没有待办",
                text = "把想做的事，写进今天。",
            )
        } else {
            todos.forEach { todo ->
                TodoLine(
                    todo = todo,
                    statuses = state.statuses,
                    onToggle = { vm.toggleTodo(todo.id, !todo.done) },
                    onClick = { vm.openDay(today) },
                )
            }
        }
    }
}

@Composable
private fun RecentNotesCard(vm: AppViewModel, state: UiState) {
    val notes = state.notes
        .filter { it.title.isNotBlank() || it.content.isNotBlank() }
        .sortedWith(
            compareByDescending<Note> { it.pinned }
                .thenByDescending { it.updatedAt }
                .thenByDescending { it.id }
        )
        .take(4)
    ShiguangCard {
        SectionTitle(
            "最近记事",
            if (notes.isEmpty()) "还没有记事" else "${state.notes.size} 篇",
            action = {
                TextButton(onClick = { vm.setView(ViewMode.NOTES) }) {
                    Text("全部", style = MaterialTheme.typography.labelMedium)
                    Icon(
                        Icons.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                }
            },
        )
        Spacer(Modifier.height(6.dp))
        if (notes.isEmpty()) {
            EmptyState(
                icon = {
                    Icon(
                        Icons.Rounded.EditNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                title = "还没有记事",
                text = "记事不再绑定日期，随时记录想法与笔记。",
            )
        } else {
            notes.forEach { note ->
                val categoryName = state.noteCategories.firstOrNull { it.id == note.categoryId }?.name ?: "未分类"
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { vm.openNote(note.id) }
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Box(Modifier.padding(7.dp)) {
                            Icon(
                                Icons.Rounded.EditNote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (note.pinned) {
                                Icon(
                                    Icons.Rounded.PushPin,
                                    contentDescription = "已置顶",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(12.dp),
                                )
                                Spacer(Modifier.width(3.dp))
                            }
                            Text(
                                note.title.trim().ifEmpty { "无标题记事" },
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (note.favorite) {
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    Icons.Rounded.Star,
                                    contentDescription = "已收藏",
                                    tint = Color(0xFFF59E0B),
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                        Text(
                            "${note.content.replace(Regex("\\s+"), " ").trim().ifEmpty { "暂无内容" }} · $categoryName",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniMonthCard(
    state: UiState,
    year: Int,
    month: Int,
    onOpenDay: (LocalDate) -> Unit,
    onOpenMonth: () -> Unit,
) {
    ShiguangCard {
        SectionTitle("$month 月", "$year 年", action = {
            TextButton(onClick = onOpenMonth) {
                Text("查看月历", style = MaterialTheme.typography.labelMedium)
                Icon(Icons.Rounded.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(15.dp))
            }
        })
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth()) {
            WEEKDAYS_SHORT.forEach { label ->
                Text(
                    label,
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        val cells = monthCells(year, month)
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { date ->
                    val inMonth = date.monthValue == month
                    val isToday = date == LocalDate.now()
                    val todosHere = state.todos.filter { it.date == date.toString() && !it.done }
                    Box(
                        Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .padding(1.dp)
                            .clip(CircleShape)
                            .then(
                                if (inMonth) Modifier.clickable { onOpenDay(date) } else Modifier
                            )
                            .background(if (isToday) MaterialTheme.colorScheme.primary else Color.Transparent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                date.dayOfMonth.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = when {
                                    !inMonth -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
                                    isToday -> MaterialTheme.colorScheme.onPrimary
                                    else -> MaterialTheme.colorScheme.onSurface
                                },
                            )
                            if (inMonth && todosHere.isNotEmpty()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(1.5.dp)) {
                                    todosHere.take(3).forEach { todo ->
                                        val color = statusColor(state.statuses, todo.statusId) ?: MaterialTheme.colorScheme.primary
                                        Box(
                                            Modifier
                                                .size(3.dp)
                                                .clip(CircleShape)
                                                .background(if (isToday) MaterialTheme.colorScheme.onPrimary else color)
                                        )
                                    }
                                }
                            } else {
                                Spacer(Modifier.height(4.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UpcomingCard(state: UiState, upcoming: List<Pair<LocalDate, List<Todo>>>, onOpenDay: (LocalDate) -> Unit) {
    ShiguangCard {
        SectionTitle("近期待办", "未来 7 天")
        Spacer(Modifier.height(6.dp))
        if (upcoming.isEmpty()) {
            EmptyState(
                icon = { Icon(Icons.Rounded.Coffee, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                title = "接下来没有待办",
                text = "没有安排，也是一种安排。",
            )
        } else {
            upcoming.forEach { (date, todos) ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onOpenDay(date) }
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(Modifier.width(58.dp)) {
                        Text(
                            "${date.monthValue}/${date.dayOfMonth}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            weekdayCn(date),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        todos.forEach { todo ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val color = statusColor(state.statuses, todo.statusId) ?: MaterialTheme.colorScheme.primary
                                Box(
                                    Modifier
                                        .size(5.dp)
                                        .clip(CircleShape)
                                        .background(color)
                                )
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    todo.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
