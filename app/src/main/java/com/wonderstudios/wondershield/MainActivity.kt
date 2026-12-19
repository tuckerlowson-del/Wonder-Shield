package com.wonderstudios.wondershield

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

private val Night = Color(0xFF07111F)
private val Panel = Color(0xCC142840)
private val Cyan = Color(0xFF53DFFF)
private val Muted = Color(0xFF9EB2C8)
private val Green = Color(0xFF62E6B2)

class MainActivity : ComponentActivity() {\n    private var refreshUi: (() -> Unit)? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DomainPolicy.load(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Cyan, secondary = Color(0xFF9C8CFF),
                background = Night, surface = Panel
            )) {
                var active by remember { mutableStateOf(VpnDnsService.isRunning) }
                var stats by remember { mutableStateOf(BlockStats.snapshot(this@MainActivity)) }
                var customDomain by remember { mutableStateOf("") }
                var personalDomains by remember { mutableStateOf(DomainPolicy.personalDomains()) }
                var adsEnabled by remember { mutableStateOf(DomainPolicy.isAdBlockingEnabled(this@MainActivity)) }
                var overlayEnabled by remember { mutableStateOf(Settings.canDrawOverlays(this@MainActivity)) }\n                refreshUi = {\n                    active = VpnDnsService.isRunning\n                    overlayEnabled = Settings.canDrawOverlays(this@MainActivity)\n                }

                DisposableEffect(Unit) {
                    val prefs = getSharedPreferences("wonder_shield_block_stats", MODE_PRIVATE)
                    val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
                        stats = BlockStats.snapshot(this@MainActivity)
                    }
                    prefs.registerOnSharedPreferenceChangeListener(listener)
                    onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
                }

                val vpnPermission = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartActivityForResult()
                ) { result ->
                    if (result.resultCode == Activity.RESULT_OK) {
                        startProtection()
                        active = VpnDnsService.isRunning
                    } else active = false
                }

                Surface(Modifier.fillMaxSize(), color = Night) {
                    Column(
                        Modifier.fillMaxSize()
                            .background(Brush.verticalGradient(listOf(Color(0xFF102B46), Night, Color(0xFF090F1B))))
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("WONDER STUDIOS  /  SECURITY", color = Cyan, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            Text("Wonder Shield", color = Color.White, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                            Text("Your digital space. Your control.", color = Muted)
                        }

                        GlassCard {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(if (active) "PROTECTION ACTIVE" else "PROTECTION PAUSED",
                                        color = if (active) Green else Color(0xFFFFC66D),
                                        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                    Text(if (active) "DNS filtering is running on this device."
                                        else "Start protection when you are ready.", color = Color.White)
                                }
                                Text(if (active) "●" else "○", color = if (active) Green else Muted, style = MaterialTheme.typography.headlineLarge)
                            }
                            Button(
                                onClick = {
                                    if (active || VpnDnsService.isRunning) {
                                        startService(Intent(this@MainActivity, VpnDnsService::class.java).setAction(VpnDnsService.ACTION_STOP))
                                        active = false
                                    } else {
                                        val prepare = VpnService.prepare(this@MainActivity)
                                        if (prepare == null) {
                                            startProtection()
                                            active = VpnDnsService.isRunning
                                        } else vpnPermission.launch(prepare)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(if (active) "Pause protection" else "Enable protection") }
                            Text("Android will ask for VPN permission the first time. Only DNS traffic is sent through the filtering tunnel.",
                                color = Muted, style = MaterialTheme.typography.bodySmall)
                        }

                        GlassCard {
                            SectionTitle("Protection overview", "Local device statistics")
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                StatTile("Sites", stats.sitesBlocked.toString(), Modifier.weight(1f))
                                StatTile("Ads", stats.adsBlocked.toString(), Modifier.weight(1f))
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                StatTile("Other", stats.otherRequestsBlocked.toString(), Modifier.weight(1f))
                                StatTile("Events", stats.totalBlocked.toString(), Modifier.weight(1f))
                            }
                            Text("Unique blocked domains are counted for Sites and Ads. Event totals count recorded DNS blocks.",
                                color = Muted, style = MaterialTheme.typography.bodySmall)
                        }

                        GlassCard {
                            SectionTitle("Protection modules", "Changes apply to DNS filtering and the built-in browser where supported")
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(Modifier.weight(1f)) {
                                    Text("Ad & tracker shield", color = Color.White, fontWeight = FontWeight.SemiBold)
                                    Text("Block domains in the bundled ad/tracker list.", color = Muted, style = MaterialTheme.typography.bodySmall)
                                }
                                Switch(checked = adsEnabled, onCheckedChange = {
                                    DomainPolicy.setAdBlockingEnabled(this@MainActivity, it)
                                    adsEnabled = it
                                })
                            }
                            HorizontalDivider(color = Color(0x334C6B88))
                            ModuleRow("Family DNS protection", "Cloudflare Family DNS with encrypted DNS-over-TLS.", true)
                            HorizontalDivider(color = Color(0x334C6B88))
                            ModuleRow("Personal block list", "Your custom domain rules are stored on this device.", true)
                            HorizontalDivider(color = Color(0x334C6B88))
                            ModuleRow("Browser protection", "Safe Browsing, blocked-domain checks and third-party cookie restrictions.", true)
                        }

                        GlassCard {
                            SectionTitle("Personal block list", "Add a domain to block on this device")
                            OutlinedTextField(
                                value = customDomain, onValueChange = { customDomain = it },
                                modifier = Modifier.fillMaxWidth(), singleLine = true,
                                label = { Text("example.com") }
                            )
                            Button(
                                onClick = {
                                    if (DomainPolicy.addPersonalDomain(this@MainActivity, customDomain)) {
                                        personalDomains = DomainPolicy.personalDomains()
                                        customDomain = ""
                                    }
                                },
                                enabled = customDomain.isNotBlank(),
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Add domain") }
                            if (personalDomains.isEmpty()) {
                                Text("No personal domains added yet.", color = Muted)
                            } else {
                                personalDomains.sorted().forEach { domain ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(domain, color = Color.White, modifier = Modifier.weight(1f))
                                        TextButton(onClick = {
                                            DomainPolicy.removePersonalDomain(this@MainActivity, domain)
                                            personalDomains = DomainPolicy.personalDomains()
                                        }) { Text("Remove", color = Color(0xFFFF9A9A)) }
                                    }
                                }
                            }
                        }

                        GlassCard {
                            SectionTitle("Quick access", "Tools")
                            OutlinedButton(onClick = { startActivity(Intent(this@MainActivity, BrowserActivity::class.java)) },
                                modifier = Modifier.fillMaxWidth()) { Text("Open protected browser") }
                            OutlinedButton(onClick = {
                                if (Settings.canDrawOverlays(this@MainActivity)) {
                                    ContextCompat.startForegroundService(this@MainActivity,
                                        Intent(this@MainActivity, FloatingMenuService::class.java))
                                    overlayEnabled = true
                                } else startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    android.net.Uri.parse("package:$packageName")))
                            }, modifier = Modifier.fillMaxWidth()) {
                                Text(if (overlayEnabled) "Show floating menu" else "Allow floating menu")
                            }
                            Text("The optional floating menu requires Android's Display over other apps permission.",
                                color = Muted, style = MaterialTheme.typography.bodySmall)
                        }

                        Text("Android 8+  •  Local statistics  •  No browsing-history upload",
                            color = Muted, style = MaterialTheme.typography.labelSmall)
                        Text("DNS filtering cannot inspect page contents or guarantee blocking every advert. Apps using their own encrypted DNS, proxies or alternate routes may bypass DNS rules. YouTube and other same-domain ads cannot be reliably blocked by DNS alone.",
                            color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }

    private fun startProtection() {
        ContextCompat.startForegroundService(this,
            Intent(this, VpnDnsService::class.java).setAction(VpnDnsService.ACTION_START))
    }

    override fun onResume() {
        super.onResume()
        if (::class.java.isInstance(this)) {
            // Refresh service state when returning from Android permission/settings screens.
            window.decorView.post { }
        }
    }
}

@Composable
private fun GlassCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = Panel),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
private fun SectionTitle(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(subtitle, color = Muted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.background(Color(0x553B5B78), RoundedCornerShape(18.dp)).padding(14.dp)) {
        Text(value, color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(label, color = Muted, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun ModuleRow(title: String, detail: String, enabled: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontWeight = FontWeight.SemiBold)
            Text(detail, color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        Text(if (enabled) "ON" else "OFF", color = Green, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
    }
}
