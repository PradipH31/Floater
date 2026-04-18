package com.pradiph31.floater

import android.app.AppOpsManager
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pradiph31.floater.ui.theme.FloaterTheme

class MainActivity : ComponentActivity() {

    private val overlayPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            permissionsGranted.value = checkAllPermissions()
        }

    private val usagePermissionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            permissionsGranted.value = checkAllPermissions()
        }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            permissionsGranted.value = checkAllPermissions()
        }

    private val permissionsGranted = mutableStateOf(false)
    private val serviceRunning = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        permissionsGranted.value = checkAllPermissions()

        setContent {
            FloaterTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    FloaterApp(
                        permissionsGranted = permissionsGranted.value,
                        serviceRunning = serviceRunning.value,
                        onRequestPermissions = { requestPermissions() },
                        onAppSelected = { pkg, label -> startFloating(pkg, label) },
                        onStop = { stopFloating() }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        permissionsGranted.value = checkAllPermissions()
    }

    private fun checkAllPermissions(): Boolean {
        val overlay = Settings.canDrawOverlays(this)
        val usage = hasUsageStatsPermission()
        return overlay && usage
    }

    private fun hasUsageStatsPermission(): Boolean {
        val appOps = getSystemService(APP_OPS_SERVICE) as AppOpsManager
        val mode = appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun requestPermissions() {
        if (!Settings.canDrawOverlays(this)) {
            overlayPermissionLauncher.launch(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
            return
        }
        if (!hasUsageStatsPermission()) {
            usagePermissionLauncher.launch(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun startFloating(packageName: String, label: String) {
        val intent = Intent(this, FloatingService::class.java).apply {
            putExtra(FloatingService.EXTRA_PACKAGE_NAME, packageName)
            putExtra(FloatingService.EXTRA_APP_LABEL, label)
        }
        startForegroundService(intent)
        serviceRunning.value = true
    }

    private fun stopFloating() {
        stopService(Intent(this, FloatingService::class.java))
        serviceRunning.value = false
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FloaterApp(
    permissionsGranted: Boolean,
    serviceRunning: Boolean,
    onRequestPermissions: () -> Unit,
    onAppSelected: (String, String) -> Unit,
    onStop: () -> Unit
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }

    val installedApps = remember {
        val pm = context.packageManager
        pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .filter { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 }
            .map { AppItem(it.packageName, pm.getApplicationLabel(it).toString()) }
            .sortedBy { it.label.lowercase() }
    }

    val filteredApps = remember(searchQuery) {
        if (searchQuery.isBlank()) installedApps
        else installedApps.filter { it.label.contains(searchQuery, ignoreCase = true) }
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Floater") })
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .padding(16.dp)
        ) {
            if (!permissionsGranted) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Permissions required", fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        Text("Overlay and Usage Access permissions are needed.", style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = onRequestPermissions) {
                            Text("Grant Permissions")
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            if (serviceRunning) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Overlay is active", modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold)
                        Button(onClick = onStop, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                            Text("Stop")
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            Text("Select an app to track:", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search apps…") },
                singleLine = true
            )
            Spacer(Modifier.height(8.dp))

            LazyColumn {
                items(filteredApps, key = { it.packageName }) { app ->
                    ListItem(
                        headlineContent = { Text(app.label) },
                        supportingContent = { Text(app.packageName, style = MaterialTheme.typography.bodySmall) },
                        modifier = Modifier.clickable(enabled = permissionsGranted) {
                            onAppSelected(app.packageName, app.label)
                        }
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

data class AppItem(val packageName: String, val label: String)
