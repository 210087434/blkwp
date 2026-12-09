package com.blkwp.lockdown.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button as AndroidButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blkwp.lockdown.BlkWpApplication
import com.blkwp.lockdown.data.InstalledApp
import com.blkwp.lockdown.privilege.PrivilegeMode
import com.blkwp.lockdown.ui.theme.BlkWpTheme
import com.blkwp.lockdown.ui.theme.LockdownColors
import rikka.shizuku.Shizuku

class MainActivity : ComponentActivity() {

    private val viewModel: LockdownViewModel by viewModels()

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            viewModel.onVpnConsentGranted()
        } else {
            viewModel.refreshEnvironment()
        }
    }

    private val notificationPostPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshEnvironment()
    }

    private val shizukuPermissionListener = Shizuku.OnRequestPermissionResultListener { _, _ ->
        viewModel.refreshEnvironment()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val app = application as? BlkWpApplication
        val previousCrash = app?.getLastCrashReport()
        if (!previousCrash.isNullOrBlank()) {
            showFallbackCrashView("Previous Crash Report", previousCrash, app)
            return
        }

        try {
            launchComposeUi()
        } catch (t: Throwable) {
            showFallbackCrashView("Startup Error", t.stackTraceToString(), app)
        }
    }

    private fun launchComposeUi() {
        enableEdgeToEdge()
        runCatching { Shizuku.addRequestPermissionResultListener(shizukuPermissionListener) }

        setContent {
            BlkWpTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                val lifecycleOwner = LocalLifecycleOwner.current

                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            viewModel.refreshEnvironment()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                if (!state.config.hasUserConsentedToAppAccess) {
                    PermissionConsentScreen(
                        lastCrashReport = state.lastCrashReport,
                        onDismissCrashReport = { viewModel.clearCrashReport() },
                        onAllowAndContinue = {
                            requestPostNotificationsIfNeeded()
                            viewModel.grantAppAccessConsent()
                        }
                    )
                } else {
                    LockdownDashboardScreen(
                    state = state,
                    onToggleLockdown = {
                        viewModel.toggleLockdown {
                            val prepareIntent = VpnService.prepare(this)
                            if (prepareIntent != null) {
                                vpnPermissionLauncher.launch(prepareIntent)
                            }
                        }
                    },
                    onTogglePackage = { viewModel.togglePackage(it) },
                    onSearchChange = { viewModel.updateSearchQuery(it) },
                    onSelectPrivilegeMode = { viewModel.selectPrivilegeMode(it) },
                    onToggleDeepFreeze = { viewModel.setDeepFreezeSuspend(it) },
                    onToggleResumeOnBoot = { viewModel.setResumeOnBoot(it) },
                    onGrantVpn = {
                        val prepareIntent = runCatching { VpnService.prepare(this) }.getOrNull()
                        if (prepareIntent != null) {
                            runCatching { vpnPermissionLauncher.launch(prepareIntent) }
                        }
                    },
                    onOpenNotificationListenerSettings = {
                        runCatching {
                            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        }
                    },
                    onOpenAccessibilitySettings = {
                        runCatching {
                            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        }
                    },
                    onRequestShizukuPermission = {
                        runCatching { Shizuku.requestPermission(SHIZUKU_REQ_CODE) }
                    },
                    onResetCounters = { viewModel.resetCounters() },
                    onDismissBanner = { viewModel.clearBanner() },
                    onDismissCrashReport = { viewModel.clearCrashReport() }
                    )
                }
            }
        }
    }

    private fun showFallbackCrashView(
        title: String,
        stackTrace: String,
        app: BlkWpApplication?
    ) {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF0B0F14.toInt())
            setPadding(48, 96, 48, 48)
        }

        val heading = TextView(this).apply {
            text = "BlkWP: $title"
            textSize = 20f
            setTextColor(0xFFF43F5E.toInt())
        }

        val continueBtn = AndroidButton(this).apply {
            text = "Clear & Open App"
            setOnClickListener {
                app?.clearLastCrashReport()
                try {
                    launchComposeUi()
                } catch (t: Throwable) {
                    showFallbackCrashView("Startup Error", t.stackTraceToString(), app)
                }
            }
        }

        val scroll = ScrollView(this).apply {
            val body = TextView(this@MainActivity).apply {
                text = stackTrace
                textSize = 12f
                setTextColor(0xFFF1F5F9.toInt())
                setTextIsSelectable(true)
            }
            addView(body)
        }

        root.addView(heading)
        root.addView(continueBtn)
        root.addView(scroll)
        setContentView(root)
    }

    private fun requestPostNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPostPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    override fun onDestroy() {
        runCatching { Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener) }
        super.onDestroy()
    }

    companion object {
        private const val SHIZUKU_REQ_CODE = 2001
    }
}

