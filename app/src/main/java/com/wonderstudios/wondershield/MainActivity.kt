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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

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

                Surface(Modifier.fillMaxSize(), color = Color(0xFF07111F)) {
                    Column(Modifier.fillMaxSize().padding(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("WONDER STUDIOS", color = Color(0xFF39D9FF), style = MaterialTheme.typography.labelLarge)
                        Text("Wonder Shield", color = Color.White, style = MaterialTheme.typography.headlineLarge)
                        Text("Your digital space. Your control.", color = Color(0xFFB8C7D9))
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
                        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF10243A))) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Android system protection", color = Color.White, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "For stronger protection, open Android VPN settings, select Wonder Shield, enable Always-on VPN, then enable Block connections without VPN if Android offers it. These are Android system controls and remain visible to you.",
                                    color = Color(0xFFB8C7D9), style = MaterialTheme.typography.bodySmall
                                )
                                OutlinedButton(
                                    onClick = { startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Open Android VPN settings") }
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
                                Text("• Encrypted Cloudflare Family DNS over TLS with resolver fallback", color = Color(0xFFCAD6E2))
                                Text("• Local domain override list", color = Color(0xFFCAD6E2))
                                Text("• Browser navigation and subresource domain checks", color = Color(0xFFCAD6E2))
                                Text("• Google SafeSearch is requested for searches in the built-in browser", color = Color(0xFFCAD6E2))
                                Text("• Cloudflare Family DNS adds network-level adult-domain filtering", color = Color(0xFFCAD6E2))
                            }
                        }
                        Text("Android 8+ • One APK • No browsing-history upload", color = Color(0xFF8296AD), style = MaterialTheme.typography.bodySmall)
                        Text("Important: DNS filtering does not inspect images, videos or captions inside other apps. Some apps and encrypted DNS routes may bypass domain filtering. Android's system settings remain in control of VPN permissions and app removal. Wonder Shield cannot make itself impossible to uninstall.",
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
