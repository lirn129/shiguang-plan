package cc.limy.plan.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.ViewWeek
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cc.limy.plan.BuildConfig
import cc.limy.plan.data.StorageMode
import cc.limy.plan.data.ThemeMode

@Composable
fun AppRoot(vm: AppViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    ShiguangTheme(state.themeMode, state.colorTheme) {
        val snackbar = remember { SnackbarHostState() }
        LaunchedEffect(state.toast) {
            val message = state.toast
            if (message != null) {
                snackbar.showSnackbar(message)
                vm.consumeToast()
            }
        }

        val overlay = state.searchOpen || state.selectedDate != null || state.settingsOpen || state.authOpen
        BackHandler(enabled = overlay) {
            when {
                state.searchOpen -> vm.closeSearch()
                state.selectedDate != null -> vm.closeDay()
                state.settingsOpen -> vm.closeSettings()
                state.authOpen -> vm.closeAuth()
            }
        }
        BackHandler(
            enabled = !overlay && state.view == ViewMode.NOTES && state.activeNoteId != null,
        ) {
            vm.selectNote(null)
        }

        Box(Modifier.fillMaxSize()) {
            when {
                !state.ready -> SplashScreen()
                state.locked -> LockScreen(vm)
                state.authOpen -> LoginScreen(vm, state)
                state.settingsOpen -> SettingsScreen(vm, state)
                else -> MainScaffold(vm, state)
            }

            if (state.searchOpen) SearchScreen(vm, state)
            state.selectedDate?.let { DaySheet(vm, state, it) }

            SnackbarHost(
                hostState = snackbar,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(16.dp),
            )
        }
    }
}

@Composable
private fun SplashScreen() {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                Modifier
                    .size(60.dp)
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.CalendarMonth,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(30.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "正在展开你的时光…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MainScaffold(vm: AppViewModel, state: UiState) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { AppTopBar(vm, state) },
        bottomBar = { AppBottomBar(vm, state) },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (state.view) {
                ViewMode.HOME -> HomeScreen(vm, state)
                ViewMode.WEEK -> WeekScreen(vm, state)
                ViewMode.MONTH -> MonthScreen(vm, state)
                ViewMode.YEAR -> YearScreen(vm, state)
                ViewMode.NOTES -> NotesScreen(vm, state)
            }
        }
    }
}

@Composable
private fun AppTopBar(vm: AppViewModel, state: UiState) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(36.dp)
                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.CalendarMonth,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(21.dp),
            )
        }
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "时光计划",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.width(6.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Text(
                        "v${BuildConfig.VERSION_NAME}",
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                "PLAN · 记事与待办",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                letterSpacing = 1.sp,
            )
        }
        Box(
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable { vm.openSettings() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Cloud,
                contentDescription = "同步状态",
                tint = if (state.storageMode == StorageMode.REMOTE)
                    MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.size(20.dp),
            )
            if (state.storageMode == StorageMode.REMOTE && state.session != null) {
                val dotColor = when (state.syncState) {
                    SyncState.ERROR -> MaterialTheme.colorScheme.error
                    SyncState.SYNCING -> MaterialTheme.colorScheme.secondary
                    SyncState.IDLE -> Color(0xFF10B981)
                }
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 8.dp, bottom = 8.dp)
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
        }
        IconButton(onClick = { vm.openSearch() }) {
            Icon(Icons.Outlined.Search, contentDescription = "搜索", modifier = Modifier.size(21.dp))
        }
        IconButton(onClick = { vm.openSettings() }) {
            Icon(Icons.Outlined.Settings, contentDescription = "设置", modifier = Modifier.size(21.dp))
        }
    }
}

@Composable
private fun AppBottomBar(vm: AppViewModel, state: UiState) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
    ) {
        val items = listOf(
            Triple(ViewMode.HOME, "首页", Icons.Rounded.Home),
            Triple(ViewMode.WEEK, "周", Icons.Rounded.ViewWeek),
            Triple(ViewMode.MONTH, "月", Icons.Rounded.CalendarMonth),
            Triple(ViewMode.YEAR, "年", Icons.Rounded.CalendarToday),
            Triple(ViewMode.NOTES, "记事", Icons.Rounded.EditNote),
        )
        items.forEach { (view, label, icon) ->
            NavigationBarItem(
                selected = state.view == view,
                onClick = { vm.setView(view) },
                icon = { Icon(icon, contentDescription = label) },
                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }
    }
}
