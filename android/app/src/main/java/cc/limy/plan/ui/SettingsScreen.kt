package cc.limy.plan.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import cc.limy.plan.BuildConfig
import cc.limy.plan.data.COLOR_THEMES
import cc.limy.plan.data.STATUS_COLORS
import cc.limy.plan.data.Status
import cc.limy.plan.data.StorageMode
import cc.limy.plan.data.ThemeMode
import kotlinx.coroutines.launch
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: AppViewModel, state: UiState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var editingStatus by remember { mutableStateOf<Status?>(null) }
    var addingStatus by remember { mutableStateOf(false) }
    var deletingStatus by remember { mutableStateOf<Status?>(null) }
    var pinDialog by remember { mutableStateOf<String?>(null) }
    var pendingImport by remember { mutableStateOf<String?>(null) }
    var serverDraft by remember(state.serverUrl) { mutableStateOf(state.serverUrl) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(vm.backupJson().toByteArray(Charsets.UTF_8))
                }
            }.onSuccess { vm.showMessage("备份已导出") }
                .onFailure { vm.showMessage("导出失败：${it.message}") }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.onSuccess { if (it != null) pendingImport = it }
                .onFailure { vm.showMessage("读取失败：${it.message}") }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { vm.closeSettings() }) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = "返回")
                }
                Text(
                    "设置",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                ShiguangCard {
                    Text("外观", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.values().forEach { mode ->
                            FilterChip(
                                selected = state.themeMode == mode,
                                onClick = { vm.setThemeMode(mode) },
                                label = {
                                    Text(
                                        when (mode) {
                                            ThemeMode.SYSTEM -> "跟随系统"
                                            ThemeMode.LIGHT -> "浅色"
                                            ThemeMode.DARK -> "深色"
                                        }
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        COLOR_THEMES.forEach { theme ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(
                                    Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.linearGradient(
                                                listOf(Color(theme.accent), Color(theme.accent2))
                                            )
                                        )
                                        .then(
                                            if (state.colorTheme.id == theme.id)
                                                Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                            else Modifier
                                        )
                                        .clickable { vm.setColorTheme(theme) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (state.colorTheme.id == theme.id) {
                                        Icon(
                                            Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    theme.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            item {
                ShiguangCard {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("状态与颜色", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = { addingStatus = true }) { Text("添加") }
                    }
                    state.statuses.forEach { status ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(colorFromHex(status.color))
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(status.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            IconButton(onClick = { editingStatus = status }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Rounded.Edit, contentDescription = "编辑", modifier = Modifier.size(16.dp))
                            }
                            IconButton(onClick = { deletingStatus = status }, modifier = Modifier.size(32.dp)) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "删除",
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }

            item {
                ShiguangCard {
                    Text("数据备份", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${state.todos.size} 条待办 · ${state.notes.size} 篇记事 · ${state.statuses.size} 个状态",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { exportLauncher.launch("shiguang-backup-${LocalDate.now()}.json") },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("导出备份")
                        }
                        OutlinedButton(
                            onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("导入备份")
                        }
                    }
                    Text(
                        "导入会用备份覆盖当前数据；已开启同步时，云端旧数据也会被替换。建议先导出备份。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item {
                ShiguangCard {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Cloud, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("账号与同步", style = MaterialTheme.typography.titleSmall)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = state.storageMode == StorageMode.LOCAL,
                            onClick = { vm.setStorageMode(StorageMode.LOCAL) },
                            label = { Text("仅本机") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                        FilterChip(
                            selected = state.storageMode == StorageMode.REMOTE,
                            onClick = { vm.setStorageMode(StorageMode.REMOTE) },
                            label = { Text("远程同步") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                    if (state.storageMode == StorageMode.REMOTE) {
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = serverDraft,
                            onValueChange = { serverDraft = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("服务器地址") },
                            placeholder = { Text("https://sync.limy.cc") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { vm.setServer(serverDraft); vm.showMessage("地址已保存") }) {
                                Text("保存地址")
                            }
                        }
                        val session = state.session
                        if (session != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(session.username, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                    Text(session.server, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                TextButton(onClick = { vm.logout() }) {
                                    Icon(Icons.Rounded.Logout, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(3.dp))
                                    Text("退出登录")
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        when (state.syncState) {
                                            SyncState.SYNCING -> "正在同步…"
                                            SyncState.ERROR -> "同步失败"
                                            SyncState.IDLE -> if (state.lastSync.isBlank()) "尚未同步" else "上次同步 ${state.lastSync}"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    if (state.syncMessage.isNotBlank()) {
                                        Text(
                                            state.syncMessage,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (state.syncState == SyncState.ERROR) MaterialTheme.colorScheme.error
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                OutlinedButton(
                                    onClick = { vm.syncNow() },
                                    enabled = state.syncState != SyncState.SYNCING,
                                ) { Text("立即同步") }
                            }
                        } else {
                            Button(
                                onClick = { vm.openAuth() },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("登录或注册账号") }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "本地会保留缓存，断网也能用；多设备按各自时间判断新旧，建议开启系统自动校时。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "数据只保存在这台手机上。切换到远程同步后，登录账号才会参与同步。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item {
                ShiguangCard {
                    Text("启动密码", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (state.pinEnabled) "已开启，启动时需要输入数字密码。" else "可选开启，启动时输入数字密码。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    if (state.pinEnabled) {
                        OutlinedButton(onClick = { pinDialog = "disable" }) { Text("关闭启动密码") }
                    } else {
                        Button(onClick = { pinDialog = "set" }) { Text("设置启动密码") }
                    }
                }
            }

            item {
                ShiguangCard {
                    Text("关于", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(4.dp))
                    Text("时光计划 v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "自研项目 · 本地存储 · 可选同步",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    deletingStatus?.let { status ->
        AlertDialog(
            onDismissRequest = { deletingStatus = null },
            title = { Text("删除状态") },
            text = { Text("确定删除「${status.name}」吗？使用该状态的待办会变为无状态。") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteStatus(status.id)
                    deletingStatus = null
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deletingStatus = null }) { Text("取消") } },
        )
    }

    if (addingStatus || editingStatus != null) {
        StatusDialog(
            initial = editingStatus,
            onDismiss = { addingStatus = false; editingStatus = null },
            onSave = { name, color ->
                val status = editingStatus
                if (status != null) vm.updateStatus(status, name, color) else vm.addStatus(name, color)
                addingStatus = false
                editingStatus = null
            },
            onDelete = editingStatus?.let { status ->
                { vm.deleteStatus(status.id); editingStatus = null }
            },
        )
    }

    if (pinDialog != null) {
        PinDialog(
            mode = pinDialog ?: "set",
            onDismiss = { pinDialog = null },
            onConfirm = { current, next ->
                val ok = if (pinDialog == "set") {
                    vm.enablePin(next)
                } else {
                    vm.disablePin(current)
                }
                if (ok) pinDialog = null
                ok
            },
        )
    }

    pendingImport?.let { text ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text("导入备份") },
            text = { Text("将覆盖当前全部数据，操作前请确认。已开启同步时，云端旧数据也会被替换。") },
            confirmButton = {
                TextButton(onClick = {
                    pendingImport = null
                    scope.launch {
                        runCatching { vm.importBackup(text) }
                            .onFailure { vm.showMessage("导入失败：${it.message}") }
                    }
                }) { Text("覆盖导入") }
            },
            dismissButton = { TextButton(onClick = { pendingImport = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun StatusDialog(
    initial: Status?,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var color by remember { mutableStateOf(initial?.color ?: STATUS_COLORS.first()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "添加状态" else "编辑状态") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("名称") },
                    singleLine = true,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    STATUS_COLORS.forEach { hex ->
                        Box(
                            Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(colorFromHex(hex))
                                .then(
                                    if (color == hex) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                    else Modifier
                                )
                                .clickable { color = hex }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name, color) },
                enabled = name.isNotBlank(),
            ) { Text("保存") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("删除", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        },
    )
}

@Composable
private fun PinDialog(
    mode: String,
    onDismiss: () -> Unit,
    onConfirm: (current: String, next: String) -> Boolean,
) {
    var current by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    fun submit() {
        error = ""
        if (mode == "set") {
            if (next.length < 4) { error = "密码至少 4 位"; return }
            if (next != confirm) { error = "两次输入不一致"; return }
        }
        val ok = onConfirm(current, next)
        if (!ok) error = "密码不正确"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (mode == "set") "设置启动密码" else "关闭启动密码") },
        text = {
            Column {
                if (mode == "disable") {
                    OutlinedTextField(
                        value = current,
                        onValueChange = { current = it.filter(Char::isDigit).take(6) },
                        label = { Text("当前密码") },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = KeyboardType.NumberPassword,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                    )
                } else {
                    OutlinedTextField(
                        value = next,
                        onValueChange = { next = it.filter(Char::isDigit).take(6) },
                        label = { Text("新密码（4–6 位数字）") },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = confirm,
                        onValueChange = { confirm = it.filter(Char::isDigit).take(6) },
                        label = { Text("再输入一次") },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = KeyboardType.NumberPassword,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                    )
                }
                if (error.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { submit() }) { Text("确认") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