@Composable
private fun PermissionConsentScreen(
    lastCrashReport: String?,
    onDismissCrashReport: () -> Unit,
    onAllowAndContinue: () -> Unit
) {
    Scaffold(containerColor = LockdownColors.Background) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp),
            verticalArrangement = Arrangement.Center
        ) {
            if (!lastCrashReport.isNullOrBlank()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = LockdownColors.CrimsonContainer),
                    border = BorderStroke(1.dp, LockdownColors.Crimson),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Last Crash Log",
                                style = MaterialTheme.typography.titleMedium,
                                color = LockdownColors.Crimson
                            )
                            TextButton(onClick = onDismissCrashReport) {
                                Text("Dismiss", color = LockdownColors.TextPrimary)
                            }
                        }
                        Text(
                            text = lastCrashReport,
                            style = MaterialTheme.typography.labelMedium,
                            color = LockdownColors.TextPrimary,
                            maxLines = 8,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(LockdownColors.CrimsonContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = LockdownColors.Crimson,
                    modifier = Modifier.size(34.dp)
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = "Permissions & Data Access",
                style = MaterialTheme.typography.headlineSmall,
                color = LockdownColors.TextPrimary
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "BlkWP Lockdown runs 100% locally on your device and asks before accessing any app or system data:",
                style = MaterialTheme.typography.bodyMedium,
                color = LockdownColors.TextSecondary
            )

            Spacer(modifier = Modifier.height(18.dp))

            Card(
                colors = CardDefaults.cardColors(containerColor = LockdownColors.Surface),
                border = BorderStroke(1.dp, LockdownColors.Border),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ConsentItem(
                        title = "Launcher App List",
                        description = "Reads only your launchable app names & icons so you can select WhatsApp or other apps to lock down."
                    )
                    HorizontalDivider(color = LockdownColors.Border)
                    ConsentItem(
                        title = "Notifications & System Shields",
                        description = "Optional VPN, Notification Suppressor, and Launch Blocker permissions are only requested when you choose to enable them."
                    )
                    HorizontalDivider(color = LockdownColors.Border)
                    ConsentItem(
                        title = "Zero Internet & Zero Collection",
                        description = "BlkWP does not have internet permission and never uploads or shares any data."
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = onAllowAndContinue,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = LockdownColors.Crimson,
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = "ALLOW & CONTINUE",
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp
                )
            }
        }
    }
}

@Composable
private fun ConsentItem(title: String, description: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = LockdownColors.TextPrimary
        )
        Text(
            text = description,
            style = MaterialTheme.typography.labelMedium,
            color = LockdownColors.TextSecondary
        )
    }
}

