package com.achauhan.sessioncap.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.achauhan.sessioncap.data.Apps
import com.achauhan.sessioncap.data.Reason
import com.achauhan.sessioncap.data.Store
import com.achauhan.sessioncap.data.Time
import com.achauhan.sessioncap.service.MonitorService
import kotlinx.coroutines.delay

class BlockActivity : ComponentActivity() {
    private var pkg by mutableStateOf("")
    private var reason by mutableStateOf(Reason.SESSION)
    private var until by mutableLongStateOf(0L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        read(intent)
        enableEdgeToEdge()
        onBackPressedDispatcher.addCallback(this) { leave() }
        setContent {
            SessionCapTheme {
                BlockScreen(pkg, reason, until, onClose = ::leave, onExtend = ::extend)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        read(intent)
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) finish()
    }

    private fun read(intent: Intent) {
        pkg = intent.getStringExtra(EXTRA_PKG).orEmpty()
        reason = Reason.entries[intent.getIntExtra(EXTRA_REASON, 0)]
        until = intent.getLongExtra(EXTRA_UNTIL, 0L)
    }

    private fun leave() {
        startActivity(MonitorService.homeIntent())
        finish()
    }

    private fun extend() {
        Store.session(pkg).overrideUntil = System.currentTimeMillis() + EXTEND_MS
        Store.save(pkg)
        packageManager.getLaunchIntentForPackage(pkg)?.let { startActivity(it) }
        finish()
    }

    companion object {
        private const val EXTRA_PKG = "pkg"
        private const val EXTRA_REASON = "reason"
        private const val EXTRA_UNTIL = "until"
        private const val EXTEND_MS = 5 * 60_000L
        private const val EXTEND_WAIT_S = 10

        fun intent(context: Context, pkg: String, reason: Reason, until: Long) =
            Intent(context, BlockActivity::class.java)
                .putExtra(EXTRA_PKG, pkg)
                .putExtra(EXTRA_REASON, reason.ordinal)
                .putExtra(EXTRA_UNTIL, until)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
    }

    @Composable
    private fun BlockScreen(pkg: String, reason: Reason, until: Long, onClose: () -> Unit, onExtend: () -> Unit) {
        val context = LocalContext.current
        var wait by remember(pkg, until) { mutableIntStateOf(EXTEND_WAIT_S) }
        LaunchedEffect(pkg, until) {
            while (wait > 0) {
                delay(1_000)
                wait--
            }
        }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AppIcon(pkg, 72.dp)
                Spacer(Modifier.height(16.dp))
                Text(
                    Apps.label(context, pkg),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    if (reason == Reason.DAILY) "Daily limit reached" else "Cooling down",
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    if (reason == Reason.DAILY) "Back tomorrow" else "Back at ${Time.clock(context, until)}",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(40.dp))
                Button(onClick = onClose, modifier = Modifier.fillMaxWidth(0.7f).height(52.dp)) { Text("Close") }
                TextButton(onClick = onExtend, enabled = wait == 0, modifier = Modifier.padding(top = 8.dp)) {
                    Text(if (wait > 0) "5 more minutes (${wait}s)" else "5 more minutes")
                }
            }
        }
    }
}
