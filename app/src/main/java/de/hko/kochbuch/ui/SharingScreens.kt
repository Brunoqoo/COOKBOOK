package de.hko.kochbuch.ui

import de.hko.kochbuch.sharing.SharedRecipesWorker
import androidx.compose.material3.Switch
import androidx.compose.material.icons.filled.Notifications
import android.Manifest
import android.os.Build
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import de.hko.kochbuch.AppContainer
import de.hko.kochbuch.R
import de.hko.kochbuch.sharing.PocketBaseClient
import kotlinx.coroutines.launch

/** Rundes Profilbild oder Anfangsbuchstabe. */
@Composable
fun Avatar(url: Any?, name: String, size: Dp = 48.dp) {
    Box(
        Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (url != null) {
            AsyncImage(model = url, contentDescription = name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Text(
                name.trim().firstOrNull()?.uppercase() ?: "?",
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontWeight = FontWeight.SemiBold,
                fontSize = (size.value * 0.42f).sp,
            )
        }
    }
}

/** Einstellungen → Rezepte teilen: Beitreten bzw. Profil und Status. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharingScreen(container: AppContainer, onBack: () -> Unit, onMembers: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val sharing = container.sharing
    val account by sharing.account.collectAsState(initial = null)
    val states by sharing.sharedStates.collectAsState(initial = emptyMap())
    val syncing by sharing.syncing.collectAsState()

    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmLeave by remember { mutableStateOf(false) }

    // Formular
    var server by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var avatar by remember { mutableStateOf<Uri?>(null) }

    LaunchedEffect(account) {
        account?.let {
            if (server.isBlank()) server = it.server
            if (name.isBlank()) name = it.name
        }
    }

    val pickAvatar = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (account == null) {
            avatar = uri
        } else {
            busy = true
            scope.launch {
                runCatching { sharing.updateProfile(null, uri) }
                    .onSuccess { snackbar.showSnackbar(context.getString(R.string.saved)) }
                    .onFailure { error = it.message }
                busy = false
            }
        }
    }

    fun run(action: suspend () -> Unit, done: String? = null) {
        busy = true
        error = null
        scope.launch {
            runCatching { action() }
                .onSuccess { if (done != null) snackbar.showSnackbar(done) }
                .onFailure { error = it.message ?: it.javaClass.simpleName }
            busy = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.share_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val acc = account
            if (acc == null) {
                // ---- Beitreten ----
                Text(stringResource(R.string.share_join_help), style = MaterialTheme.typography.bodyMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.clickable {
                        pickAvatar.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) {
                        Avatar(avatar, name, 72.dp)
                    }
                    Spacer(Modifier.width(12.dp))
                    TextButton(onClick = {
                        pickAvatar.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) {
                        Icon(Icons.Default.PhotoCamera, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.share_pick_avatar))
                    }
                }
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text(stringResource(R.string.share_your_name)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                )
                OutlinedTextField(
                    value = server, onValueChange = { server = it },
                    label = { Text(stringResource(R.string.share_server)) },
                    placeholder = { Text("https://rezepte.example.de") },
                    supportingText = { Text(stringResource(R.string.share_server_help)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                OutlinedTextField(
                    value = code, onValueChange = { code = it },
                    label = { Text(stringResource(R.string.share_invite_code)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                )
                Button(
                    onClick = { run({ sharing.join(server, name, code, avatar) }, context.getString(R.string.share_joined)) },
                    enabled = !busy && server.isNotBlank() && name.isNotBlank() && code.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.share_join)) }
            } else {
                // ---- Profil ----
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.clickable {
                        pickAvatar.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) {
                        Avatar(acc.avatarUrl, acc.name, 72.dp)
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(acc.name, style = MaterialTheme.typography.titleLarge)
                        if (acc.groupName.isNotBlank()) {
                            Text(
                                stringResource(R.string.share_group, acc.groupName),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                TextButton(onClick = {
                    pickAvatar.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) {
                    Icon(Icons.Default.PhotoCamera, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.share_change_avatar))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = name, onValueChange = { name = it },
                        label = { Text(stringResource(R.string.share_your_name)) }, singleLine = true,
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = { run({ sharing.updateProfile(name, null) }, context.getString(R.string.saved)) },
                        enabled = !busy && name.isNotBlank() && name.trim() != acc.name,
                    ) { Text(stringResource(R.string.save)) }
                }

                OutlinedButton(onClick = onMembers, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Groups, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.members))
                }

                NotifySetting(container)

                HorizontalDivider()
                val shared = states.size
                val pending = states.values.count { it.pending }
                val failed = states.values.firstOrNull { it.error != null }?.error
                Text(if (shared == 1) stringResource(R.string.share_status_count_one) else stringResource(R.string.share_status_count, shared), style = MaterialTheme.typography.titleSmall)
                if (pending > 0) {
                    Text(
                        stringResource(R.string.share_status_pending, pending),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                failed?.let { ErrorCard(it) }
                OutlinedButton(onClick = { run({ sharing.sync() }) }, enabled = !busy && !syncing) {
                    if (syncing) CircularProgressIndicator(Modifier.size(18.dp)) else Icon(Icons.Default.Sync, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.share_sync_now))
                }
                Text(
                    stringResource(R.string.share_how_to),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = server, onValueChange = { server = it },
                        label = { Text(stringResource(R.string.share_server)) },
                        singleLine = true, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = { run({ sharing.changeServer(server) }, context.getString(R.string.saved)) },
                        enabled = !busy && server.isNotBlank() &&
                            runCatching { PocketBaseClient.normalizeServer(server) }.getOrNull() != acc.server,
                    ) { Text(stringResource(R.string.save)) }
                }
                TextButton(onClick = { confirmLeave = true }, enabled = !busy) {
                    Text(stringResource(R.string.share_leave), color = MaterialTheme.colorScheme.error)
                }
            }

            if (busy) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.share_busy))
                }
            }
            error?.let { ErrorCard(it) }
        }
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(stringResource(R.string.share_leave_title)) },
            text = { Text(stringResource(R.string.share_leave_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmLeave = false
                    run({ sharing.leave() })
                    server = ""; name = ""; code = ""; avatar = null
                }) { Text(stringResource(R.string.share_leave), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Mitglieder der Gruppe mit Anzahl geteilter Rezepte. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MembersScreen(container: AppContainer, onBack: () -> Unit, onOpenMember: (id: String, name: String) -> Unit) {
    val scope = rememberCoroutineScope()
    val account by container.sharing.account.collectAsState(initial = null)
    var members by remember { mutableStateOf<List<Pair<PocketBaseClient.Member, Int>>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    fun load() {
        loading = true
        error = null
        scope.launch {
            runCatching { container.sharing.members() }
                .onSuccess { members = it.sortedWith(compareBy({ -it.second }, { it.first.name.lowercase() })) }
                .onFailure { error = it.message }
            loading = false
        }
    }
    LaunchedEffect(Unit) {
        container.sharing.syncInBackground()
        load()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.members))
                        account?.groupName?.takeIf { it.isNotBlank() }?.let {
                            Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
                actions = {
                    IconButton(onClick = { load() }, enabled = !loading) {
                        Icon(Icons.Default.Refresh, stringResource(R.string.share_refresh))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
            if (loading && members == null) {
                item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }
            error?.let { item { Box(Modifier.padding(16.dp)) { ErrorCard(it) } } }
            items(members.orEmpty(), key = { it.first.id }) { (member, count) ->
                val isMe = member.id == account?.userId
                ListItem(
                    modifier = Modifier.clickable { onOpenMember(member.id, member.name) },
                    leadingContent = { Avatar(member.avatarUrl, member.name) },
                    headlineContent = {
                        Text(if (isMe) stringResource(R.string.share_me, member.name) else member.name)
                    },
                    supportingContent = {
                        Text(
                            when (count) {
                                0 -> stringResource(R.string.share_none)
                                1 -> stringResource(R.string.share_count_one)
                                else -> stringResource(R.string.share_count, count)
                            },
                        )
                    },
                )
                HorizontalDivider(Modifier.padding(start = 80.dp))
            }
        }
    }
}


/** Schalter: Benachrichtigung bei neuen geteilten Rezepten. */
@Composable
private fun NotifySetting(container: AppContainer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val enabled by container.settings.notifyShared.collectAsState(initial = true)
    var allowed by remember { mutableStateOf(SharedRecipesWorker.canNotify(context)) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = SharedRecipesWorker.canNotify(context)
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Notifications, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.notif_setting), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(if (enabled && !allowed) R.string.notif_blocked else R.string.notif_setting_text),
                style = MaterialTheme.typography.bodySmall,
                color = if (enabled && !allowed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = enabled,
            onCheckedChange = { on ->
                scope.launch { container.settings.setNotifyShared(on) }
                if (on && !allowed && Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            },
        )
    }
}