@Composable
private fun LockdownDashboardScreen(
    state: LockdownUiState,
    onToggleLockdown: () -> Unit,
    onTogglePackage: (String) -> Unit,
    onSearchChange: (String) -> Unit,
    onSelectPrivilegeMode: (PrivilegeMode) -> Unit,
    onToggleDeepFreeze: (Boolean) -> Unit,
    onToggleResumeOnBoot: (Boolean) -> Unit,
    onGrantVpn: () -> Unit,
    onOpenNotificationListenerSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onResetCounters: () -> Unit,
    onDismissBanner: () -> Unit,
    onDismissCrashReport: () -> Unit
) {
    val isLocked = state.config.isLockedDown

    Scaffold(
        containerColor = LockdownColors.Background,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = if (isLocked) LockdownColors.Crimson else LockdownColors.Emerald,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "BlkWP Lockdown",
                        style = MaterialTheme.typography.titleMedium,
                        color = LockdownColors.TextPrimary
                    )
                }

                StatusPill(isLocked = isLocked)
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!state.lastCrashReport.isNullOrBlank()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = LockdownColors.CrimsonContainer),
                        border = BorderStroke(1.dp, LockdownColors.Crimson),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Last Crash Log",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = LockdownColors.Crimson
                                )
                                TextButton(onClick = onDismissCrashReport) {
                                    Text("Dismiss", color = LockdownColors.TextPrimary)
                                }
                            }
                            Text(
                                text = state.lastCrashReport,
                                style = MaterialTheme.typography.labelMedium,
                                color = LockdownColors.TextPrimary,
                                maxLines = 12,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (!state.statusBanner.isNullOrBlank()) {
                item {
                    Surface(
                        color = LockdownColors.SurfaceElevated,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, LockdownColors.Border)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = state.statusBanner,
                                style = MaterialTheme.typography.bodyMedium,
                                color = LockdownColors.TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = onDismissBanner,
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss",
                                    tint = LockdownColors.TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            item {
                HeroLockdownCard(
                    state = state,
                    onToggleLockdown = onToggleLockdown,
                    onResetCounters = onResetCounters
                )
            }

            item {
                ProtectionLayersCard(
                    state = state,
                    onGrantVpn = onGrantVpn,
                    onOpenNotificationListenerSettings = onOpenNotificationListenerSettings,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings
                )
            }

            item {
                PrivilegeEngineCard(
                    state = state,
                    onSelectPrivilegeMode = onSelectPrivilegeMode,
                    onToggleDeepFreeze = onToggleDeepFreeze,
                    onToggleResumeOnBoot = onToggleResumeOnBoot,
                    onRequestShizukuPermission = onRequestShizukuPermission
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "TARGET APPS (${state.config.selectedPackages.size} SELECTED)",
                            style = MaterialTheme.typography.labelMedium,
                            color = LockdownColors.TextSecondary
                        )
                    }

                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchChange,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = {
                            Text(
                                text = "Search installed apps (WhatsApp, Telegram, ...)",
                                color = LockdownColors.TextSecondary
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = LockdownColors.TextSecondary
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = LockdownColors.Surface,
                            unfocusedContainerColor = LockdownColors.Surface,
                            focusedBorderColor = LockdownColors.Crimson,
                            unfocusedBorderColor = LockdownColors.Border,
                            focusedTextColor = LockdownColors.TextPrimary,
                            unfocusedTextColor = LockdownColors.TextPrimary
                        )
                    )
                }
            }

            if (state.isLoadingApps) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = LockdownColors.Crimson)
                    }
                }
            } else {
                items(
                    items = state.filteredApps,
                    key = { it.packageName }
                ) { app ->
                    AppTargetRow(
                        app = app,
                        selected = app.packageName in state.config.selectedPackages,
                        isLockedDown = isLocked,
                        onToggle = { onTogglePackage(app.packageName) }
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusPill(isLocked: Boolean) {
    val bg = if (isLocked) LockdownColors.CrimsonContainer else LockdownColors.EmeraldContainer
    val fg = if (isLocked) LockdownColors.Crimson else LockdownColors.Emerald
    Surface(
        color = bg,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.4f))
    ) {
        Text(
            text = if (isLocked) "LOCKED DOWN" else "STANDBY",
            color = fg,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun HeroLockdownCard(
    state: LockdownUiState,
    onToggleLockdown: () -> Unit,
    onResetCounters: () -> Unit
) {
    val isLocked = state.config.isLockedDown
    val selectedCount = state.config.selectedPackages.size
    val cardColor = if (isLocked) LockdownColors.CrimsonContainer else LockdownColors.Surface
    val borderColor = if (isLocked) LockdownColors.Crimson else LockdownColors.Border

    Card(
        colors = CardDefaults.cardColors(containerColor = cardColor),
        border = BorderStroke(1.5.dp, borderColor),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(
                            if (isLocked) LockdownColors.Crimson.copy(alpha = 0.2f)
                            else LockdownColors.SurfaceElevated
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                        contentDescription = null,
                        tint = if (isLocked) LockdownColors.Crimson else LockdownColors.Emerald,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isLocked) "Complete Isolation Active" else "Ready to Lock Down",
                        style = MaterialTheme.typography.headlineSmall,
                        color = LockdownColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (selectedCount == 0) {
                            "Select an app below to lock down"
                        } else if (isLocked) {
                            "$selectedCount app(s) cut off — 0 network, 0 notifications, 0 calls"
                        } else {
                            "$selectedCount app(s) armed for instant shutdown"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = LockdownColors.TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Button(
                onClick = onToggleLockdown,
                enabled = !state.isBusy && (isLocked || selectedCount > 0),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isLocked) LockdownColors.SurfaceElevated else LockdownColors.Crimson,
                    contentColor = Color.White
                )
            ) {
                if (state.isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = Color.White,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                }
                Text(
                    text = if (isLocked) "RELEASE LOCKDOWN" else "LOCK DOWN SELECTED APPS",
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(color = LockdownColors.Border)
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CounterStat(
                    label = "Packets Dropped",
                    value = state.config.blockedPacketsCount
                )
                CounterStat(
                    label = "Notifs Wiped",
                    value = state.config.suppressedNotificationsCount
                )
                CounterStat(
                    label = "Launches Blocked",
                    value = state.config.blockedLaunchesCount
                )
                TextButton(onClick = onResetCounters) {
                    Text(
                        text = "Reset",
                        color = LockdownColors.TextSecondary,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun CounterStat(label: String, value: Long) {
    Column {
        Text(
            text = value.toString(),
            style = TextStyle(
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum"
            ),
            color = LockdownColors.TextPrimary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = LockdownColors.TextSecondary
        )
    }
}

@Composable
private fun ProtectionLayersCard(
    state: LockdownUiState,
    onGrantVpn: () -> Unit,
    onOpenNotificationListenerSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = LockdownColors.Surface),
        border = BorderStroke(1.dp, LockdownColors.Border),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "LOCKDOWN SHIELDS",
                style = MaterialTheme.typography.labelMedium,
                color = LockdownColors.TextSecondary
            )

            ShieldRow(
                icon = Icons.Rounded.WifiOff,
                title = "Network Blackhole (VPN)",
                subtitle = "Blocks 100% of internet, messages & VoIP calls",
                ready = state.env.vpnConsentGranted,
                active = state.env.vpnRunning,
                actionLabel = if (state.env.vpnConsentGranted) "Ready" else "Grant VPN",
                onAction = onGrantVpn
            )

            HorizontalDivider(color = LockdownColors.Border)

            ShieldRow(
                icon = Icons.Rounded.NotificationsOff,
                title = "Notification Suppressor",
                subtitle = "Instantly cancels message & incoming call notifications",
                ready = state.env.notificationPermissionGranted,
                active = state.env.notificationServiceConnected,
                actionLabel = if (state.env.notificationPermissionGranted) "Enabled" else "Enable",
                onAction = onOpenNotificationListenerSettings
            )

            HorizontalDivider(color = LockdownColors.Border)

            ShieldRow(
                icon = Icons.Rounded.Block,
                title = "App & Call Screen Blocker",
                subtitle = "Blocks opening WhatsApp or answering call screens",
                ready = state.env.accessibilityEnabled,
                active = state.env.accessibilityConnected,
                actionLabel = if (state.env.accessibilityEnabled) "Enabled" else "Enable",
                onAction = onOpenAccessibilitySettings
            )
        }
    }
}

@Composable
private fun ShieldRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    ready: Boolean,
    active: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = when {
                active -> LockdownColors.Crimson
                ready -> LockdownColors.Emerald
                else -> LockdownColors.Amber
            },
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = LockdownColors.TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = LockdownColors.TextSecondary
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        if (ready) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = actionLabel,
                tint = LockdownColors.Emerald,
                modifier = Modifier
                    .size(22.dp)
                    .clickable(onClick = onAction)
            )
        } else {
            OutlinedButton(
                onClick = onAction,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = LockdownColors.Amber
                )
            }
        }
    }
}

