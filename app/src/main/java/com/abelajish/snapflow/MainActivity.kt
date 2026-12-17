package com.abelajish.snapflow

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import coil.compose.AsyncImage
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val photoStore by lazy { PhotoStore(this) }
    private val photos = mutableStateOf<List<PhotoRecord>>(emptyList())
    private var observer: ContentObserver? = null
    private fun imagePermissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
    private fun hasFullPhotoPermission() = ContextCompat.checkSelfPermission(this, if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    private fun hasPermission(): Boolean {
        if (hasFullPhotoPermission()) return true
        return Build.VERSION.SDK_INT >= 34 && ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
    }

    private fun refresh(scanMedia: Boolean = false) {
        lifecycleScope.launch {
            val list = withContext(Dispatchers.IO) {
                if (scanMedia && hasPermission()) PhotoScanner.scan(this@MainActivity, promptNew = getSharedPreferences("snapflow", Context.MODE_PRIVATE).getBoolean("monitoring", false))
                photoStore.getAll()
            }
            photos.value = list
        }
    }

    private fun startMonitorService() {
        if (hasPermission() && Settings.canDrawOverlays(this) &&
            getSharedPreferences("snapflow", Context.MODE_PRIVATE).getBoolean("monitoring", false)) {
            ContextCompat.startForegroundService(this, Intent(this, PhotoMonitorService::class.java))
        }
    }

    private fun setMonitoring(enabled: Boolean) {
        getSharedPreferences("snapflow", Context.MODE_PRIVATE).edit().putBoolean("monitoring", enabled).apply()
        val wm = WorkManager.getInstance(this)
        if (enabled) {
            val startedAt = System.currentTimeMillis() / 1000L
            getSharedPreferences("snapflow", Context.MODE_PRIVATE).edit().putLong("monitor_started_at", startedAt).apply()
            PhotoStore(this).use { it.pruneBefore(startedAt) }
            val request = PeriodicWorkRequestBuilder<PhotoScanWorker>(15, TimeUnit.MINUTES).build()
            wm.enqueueUniquePeriodicWork("snapflow-camera-scan", ExistingPeriodicWorkPolicy.UPDATE, request)
            if (Settings.canDrawOverlays(this)) startMonitorService()
        } else {
            wm.cancelUniqueWork("snapflow-camera-scan")
            stopService(Intent(this, PhotoMonitorService::class.java))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("snapflow", Context.MODE_PRIVATE)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                SnapFlowScreen(
                    monitoringStart = prefs.getBoolean("monitoring", false),
                    autoStart = prefs.getBoolean("auto_approve", false),
                    permissionGranted = hasPermission(),
                    fullPhotoAccess = hasFullPhotoPermission(),
                    overlayGranted = Settings.canDrawOverlays(this),
                    photos = photos.value,
                    onScan = { if (hasPermission()) refresh(scanMedia = true) },
                    onMonitoring = { enabled ->
                        setMonitoring(enabled)
                        if (enabled && !hasPermission()) { /* permission is requested by the screen */ }
                        if (enabled && hasPermission() && !Settings.canDrawOverlays(this)) {
                            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + packageName)))
                        }
                    },
                    onAutoApprove = { prefs.edit().putBoolean("auto_approve", it).apply() },
                    onReject = { ids ->
                        lifecycleScope.launch(Dispatchers.IO) {
                            photoStore.setRejected(ids)
                            withContext(Dispatchers.Main) { refresh() }
                        }
                    },
                    onApprove = { ids ->
                        lifecycleScope.launch(Dispatchers.IO) {
                            photoStore.setApproved(ids)
                            withContext(Dispatchers.Main) { refresh() }
                        }
                    },
                    onRequestOverlay = { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + packageName))) },
                    onOpenGooglePhotos = {
                        val launch = packageManager.getLaunchIntentForPackage("com.google.android.apps.photos")
                        if (launch != null) startActivity(launch) else Toast.makeText(this, "Google Photos is not installed.", Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        startMonitorService()
        refresh()
    }

    override fun onStart() {
        super.onStart()
        if (hasPermission()) {
            refresh()
            observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean, uri: Uri?) { refresh() }
            }.also { contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, it) }
        }
    }

    override fun onStop() {
        observer?.let { contentResolver.unregisterContentObserver(it) }
        observer = null
        super.onStop()
    }

    @Composable
    private fun SnapFlowScreen(
        monitoringStart: Boolean, autoStart: Boolean, permissionGranted: Boolean, fullPhotoAccess: Boolean, overlayGranted: Boolean, photos: List<PhotoRecord>,
        onScan: () -> Unit, onMonitoring: (Boolean) -> Unit, onAutoApprove: (Boolean) -> Unit,
        onApprove: (Set<Long>) -> Unit, onReject: (Set<Long>) -> Unit, onRequestOverlay: () -> Unit, onOpenGooglePhotos: () -> Unit
    ) {
        val selected = remember { mutableStateListOf<Long>() }
        var monitoring by remember { mutableStateOf(monitoringStart) }
        var autoApprove by remember { mutableStateOf(autoStart) }
        var queueFilter by remember { mutableStateOf("Pending") }
        val visiblePhotos = when (queueFilter) {
            "Approved" -> photos.filter { it.approved }
            "Rejected" -> photos.filter { it.rejected }
            "All" -> photos
            else -> photos.filter { !it.approved && !it.rejected }
        }
        val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            if (hasPermission()) { onScan(); if (monitoring) startMonitorService() }
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Spacer(Modifier.height(22.dp))
                Text("SnapFlow", fontSize = 32.sp, fontWeight = FontWeight.Bold)
                Text("Your Samsung Camera. Your Google Photos. Your approval.")
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Camera photo monitor", style = MaterialTheme.typography.titleLarge)
                        Text("SnapFlow watches DCIM/Camera. It never takes photos or uploads them.")
                        SettingRow("Monitor new camera photos", "Background reconciliation and an optional floating prompt.", monitoring) {
                            monitoring = it
                            onMonitoring(it)
                            if (it && !permissionGranted) permissionLauncher.launch(imagePermissions())
                        }
                        if (!fullPhotoAccess) Button(onClick = { permissionLauncher.launch(imagePermissions()) }) { Text(if (permissionGranted) "Change photo access" else "Allow photo access") }
                        if (monitoring && !overlayGranted) Button(onClick = onRequestOverlay) { Text("Allow display over other apps") }
                        if (permissionGranted && fullPhotoAccess) Text("Full photo access granted", color = MaterialTheme.colorScheme.primary)
                        if (permissionGranted && !fullPhotoAccess) Text("Limited photo access: SnapFlow can only detect photos you selected. Choose Allow all photos to monitor every Camera capture.", color = MaterialTheme.colorScheme.error)
                        if (overlayGranted) Text("Floating prompt permission granted", color = MaterialTheme.colorScheme.primary)
                        Button(onClick = onScan, modifier = Modifier.fillMaxWidth()) { Text("Scan camera folder now") }
                    }
                }
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Approval preferences", style = MaterialTheme.typography.titleLarge)
                        SettingRow("Auto-approve future photos", "Off by default. Approval does not mean album insertion.", autoApprove) {
                            autoApprove = it; onAutoApprove(it)
                        }
                        Text("Approval records your choice in SnapFlow. It does not add photos to Google Photos or verify cloud backup.")
                    }
                }
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Existing shared album", style = MaterialTheme.typography.titleLarge)
                        Text("Manual Google Photos handoff", fontWeight = FontWeight.SemiBold)
                        Text("Google Photos does not provide a supported public API for SnapFlow to add arbitrary existing camera photos to your existing shared album. You stay in control of the final step.")
                        Text("Open Google Photos, select the photos you approved, tap Add to, then choose your shared album. Backup completion is not verified by SnapFlow.", style = MaterialTheme.typography.bodySmall)
                        Button(onClick = onOpenGooglePhotos, modifier = Modifier.fillMaxWidth()) { Text("Open Google Photos") }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Photo queue (" + visiblePhotos.size + ")", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Pending", "Approved", "Rejected", "All").forEach { value ->
                        FilterChip(selected = queueFilter == value, onClick = { queueFilter = value; selected.clear() }, label = { Text(value) })
                    }
                }
                if (queueFilter == "Pending" && visiblePhotos.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            selected.clear(); selected.addAll(visiblePhotos.map { it.id })
                        }) { Text("Select all") }
                        if (selected.isNotEmpty()) {
                            TextButton(onClick = { onApprove(selected.toSet()); selected.clear() }) { Text("Approve ${selected.size}") }
                            TextButton(onClick = { onReject(selected.toSet()); selected.clear() }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Reject ${selected.size}") }
                        }
                    }
                }
            }
            if (visiblePhotos.isEmpty()) item { Text(if (queueFilter == "Pending") "No photos are waiting for approval." else "No photos in this section yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 18.dp)) }
            items(visiblePhotos, key = { it.id }) { photo ->
                val isPending = !photo.approved && !photo.rejected
                Card(Modifier.fillMaxWidth().clickable(enabled = isPending) {
                    if (selected.contains(photo.id)) selected.remove(photo.id) else selected.add(photo.id)
                }) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AsyncImage(
                            model = photo.uri,
                            contentDescription = photo.name,
                            modifier = Modifier.size(68.dp).clip(RoundedCornerShape(12.dp))
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(photo.name, fontWeight = FontWeight.SemiBold)
                            Text(DateFormat.getDateTimeInstance().format(Date(photo.dateAdded * 1000)), style = MaterialTheme.typography.bodySmall)
                            Text(photo.status, color = when { photo.rejected -> MaterialTheme.colorScheme.error; photo.approved -> MaterialTheme.colorScheme.primary; else -> MaterialTheme.colorScheme.secondary }, style = MaterialTheme.typography.bodySmall)
                        }
                        if (isPending) Checkbox(checked = selected.contains(photo.id), onCheckedChange = { checked ->
                            if (checked) { if (!selected.contains(photo.id)) selected.add(photo.id) } else selected.remove(photo.id)
                        })
                    }
                }
            }
            item {
                Spacer(Modifier.height(24.dp))
                Text("Backup status is not inferred. Google Photos remains responsible for backup; SnapFlow cannot verify per-photo cloud completion through a public API.")
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    @Composable
    private fun SettingRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(title, fontWeight = FontWeight.Medium); Text(subtitle, style = MaterialTheme.typography.bodySmall) }
            Switch(checked = checked, onCheckedChange = onChange)
        }
    }
}