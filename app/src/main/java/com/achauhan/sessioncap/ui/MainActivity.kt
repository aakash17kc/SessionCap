package com.achauhan.sessioncap.ui

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.achauhan.sessioncap.data.AppEntry
import com.achauhan.sessioncap.data.AppLimit
import com.achauhan.sessioncap.data.Apps
import com.achauhan.sessioncap.data.Perm
import com.achauhan.sessioncap.data.Perms
import com.achauhan.sessioncap.data.Store
import com.achauhan.sessioncap.data.Time
import com.achauhan.sessioncap.data.UsageReader
import com.achauhan.sessioncap.service.MonitorService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val DAILY_OPTIONS = listOf(15, 30, 45, 60, 90, 120, 150, 180, 240, 300, 360, 480, 600, 720)
private val SESSION_OPTIONS = listOf(5, 10, 15, 20, 25, 30, 45, 60, 90, 120, 180)
private val COOLDOWN_OPTIONS = listOf(0, 5, 10, 15, 30, 45, 60, 90, 120, 180, 240, 360, 480, 720)
private val GRACE_OPTIONS = listOf(0, 1, 2, 3, 5, 10)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { SessionCapTheme { Root() } }
    }
}

@Composable
private fun Root() {
    var route by rememberSaveable { mutableStateOf("home") }
    BackHandler(route != "home") { route = "home" }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) {
            when {
                route == "home" -> HomeScreen(onAdd = { route = "picker" }, onEdit = { route = "edit/$it" })
                route == "picker" -> PickerScreen(onPick = { route = "edit/$it" })
                else -> EditScreen(route.removePrefix("edit/"), onDone = { route = "home" })
            }
        }
    }
}

@Composable
private fun HomeScreen(onAdd: () -> Unit, onEdit: (String) -> Unit) {
    val context = LocalContext.current
    val limits by Store.limits.collectAsStateWithLifecycle()
    val grace by Store.graceMin.collectAsStateWithLifecycle()
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumes++
        MonitorService.sync(context)
        onPauseOrDispose { }
    }
    val missing = remember(resumes) { Perms.missing(context) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) Perms.openSettings(context, Perm.NOTIFICATIONS)
        resumes++
    }
    val usedToday by produceState(emptyMap<String, Long>(), resumes, limits) {
        val now = System.currentTimeMillis()
        value = withContext(Dispatchers.Default) {
            UsageReader(context).usageSince(limits.keys, Time.todayStart(now), now)
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item {
            Text("SessionCap", style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(20.dp))
        }
        items(missing, key = { it.name }) { perm ->
            PermissionCard(perm) {
                if (perm == Perm.NOTIFICATIONS) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                else Perms.openSettings(context, perm)
            }
        }
        if (limits.isEmpty()) {
            item {
                Text(
                    "No apps limited yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            }
        }
        items(limits.values.sortedBy { Apps.label(context, it.pkg).lowercase() }, key = { it.pkg }) { limit ->
            LimitRow(limit, usedToday[limit.pkg] ?: 0L) { onEdit(limit.pkg) }
        }
        item {
            FilledTonalButton(onClick = onAdd, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Text("Add app")
            }
            Spacer(Modifier.height(24.dp))
            HorizontalDivider()
            StepperRow(
                title = "Grace period",
                subtitle = "Come back within this and the session continues",
                value = grace,
                options = GRACE_OPTIONS,
                format = { if (it == 0) "Off" else "$it min" },
                onChange = Store::setGrace,
            )
        }
    }
}

@Composable
private fun PermissionCard(perm: Perm, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(perm.title, style = MaterialTheme.typography.titleSmall)
                Text(perm.body, style = MaterialTheme.typography.bodySmall)
            }
            Text("Allow", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun LimitRow(limit: AppLimit, usedMs: Long, onClick: () -> Unit) {
    val context = LocalContext.current
    val usedMin = (usedMs / 60_000L).toInt()
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(limit.pkg, 40.dp)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(Apps.label(context, limit.pkg), style = MaterialTheme.typography.titleMedium)
                Text(
                    "${Time.dur(limit.dailyMin)}/day · ${Time.dur(limit.sessionMin)} session · " +
                        if (limit.cooldownMin == 0) "no cooldown" else "${Time.dur(limit.cooldownMin)} cooldown",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(Time.dur(usedMin), style = MaterialTheme.typography.labelLarge)
        }
        LinearProgressIndicator(
            progress = { (usedMs.toFloat() / limit.dailyMs).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().padding(start = 54.dp, top = 8.dp),
            drawStopIndicator = {},
        )
    }
}

@Composable
private fun PickerScreen(onPick: (String) -> Unit) {
    val context = LocalContext.current
    val limits by Store.limits.collectAsStateWithLifecycle()
    val apps by produceState<List<AppEntry>?>(null) {
        value = withContext(Dispatchers.IO) { Apps.launchable(context) }
    }
    var query by rememberSaveable { mutableStateOf("") }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Text(
            "Choose an app",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(top = 24.dp, bottom = 12.dp),
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        val list = apps
        if (list == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            val shown = list.filter { it.pkg !in limits && it.label.contains(query.trim(), ignoreCase = true) }
            LazyColumn(contentPadding = PaddingValues(vertical = 12.dp)) {
                items(shown, key = { it.pkg }) { app ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onPick(app.pkg) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIcon(app.pkg, 36.dp)
                        Text(
                            app.label,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(start = 14.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditScreen(pkg: String, onDone: () -> Unit) {
    val context = LocalContext.current
    val existing = remember(pkg) { Store.limits.value[pkg] }
    var daily by rememberSaveable { mutableIntStateOf(existing?.dailyMin ?: 120) }
    var session by rememberSaveable { mutableIntStateOf(existing?.sessionMin ?: 15) }
    var cooldown by rememberSaveable { mutableIntStateOf(existing?.cooldownMin ?: 60) }

    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp, bottom = 24.dp)) {
            AppIcon(pkg, 48.dp)
            Text(
                Apps.label(context, pkg),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(start = 16.dp),
            )
        }
        StepperRow("Daily limit", "Total time per day", daily, DAILY_OPTIONS, Time::dur) {
            daily = it
            if (session > it) session = SESSION_OPTIONS.last { s -> s <= it }
        }
        StepperRow(
            "Session",
            "Continuous use before it closes",
            session,
            SESSION_OPTIONS.filter { it <= daily },
            Time::dur,
        ) { session = it }
        StepperRow(
            "Cooldown",
            "Wait before the next session",
            cooldown,
            COOLDOWN_OPTIONS,
            { if (it == 0) "None" else Time.dur(it) },
        ) { cooldown = it }

        Spacer(Modifier.weight(1f))
        Button(
            onClick = {
                Store.put(AppLimit(pkg, daily, session, cooldown))
                MonitorService.sync(context)
                onDone()
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text("Save") }
        if (existing != null) {
            TextButton(
                onClick = {
                    Store.remove(pkg)
                    MonitorService.sync(context)
                    onDone()
                },
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            ) { Text("Remove limit", color = MaterialTheme.colorScheme.error) }
        }
    }
}