@Composable
private fun PrivilegeEngineCard(
    state: LockdownUiState,
    onSelectPrivilegeMode: (PrivilegeMode) -> Unit,
    onToggleDeepFreeze: (Boolean) -> Unit,
    onToggleResumeOnBoot: (Boolean) -> Unit,
    onRequestShizukuPermission: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = LockdownColors.Surface),
        border = BorderStroke(1.dp, LockdownColors.Border),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Terminal,
                    contentDescription = null,
                    tint = LockdownColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "SHUTDOWN ENGINE (OPTIONAL FORCE-STOP)",
                    style = MaterialTheme.typography.labelMedium,
                    color = LockdownColors.TextSecondary
                )
            }

            PrivilegeMode.entries.forEach { mode ->
                val selected = state.config.privilegeMode == mode
                val availabilityText = when (mode) {
                    PrivilegeMode.STANDARD -> "Always available"
                    PrivilegeMode.SHIZUKU -> when {
                        state.env.shizukuPermissionGranted -> "Shizuku authorized"
                        state.env.shizukuRunning -> "Shizuku running (tap Grant)"
                        else -> "Shizuku service not detected"
                    }
                    PrivilegeMode.ROOT -> if (state.env.rootAvailable) "Root (su) detected" else "Root not detected"
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) LockdownColors.SurfaceElevated else Color.Transparent)
                        .clickable { onSelectPrivilegeMode(mode) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = selected,
                        onClick = { onSelectPrivilegeMode(mode) },
                        colors = RadioButtonDefaults.colors(selectedColor = LockdownColors.Crimson)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = LockdownColors.TextPrimary
                        )
                        Text(
                            text = "${mode.subtitle} • $availabilityText",
                            style = MaterialTheme.typography.labelMedium,
                            color = LockdownColors.TextSecondary
                        )
                    }

                    if (mode == PrivilegeMode.SHIZUKU &&
                        state.env.shizukuRunning &&
                        !state.env.shizukuPermissionGranted
                    ) {
                        OutlinedButton(
                            onClick = onRequestShizukuPermission,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "Grant",
                                style = MaterialTheme.typography.labelMedium,
                                color = LockdownColors.Amber
                            )
                        }
                    }
                }
            }

            if (state.config.privilegeMode != PrivilegeMode.STANDARD) {
                HorizontalDivider(color = LockdownColors.Border)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Deep Freeze (Suspend Package)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = LockdownColors.TextPrimary
                        )
                        Text(
                            text = "Runs `cmd package suspend` so Android freezes all alarms & FCM wakeups",
                            style = MaterialTheme.typography.labelMedium,
                            color = LockdownColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = state.config.deepFreezeSuspend,
                        onCheckedChange = onToggleDeepFreeze,
                        colors = SwitchDefaults.colors(checkedThumbColor = LockdownColors.Crimson)
                    )
                }
            }

            HorizontalDivider(color = LockdownColors.Border)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Resume Lockdown After Reboot",
                        style = MaterialTheme.typography.bodyMedium,
                        color = LockdownColors.TextPrimary
                    )
                    Text(
                        text = "Automatically restarts VPN blackhole on boot if locked down",
                        style = MaterialTheme.typography.labelMedium,
                        color = LockdownColors.TextSecondary
                    )
                }
                Switch(
                    checked = state.config.resumeOnBoot,
                    onCheckedChange = onToggleResumeOnBoot,
                    colors = SwitchDefaults.colors(checkedThumbColor = LockdownColors.Crimson)
                )
            }

            if (!state.config.lastPrivilegeReport.isNullOrBlank()) {
                Text(
                    text = "Last action: ${state.config.lastPrivilegeReport}",
                    style = MaterialTheme.typography.labelMedium,
                    color = LockdownColors.TextSecondary
                )
            }
        }
    }
}

