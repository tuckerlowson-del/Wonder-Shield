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
                val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                    if (it.resultCode == Activity.RESULT_OK) {
                        ContextCompat.startForegroundService(this@MainActivity,
                            Intent(this@MainActivity, VpnDnsService::class.java).setAction(VpnDnsService.ACTION_START))
                        active = true
                    }
                }
                Surface(Modifier.fillMaxSize(), color = Color(0xFF07111F)) {
                    Column(Modifier.fillMaxSize().padding(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("WONDER STUDIOS", color = Color(0xFF39D9FF), style = MaterialTheme.typography.labelLarge)
                        Text("Wonder Shield", color = Color.White, style = MaterialTheme.typography.headlineLarge)
                        Text("Your digital space. Your control.", color = Color(0xFFB8C7D9))
                        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF10243A))) {
                            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(if (active) "PROTECTION ACTIVE" else "PROTECTION OFF",
                                    color = if (active) Color(0xFF65E6B0) else Color(0xFFFFC66D),
                                    style = MaterialTheme.typography.titleMedium)
                                Text("Encrypted DNS filtering through Cloudflare Family DNS.", color = Color.White)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("DNS filtering", color = Color.White)
                                    Switch(checked = active, onCheckedChange = { enabled ->
                                        if (enabled) {
                                            val intent = VpnService.prepare(this@MainActivity)
                                            if (intent == null) {
                                                ContextCompat.startForegroundService(this@MainActivity,
                                                    Intent(this@MainActivity, VpnDnsService::class.java).setAction(VpnDnsService.ACTION_START))
                                                active = true
                                            } else permission.launch(intent)
                                        } else {
                                            startService(Intent(this@MainActivity, VpnDnsService::class.java).setAction(VpnDnsService.ACTION_STOP))
                                            active = false
                                        }
                                    })
                                }
                            }
                        }
                        Button(onClick = { startActivity(Intent(this@MainActivity, BrowserActivity::class.java)) },
                            modifier = Modifier.fillMaxWidth()) { Text("Open Wonder Shield Browser") }
                        Button(onClick = {
                            if (Settings.canDrawOverlays(this@MainActivity)) {
                                ContextCompat.startForegroundService(this@MainActivity,
                                    Intent(this@MainActivity, FloatingMenuService::class.java))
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
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Protection layers", color = Color.White, style = MaterialTheme.typography.titleMedium)
                                Text("• Cloudflare Family DNS over TLS with secondary resolver retry", color = Color(0xFFCAD6E2))
                                Text("• Local domain override list", color = Color(0xFFCAD6E2))
                                Text("• Browser navigation and subresource domain checks", color = Color(0xFFCAD6E2))
                                Text("• Google SafeSearch preference and Android Safe Browsing", color = Color(0xFFCAD6E2))
                            }
                        }
                        Text("Android 8+ • One APK • No browsing-history upload", color = Color(0xFF8296AD), style = MaterialTheme.typography.bodySmall)
                        Text("Limitations: apps using private encrypted DNS, proxies, direct IPs, or other bypass routes may not be filtered. IPv6 DNS and DNS-over-TCP are not yet handled.",
                            color = Color(0xFF8296AD), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}