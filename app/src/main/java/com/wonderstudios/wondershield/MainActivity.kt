package com.wonderstudios.wondershield

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.io.File
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DomainPolicy.load(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Color(0xFF39D9FF), secondary = Color(0xFF8B7CFF),
                background = Color(0xFF07111F), surface = Color(0xFF10243A)
            )) {
                var active by remember { mutableStateOf(VpnDnsService.isRunning) }
                var overlayEnabled by remember { mutableStateOf(Settings.canDrawOverlays(this@MainActivity)) }
                var stats by remember { mutableStateOf(BlockStats.snapshot(this@MainActivity)) }
                var customDomain by remember { mutableStateOf("") }
                var personalDomains by remember { mutableStateOf(DomainPolicy.personalDomains()) }
                var updateBusy by remember { mutableStateOf(false) }
                var updateStatus by remember { mutableStateOf("Check GitHub for the latest production release.") }
                var availableUpdate by remember { mutableStateOf<ReleaseUpdate?>(null) }
                var preparedUpdatePath by rememberSaveable { mutableStateOf<String?>(null) }
                val updateExecutor = remember { Executors.newSingleThreadExecutor() }
                DisposableEffect(updateExecutor) {
                    onDispose { updateExecutor.shutdownNow() }
                }
                val installer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                    when (result.resultCode) {
                        Activity.RESULT_OK -> {
                            preparedUpdatePath = null
                            updateStatus = "Android reports that the update was installed. Reopen Wonder Shield if it does not restart automatically."
                        }
                        Activity.RESULT_CANCELED -> updateStatus = "Installation was canceled. The verified APK is still ready; tap Install verified update to try again."
                        else -> {
                            val installResult = result.data?.getIntExtra("android.intent.extra.INSTALL_RESULT", Int.MIN_VALUE)
                            updateStatus = if (installResult != null && installResult != Int.MIN_VALUE) {
                                "Android could not install the update (installer result $installResult). The verified APK is still ready; check available storage and try again."
                            } else {
                                "Android did not complete the installation. The verified APK is still ready; check Android's installer and try again."
                            }
                        }
                    }
                }
                fun openPreparedInstaller() {
                    val apk = preparedUpdatePath?.let(::File)
                    if (apk == null || !apk.isFile) {
                        preparedUpdatePath = null
                        updateStatus = "Verified APK is no longer available. Check for updates and download it again."
                        return
                    }
                    try {
                        installer.launch(UpdateManager.installIntent(this@MainActivity, apk))
                        updateStatus = "Android's package installer is ready. Review and confirm the update there."
                    } catch (_: Exception) {
                        updateStatus = "Could not open Android's package installer. The verified APK remains in private app storage."
                    }
                }
                val unknownSourcesPermission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                    if (android.os.Build.VERSION.SDK_INT >= 26 && packageManager.canRequestPackageInstalls()) {
                        openPreparedInstaller()
                    } else {
                        updateStatus = "Install permission was not granted. The verified APK is still ready; allow installs for Wonder Shield in Android settings, then tap Install verified update again."
                    }
                }
                DisposableEffect(Unit) {
                    val prefs = getSharedPreferences("wonder_shield_block_stats", MODE_PRIVATE)
                    val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
                        stats = BlockStats.snapshot(this@MainActivity)
                    }
                    prefs.registerOnSharedPreferenceChangeListener(listener)
                    onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
                }
                val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                    if (it.resultCode == Activity.RESULT_OK) {
                        ContextCompat.startForegroundService(this@MainActivity,
                            Intent(this@MainActivity, VpnDnsService::class.java).setAction(VpnDnsService.ACTION_START))
                        active = true
                    } else {
                        active = false
                    }
                }

                LaunchedEffect(Unit) {
                    val intent = VpnService.prepare(this@MainActivity)
                    if (intent == null) {
                        ContextCompat.startForegroundService(this@MainActivity,
                            Intent(this@MainActivity, VpnDnsService::class.java).setAction(VpnDnsService.ACTION_START))
                        active = true
                    } else {
                        permission.launch(intent)
                    }
                }

                LaunchedEffect(Unit) {
                    if (packageName == UpdateManager.PRODUCTION_PACKAGE_ID) {
                        updateBusy = true
                        updateStatus = "Checking the latest GitHub release…"
                        updateExecutor.execute {
                            when (val result = UpdateManager.checkLatest(this@MainActivity)) {
                                is ReleaseCheckResult.Available -> runOnUiThread {
                                    availableUpdate = result.update
                                    updateStatus = "Installed version code ${result.installedVersionCode}; a newer release is available. Verify the APK before installing."
                                    updateBusy = false
                                }
                                is ReleaseCheckResult.Current -> runOnUiThread {
                                    updateStatus = "Wonder Shield is up to date (version code ${result.installedVersionCode})."
                                    updateBusy = false
                                }
                                is ReleaseCheckResult.Failed -> runOnUiThread {
                                    updateStatus = "Automatic update check stopped safely: ${result.reason}"
                                    updateBusy = false
                                }
                            }
                        }
                    }
                }

                Surface(Modifier.fillMaxSize(), color = Color(0xFF07111F)) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("WONDER STUDIOS", color = Color(0xFF39D9FF), style = MaterialTheme.typography.labelLarge)
                        Text("Wonder Shield", color = Color.White, style = MaterialTheme.typography.headlineLarge)
                        Text("Your digital space. Your control.", color = Color(0xFFB8C7D9))
                        if (packageName == UpdateManager.PRODUCTION_PACKAGE_ID) {
                            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF10243A))) {
                                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("App updates", color = Color.White, style = MaterialTheme.typography.titleMedium)
                                    Text(updateStatus, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                        color = Color(0xFFB8C7D9), style = MaterialTheme.typography.bodySmall)
                                    availableUpdate?.let { update ->
                                        Text("Version code ${update.versionCode} is available", color = Color(0xFF65E6B0))
                                        Text("Release notes\n${update.releaseNotes}", color = Color(0xFFCAD6E2), style = MaterialTheme.typography.bodySmall)
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(onClick = {
                                            updateBusy = true
                                            updateStatus = "Checking the latest GitHub release…"
                                            availableUpdate = null
                                            preparedUpdatePath = null
                                            updateExecutor.execute {
                                                when (val result = UpdateManager.checkLatest(this@MainActivity)) {
                                                    is ReleaseCheckResult.Available -> runOnUiThread {
                                                        availableUpdate = result.update
                                                        updateStatus = "Installed version code ${result.installedVersionCode}; a newer release is available. Verify the APK before installing."
                                                        updateBusy = false
                                                    }
                                                    is ReleaseCheckResult.Current -> runOnUiThread {
                                                        updateStatus = "Wonder Shield is up to date (version code ${result.installedVersionCode})."
                                                        updateBusy = false
                                                    }
                                                    is ReleaseCheckResult.Failed -> runOnUiThread {
                                                        updateStatus = if (result.reason.startsWith("Network error")) {
                                                            "${result.reason} No update was installed."
                                                        } else "Update check stopped safely: ${result.reason}"
                                                        updateBusy = false
                                                    }
                                                }
                                            }
                                        }, modifier = Modifier.fillMaxWidth(), enabled = !updateBusy) { Text("Check for updates") }
                                        availableUpdate?.let { update ->
                                            Button(onClick = {
                                                updateBusy = true
                                                updateStatus = "Downloading and verifying the signed APK…"
                                                updateExecutor.execute {
                                                    try {
                                                        val apk = UpdateManager.downloadAndValidate(this@MainActivity, update)
                                                        runOnUiThread {
                                                            preparedUpdatePath = apk.absolutePath
                                                            updateStatus = "APK downloaded and verified against this installed production app."
                                                            updateBusy = false
                                                        }
                                                    } catch (failure: Exception) {
                                                        runOnUiThread {
                                                            updateStatus = if (failure is java.io.IOException) {
                                                                "Network error while downloading the update. Check your internet connection and try again; no APK was installed."
                                                            } else {
                                                                "Update stopped safely: ${failure.message?.take(200) ?: "download or validation failed"}"
                                                            }
                                                            updateBusy = false
                                                        }
                                                    }
                                                }
                                            }, modifier = Modifier.fillMaxWidth(), enabled = !updateBusy) { Text("Download and verify") }
                                        }
                                        preparedUpdatePath?.let {
                                            Button(onClick = {
                                                if (android.os.Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
                                                    try {
                                                        unknownSourcesPermission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
                                                    } catch (_: Exception) {
                                                        updateStatus = "Android could not open the per-app install permission settings."
                                                    }
                                                } else {
                                                    openPreparedInstaller()
                                                }
                                            }, modifier = Modifier.fillMaxWidth(), enabled = !updateBusy) { Text("Install verified update") }
                                        }
                                    }
                                }
                            }
                        }
                        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF10243A))) {
                            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(if (active) "PROTECTION ACTIVE" else "PROTECTION NEEDS PERMISSION",
                                    color = if (active) Color(0xFF65E6B0) else Color(0xFFFFC66D),
                                    style = MaterialTheme.typography.titleMedium)
                                Text(
                                    if (active) "DNS protection starts automatically when Wonder Shield opens. Android manages the VPN connection."
                                    else "Approve Android's VPN connection request to start protection. Open Wonder Shield again if you dismiss it.",
                                    color = Color.White
                                )
                            }
                        }
                        Button(onClick = { startActivity(Intent(this@MainActivity, BrowserActivity::class.java)) },
                            modifier = Modifier.fillMaxWidth()) { Text("Open Wonder Shield Browser") }
                        Button(onClick = {
                            if (Settings.canDrawOverlays(this@MainActivity)) {
                                ContextCompat.startForegroundService(this@MainActivity, Intent(this@MainActivity, FloatingMenuService::class.java))
                                overlayEnabled = true
                            } else {
                                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:$packageName")))
                            }
                        }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (overlayEnabled) "Show floating protection menu" else "Allow floating menu")
                        }
                        Text("The floating circle opens a six-option radial menu above other apps. Android will ask you to allow display over other apps.",
                            color = Color(0xFFB8C7D9), style = MaterialTheme.typography.bodySmall)
                        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF10243A))) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Protection statistics", color = Color.White, style = MaterialTheme.typography.titleMedium)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column { Text("Sites blocked", color = Color(0xFFB8C7D9)); Text(stats.sitesBlocked.toString(), color = Color.White, style = MaterialTheme.typography.headlineMedium) }
                                    Column { Text("Ad domains", color = Color(0xFFB8C7D9)); Text(stats.adsBlocked.toString(), color = Color.White, style = MaterialTheme.typography.headlineMedium) }
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column { Text("Other requests", color = Color(0xFFB8C7D9)); Text(stats.otherRequestsBlocked.toString(), color = Color.White, style = MaterialTheme.typography.headlineMedium) }
                                    Column { Text("Total events", color = Color(0xFFB8C7D9)); Text(stats.totalBlocked.toString(), color = Color.White, style = MaterialTheme.typography.headlineMedium) }
                                }
                                Text("Counts are local to this device. DNS filtering can count domains, not identify every item blocked inside other apps.", color = Color(0xFF8296AD), style = MaterialTheme.typography.bodySmall)
                                OutlinedButton(onClick = { stats = BlockStats.snapshot(this@MainActivity) }) { Text("Refresh statistics") }
                            }
                        }
                        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF10243A))) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Personal block list", color = Color.White, style = MaterialTheme.typography.titleMedium)
                                Text("Add domains you want Wonder Shield to block in DNS filtering and its browser.", color = Color(0xFFB8C7D9), style = MaterialTheme.typography.bodySmall)
                                OutlinedTextField(value = customDomain, onValueChange = { customDomain = it },
                                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                                    label = { Text("Domain, e.g. example.com") })
                                Button(onClick = {
                                    if (DomainPolicy.addPersonalDomain(this@MainActivity, customDomain)) {
                                        personalDomains = DomainPolicy.personalDomains()
                                        customDomain = ""
                                    }
                                }, enabled = customDomain.isNotBlank()) { Text("Add to block list") }
                                Text(if (personalDomains.isEmpty()) "No personal domains added yet." else "Blocked domains: " + personalDomains.sorted().joinToString(", "),
                                    color = Color(0xFFB8C7D9), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF10243A))) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Protection layers", color = Color.White, style = MaterialTheme.typography.titleMedium)
                                Text("• Cloudflare Family DNS over TLS with resolver fallback", color = Color(0xFFCAD6E2))
                                Text("• Local domain override list", color = Color(0xFFCAD6E2))
                                Text("• Browser navigation and subresource domain checks", color = Color(0xFFCAD6E2))
                                Text("• Google SafeSearch is requested for searches in the built-in browser", color = Color(0xFFCAD6E2))
                                Text("• Cloudflare Family DNS adds network-level adult-domain filtering", color = Color(0xFFCAD6E2))
                            }
                        }
                        Text("Android 8+ • One APK • No browsing-history upload", color = Color(0xFF8296AD), style = MaterialTheme.typography.bodySmall)
                        Text("Important: DNS filtering does not inspect images, videos or captions inside other apps. Some apps and encrypted DNS routes may bypass domain filtering. Android's system settings remain in control of VPN permissions and uninstalling apps.",
                            color = Color(0xFF8296AD), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (Settings.canDrawOverlays(this)) {
            ContextCompat.startForegroundService(this, Intent(this, FloatingMenuService::class.java))
        }
    }
}