@Composable
private fun AppTargetRow(
    app: InstalledApp,
    selected: Boolean,
    isLockedDown: Boolean,
    onToggle: () -> Unit
) {
    val border = when {
        selected && isLockedDown -> LockdownColors.Crimson
        selected -> LockdownColors.Crimson.copy(alpha = 0.5f)
        else -> LockdownColors.Border
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) LockdownColors.SurfaceElevated else LockdownColors.Surface
        ),
        border = BorderStroke(1.dp, border),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIconBadge(drawable = app.icon)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = app.label,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = LockdownColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (app.isPriorityMessenger) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            color = LockdownColors.CrimsonContainer,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "WHATSAPP",
                                style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                color = LockdownColors.Crimson,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = app.packageName,
                    style = MaterialTheme.typography.labelMedium,
                    color = LockdownColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Checkbox(
                checked = selected,
                onCheckedChange = { onToggle() },
                colors = CheckboxDefaults.colors(
                    checkedColor = LockdownColors.Crimson,
                    uncheckedColor = LockdownColors.TextSecondary
                )
            )
        }
    }
}

@Composable
private fun AppIconBadge(drawable: Drawable?) {
    val bitmap = remember(drawable) { drawable?.toBitmapSafe(96) }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
        )
    } else {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(LockdownColors.SurfaceElevated),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = null,
                tint = LockdownColors.TextSecondary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

private fun Drawable.toBitmapSafe(sizePx: Int): Bitmap? {
    return runCatching {
        if (this is BitmapDrawable &&
            bitmap != null &&
            !bitmap.isRecycled &&
            bitmap.config != Bitmap.Config.HARDWARE
        ) {
            bitmap
        } else {
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val copy = constantState?.newDrawable()?.mutate() ?: this
            copy.setBounds(0, 0, canvas.width, canvas.height)
            copy.draw(canvas)
            bmp
        }
    }.getOrNull()
}
