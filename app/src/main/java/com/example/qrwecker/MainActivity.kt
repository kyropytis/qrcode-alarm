package com.example.qrwecker

import android.Manifest
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import com.example.qrwecker.alarm.AlarmManagerHelper
import com.example.qrwecker.data.PreferencesManager
import com.example.qrwecker.theme.QRWeckerTheme
import com.example.qrwecker.ui.QrCodeScannerView
import com.example.qrwecker.utils.QrCodeGenerator
import java.util.Calendar
import java.util.Locale

class MainActivity : ComponentActivity() {

    private lateinit var prefs: PreferencesManager

    private val requestPermissionsLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { _ -> }

    private val requestSinglePermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = PreferencesManager(this)

        requestRequiredPermissions()
        requestBatteryOptimizationExemptionOnce()

        setContent {
            QRWeckerTheme {
                AppRoot(prefs = prefs, onRequestPermission = { permission ->
                    requestSinglePermissionLauncher.launch(permission)
                })
            }
        }
    }

    private fun requestRequiredPermissions() {
        val permissionsToRequest = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            permissionsToRequest.add(Manifest.permission.CAMERA)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                permissionsToRequest.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (permissionsToRequest.isNotEmpty()) {
            requestPermissionsLauncher.launch(permissionsToRequest.toTypedArray())
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val alarmManager = getSystemService(android.app.AlarmManager::class.java)
            if (!alarmManager.canScheduleExactAlarms()) {
                try {
                    startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM))
                } catch (e: Exception) {
                    // Some devices don't expose this screen – the permissions tab has a manual entry.
                }
            }
        }
    }

    /**
     * One-time automatic request to ignore battery optimizations.
     * Without this, OEM battery managers (Xiaomi, Samsung, Huawei, ...) may kill
     * the alarm service before it can ring. Only asks once per install.
     */
    private fun requestBatteryOptimizationExemptionOnce() {
        val sysPrefs = getSharedPreferences("qr_wecker_sys", Context.MODE_PRIVATE)
        if (sysPrefs.getBoolean("battery_prompt_asked", false)) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return

        val powerManager = getSystemService(PowerManager::class.java)
        if (powerManager.isIgnoringBatteryOptimizations(packageName)) {
            sysPrefs.edit().putBoolean("battery_prompt_asked", true).apply()
            return
        }

        sysPrefs.edit().putBoolean("battery_prompt_asked", true).apply()
        try {
            startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.fromParts("package", packageName, null)
                }
            )
        } catch (e: Exception) {
            // Not critical – the permissions tab offers a manual route.
        }
    }

    override fun onResume() {
        super.onResume()
        // Self-healing: if the OS dropped our scheduled alarm (reboot, aggressive
        // battery manager, ...), re-arm it as soon as the user opens the app.
        AlarmManagerHelper.healAlarm(this)
    }
}

// ─── Root with Bottom Navigation ──────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(prefs: PreferencesManager, onRequestPermission: (String) -> Unit) {
    var selectedTab by remember { mutableStateOf(0) }

    Scaffold(
        bottomBar = {
            NavigationBar(
                containerColor = Color(0xFF0F172A),
                tonalElevation = 0.dp
            ) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = {
                        Icon(Icons.Default.Alarm, contentDescription = "Wecker")
                    },
                    label = { Text("Wecker") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Color(0xFF38BDF8),
                        selectedTextColor = Color(0xFF38BDF8),
                        unselectedIconColor = Color(0xFF64748B),
                        unselectedTextColor = Color(0xFF64748B),
                        indicatorColor = Color(0xFF1E293B)
                    )
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = {
                        Icon(Icons.Default.Shield, contentDescription = "Berechtigungen")
                    },
                    label = { Text("Berechtigungen") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Color(0xFF38BDF8),
                        selectedTextColor = Color(0xFF38BDF8),
                        unselectedIconColor = Color(0xFF64748B),
                        unselectedTextColor = Color(0xFF64748B),
                        indicatorColor = Color(0xFF1E293B)
                    )
                )
            }
        },
        containerColor = Color(0xFF0F172A)
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (selectedTab) {
                0 -> MainScreen(prefs = prefs)
                1 -> PermissionsScreen(onRequestPermission = onRequestPermission)
            }
        }
    }
}

// ─── Permissions Screen ────────────────────────────────────────────────────────

data class PermissionItem(
    val title: String,
    val description: String,
    val icon: ImageVector,
    val iconColor: Color,
    val isGranted: (Context) -> Boolean,
    val openSettings: (Context) -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionsScreen(onRequestPermission: (String) -> Unit) {
    val context = LocalContext.current

    // Force recompose when screen regains focus via lifecycle
    var refreshKey by remember { mutableStateOf(0) }

    val permissionItems = remember(refreshKey) {
        buildList {

            // Camera
            add(PermissionItem(
                title = "Kamera",
                description = "Wird benötigt, um den QR-Code zum Deaktivieren des Weckers zu scannen.",
                icon = Icons.Default.CameraAlt,
                iconColor = Color(0xFF38BDF8),
                isGranted = { ctx ->
                    ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                },
                openSettings = { ctx ->
                    ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", ctx.packageName, null)
                    })
                }
            ))

            // Notifications
            add(PermissionItem(
                title = "Benachrichtigungen",
                description = "Erlaubt der App, die Wecker-Benachrichtigung auf dem Sperrbildschirm anzuzeigen.",
                icon = Icons.Default.Notifications,
                iconColor = Color(0xFFFBBF24),
                isGranted = { ctx ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                    } else {
                        true
                    }
                },
                openSettings = { ctx ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                            putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                        })
                    } else {
                        ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", ctx.packageName, null)
                        })
                    }
                }
            ))

            // Exact Alarm
            add(PermissionItem(
                title = "Exakte Weckzeit",
                description = "Erlaubt das genaue Planen von Alarmen, sodass der Wecker pünktlich klingelt.",
                icon = Icons.Default.Schedule,
                iconColor = Color(0xFF22C55E),
                isGranted = { ctx ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val am = ctx.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
                        am.canScheduleExactAlarms()
                    } else {
                        true
                    }
                },
                openSettings = { ctx ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        ctx.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                            data = Uri.fromParts("package", ctx.packageName, null)
                        })
                    }
                }
            ))

            // Battery optimization
            add(PermissionItem(
                title = "Akkuoptimierung deaktivieren",
                description = "Verhindert, dass Android den Wecker im Hintergrund abbricht. WICHTIG für zuverlässiges Klingeln!",
                icon = Icons.Default.BatteryFull,
                iconColor = Color(0xFFF43F5E),
                isGranted = { ctx ->
                    val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
                    pm.isIgnoringBatteryOptimizations(ctx.packageName)
                },
                openSettings = { ctx ->
                    ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                        data = Uri.fromParts("package", ctx.packageName, null)
                    })
                }
            ))

            // Full Screen Intent
            add(PermissionItem(
                title = "Vollbild-Benachrichtigungen",
                description = "Erlaubt dem Wecker, sich über den Sperrbildschirm zu öffnen, damit der QR-Code-Scanner erscheint.",
                icon = Icons.Default.Fullscreen,
                iconColor = Color(0xFFA855F7),
                isGranted = { ctx ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
                        nm.canUseFullScreenIntent()
                    } else {
                        true
                    }
                },
                openSettings = { ctx ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        ctx.startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                            data = Uri.fromParts("package", ctx.packageName, null)
                        })
                    } else {
                        ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", ctx.packageName, null)
                        })
                    }
                }
            ))

            // Autostart / Background Activity (opens general app settings as best fallback)
            add(PermissionItem(
                title = "Hintergrund-Aktivität / Autostart",
                description = "Bei Xiaomi, Samsung, Huawei & Co. muss der Autostart manuell erlaubt werden, damit der Wecker startet.",
                icon = Icons.Default.AutoMode,
                iconColor = Color(0xFFFF6B35),
                isGranted = { _ -> false }, // Always show as action needed (can't reliably detect)
                openSettings = { ctx ->
                    ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", ctx.packageName, null)
                    })
                }
            ))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F172A))
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        Column(modifier = Modifier.padding(bottom = 4.dp)) {
            Text(
                text = "Berechtigungen",
                color = Color.White,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Alle Berechtigungen werden für zuverlässiges Wecken benötigt.",
                color = Color(0xFF94A3B8),
                fontSize = 14.sp
            )
        }

        // Permission Items
        permissionItems.forEach { item ->
            val granted = item.isGranted(context)

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = Color(0xFF1E293B)
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Surface(
                            color = item.iconColor.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.size(46.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = null,
                                    tint = item.iconColor,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(14.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 16.sp
                            )
                        }

                        // Status Badge
                        Surface(
                            color = if (granted) Color(0xFF22C55E).copy(alpha = 0.15f) else Color(0xFFEF4444).copy(alpha = 0.15f),
                            shape = CircleShape
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.Cancel,
                                    contentDescription = null,
                                    tint = if (granted) Color(0xFF22C55E) else Color(0xFFEF4444),
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (granted) "Erteilt" else "Fehlt",
                                    color = if (granted) Color(0xFF22C55E) else Color(0xFFEF4444),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = item.description,
                        color = Color(0xFF94A3B8),
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Button(
                        onClick = {
                            item.openSettings(context)
                            refreshKey++
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (granted) Color(0xFF1E3A2F) else item.iconColor.copy(alpha = 0.9f)
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (granted) "Einstellungen öffnen" else "Berechtigung erteilen",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Tip Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = Color(0xFF38BDF8),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Tipp: Bei Xiaomi (MIUI), Samsung (OneUI) und Huawei muss der Autostart zusätzlich in den Hersteller-Einstellungen manuell aktiviert werden.",
                    color = Color(0xFF94A3B8),
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

// ─── Main Screen (Wecker Tab) ──────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(prefs: PreferencesManager) {
    val context = LocalContext.current
    var dayAlarms by remember { mutableStateOf(prefs.getAllDayAlarms()) }
    var targetQr by remember { mutableStateOf(prefs.targetQrCode) }

    var volumePercent by remember { mutableStateOf(prefs.audioVolumePercent) }
    var pitch by remember { mutableStateOf(prefs.audioPitch) }
    var speed by remember { mutableStateOf(prefs.audioSpeed) }
    var randomizerEnabled by remember { mutableStateOf(prefs.audioRandomizerEnabled) }
    var isPreviewPlaying by remember { mutableStateOf(false) }
    var previewPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            previewPlayer?.stop()
            previewPlayer?.release()
        }
    }

    fun playAudioPreview() {
        try {
            previewPlayer?.stop()
            previewPlayer?.release()
            val rawUri = Uri.parse("android.resource://${context.packageName}/${R.raw.woeoeoeoe_woeoeoeoeoe_woeoeoeoe}")
            val volFloat = (volumePercent / 100f).coerceIn(0.5f, 1.0f)
            val mp = MediaPlayer().apply {
                setDataSource(context, rawUri)
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    playbackParams = PlaybackParams().apply {
                        this.pitch = pitch
                        this.speed = speed
                    }
                }
                setVolume(volFloat, volFloat)
                setOnCompletionListener { isPreviewPlaying = false }
                prepare()
                start()
            }
            previewPlayer = mp
            isPreviewPlaying = true
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(context, "Fehler beim Abspielen der Hörprobe", Toast.LENGTH_SHORT).show()
        }
    }

    fun stopAudioPreview() {
        try { previewPlayer?.stop(); previewPlayer?.release(); previewPlayer = null } catch (e: Exception) { e.printStackTrace() }
        isPreviewPlaying = false
    }

    var showScanKeyDialog by remember { mutableStateOf(false) }
    var showQrViewDialog by remember { mutableStateOf(false) }
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var editingDayId by remember { mutableStateOf<Int?>(null) }

    fun refreshAlarms() {
        dayAlarms = prefs.getAllDayAlarms()
        AlarmManagerHelper.scheduleNextAlarm(context)
    }

    val nextAlarmCal = remember(dayAlarms) { AlarmManagerHelper.getNextAlarmTime(prefs) }

    editingDayId?.let { dayId ->
        TimePickerDialog(
            context,
            { _, h, m ->
                prefs.setDayHour(dayId, h)
                prefs.setDayMinute(dayId, m)
                editingDayId = null
                refreshAlarms()
                Toast.makeText(context, "Weckzeit gespeichert", Toast.LENGTH_SHORT).show()
            },
            prefs.getDayHour(dayId),
            prefs.getDayMinute(dayId),
            true
        ).apply {
            setOnCancelListener { editingDayId = null }
            show()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F172A))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 20.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // App Title
        Text(
            text = "QR Wecker",
            color = Color.White,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 4.dp)
        )

        // Next Alarm Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.linearGradient(colors = listOf(Color(0xFF1E293B), Color(0xFF0F172A))))
                    .padding(20.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        color = if (nextAlarmCal != null) Color(0xFF22C55E).copy(alpha = 0.2f) else Color(0xFF64748B).copy(alpha = 0.2f),
                        shape = CircleShape
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (nextAlarmCal != null) Color(0xFF22C55E) else Color(0xFF64748B))
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (nextAlarmCal != null) "NÄCHSTER WECKER GESTELLT" else "KEIN WECKER AKTIV",
                                color = if (nextAlarmCal != null) Color(0xFF22C55E) else Color(0xFF94A3B8),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    if (nextAlarmCal != null) {
                        val dayFormatted = when (nextAlarmCal.get(Calendar.DAY_OF_WEEK)) {
                            Calendar.MONDAY -> "Montag"; Calendar.TUESDAY -> "Dienstag"
                            Calendar.WEDNESDAY -> "Mittwoch"; Calendar.THURSDAY -> "Donnerstag"
                            Calendar.FRIDAY -> "Freitag"; Calendar.SATURDAY -> "Samstag"
                            Calendar.SUNDAY -> "Sonntag"; else -> ""
                        }
                        Text(
                            text = "$dayFormatted, ${String.format(Locale.getDefault(), "%02d:%02d", nextAlarmCal.get(Calendar.HOUR_OF_DAY), nextAlarmCal.get(Calendar.MINUTE))}",
                            fontSize = 36.sp, fontWeight = FontWeight.Bold, color = Color.White
                        )
                    } else {
                        Text(text = "--:--", fontSize = 36.sp, fontWeight = FontWeight.Bold, color = Color(0xFF64748B))
                    }
                }
            }
        }

        // Audio Customization Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B))
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.GraphicEq, contentDescription = null, tint = Color(0xFFF43F5E), modifier = Modifier.size(28.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text("Audio Anpassung", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("Lautstärke, Tonhöhe & Tempo", color = Color(0xFF94A3B8), fontSize = 13.sp)
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))

                // Volume
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = Color(0xFF38BDF8), modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Lautstärke", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                    Text("$volumePercent%", color = Color(0xFF38BDF8), fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = volumePercent.toFloat(), onValueChange = { volumePercent = it.toInt(); prefs.audioVolumePercent = volumePercent },
                    valueRange = 50f..100f,
                    colors = SliderDefaults.colors(thumbColor = Color(0xFF38BDF8), activeTrackColor = Color(0xFF0284C7))
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Pitch
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Tune, contentDescription = null, tint = Color(0xFFA855F7), modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Tonhöhe (Pitch)", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                    Text(String.format(Locale.getDefault(), "%.2fx", pitch), color = Color(0xFFA855F7), fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = pitch, onValueChange = { pitch = (Math.round(it * 20) / 20f); prefs.audioPitch = pitch },
                    valueRange = 0.5f..2.0f,
                    colors = SliderDefaults.colors(thumbColor = Color(0xFFA855F7), activeTrackColor = Color(0xFF9333EA))
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Speed
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Speed, contentDescription = null, tint = Color(0xFF22C55E), modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Geschwindigkeit", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                    Text(String.format(Locale.getDefault(), "%.2fx", speed), color = Color(0xFF22C55E), fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = speed, onValueChange = { speed = (Math.round(it * 20) / 20f); prefs.audioSpeed = speed },
                    valueRange = 0.5f..2.0f,
                    colors = SliderDefaults.colors(thumbColor = Color(0xFF22C55E), activeTrackColor = Color(0xFF16A34A))
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Pitch/Speed Randomizer toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Shuffle, contentDescription = null, tint = Color(0xFFF472B6), modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text("Pitch-Randomizer", color = Color.White, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Ändert bei jedem Klingeln Tonhöhe & Tempo zufällig – du gewöhnst dich nicht an einen konstanten Ton.",
                                color = Color(0xFF94A3B8),
                                fontSize = 12.sp
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = randomizerEnabled,
                        onCheckedChange = { randomizerEnabled = it; prefs.audioRandomizerEnabled = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Color(0xFFF472B6))
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = { if (isPreviewPlaying) stopAudioPreview() else playAudioPreview() },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = if (isPreviewPlaying) Color(0xFFDC2626) else Color(0xFFF43F5E))
                ) {
                    Icon(imageVector = if (isPreviewPlaying) Icons.Default.Stop else Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isPreviewPlaying) "Hörprobe stoppen" else "Sound Probe hören", fontWeight = FontWeight.Bold)
                }
            }
        }

        // Per-Day Alarms
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Weckzeiten für jeden Tag", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp))
            dayAlarms.forEach { dayAlarm ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = if (dayAlarm.isEnabled) Color(0xFF1E293B) else Color(0xFF162032))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                color = if (dayAlarm.isEnabled) Color(0xFF0284C7).copy(alpha = 0.25f) else Color(0xFF334155),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.size(42.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(dayAlarm.shortName, color = if (dayAlarm.isEnabled) Color(0xFF38BDF8) else Color(0xFF94A3B8), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                }
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(dayAlarm.dayName, color = if (dayAlarm.isEnabled) Color.White else Color(0xFF64748B), fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                Text(
                                    String.format(Locale.getDefault(), "%02d:%02d Uhr", dayAlarm.hour, dayAlarm.minute),
                                    color = if (dayAlarm.isEnabled) Color(0xFF38BDF8) else Color(0xFF64748B),
                                    fontWeight = FontWeight.Bold, fontSize = 20.sp
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { editingDayId = dayAlarm.dayId }) {
                                Icon(Icons.Default.Edit, contentDescription = "Zeit ändern", tint = Color(0xFF94A3B8))
                            }
                            Switch(
                                checked = dayAlarm.isEnabled,
                                onCheckedChange = { enabled -> prefs.setDayEnabled(dayAlarm.dayId, enabled); refreshAlarms() },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Color(0xFF22C55E))
                            )
                        }
                    }
                }
            }
        }

        // QR Key Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B))
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = Color(0xFF38BDF8), modifier = Modifier.size(28.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text("QR-Code Schlüssel", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("Zum Stoppen des Weckers erforderlich", color = Color(0xFF94A3B8), fontSize = 13.sp)
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Surface(color = Color(0xFF0F172A), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(targetQr, color = Color(0xFF38BDF8), fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(12.dp), textAlign = TextAlign.Center)
                }
                Spacer(modifier = Modifier.height(16.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { showScanKeyDialog = true },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Code Scannen", fontSize = 13.sp)
                    }
                    OutlinedButton(
                        onClick = { qrBitmap = QrCodeGenerator.generateQrCodeBitmap(targetQr); showQrViewDialog = true },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                    ) {
                        Icon(Icons.Default.QrCode, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Anzeigen", fontSize = 13.sp)
                    }
                }
            }
        }

        // Test Alarm
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B))
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Funktionstest", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(4.dp))
                Text("Teste den Wecker-Sound und die Kamera jetzt sofort", color = Color(0xFF94A3B8), fontSize = 13.sp, textAlign = TextAlign.Center)
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = { AlarmManagerHelper.triggerTestAlarm(context) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                ) {
                    Icon(Icons.Default.NotificationsActive, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Wecker jetzt testen", fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    // Scan QR Dialog
    if (showScanKeyDialog) {
        Dialog(onDismissRequest = { showScanKeyDialog = false }) {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                modifier = Modifier.fillMaxWidth().height(450.dp)
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Neuen QR-Schlüssel scannen", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Halte die Kamera auf einen beliebigen QR-Code", color = Color(0xFF94A3B8), fontSize = 13.sp, textAlign = TextAlign.Center)
                    Spacer(modifier = Modifier.height(16.dp))
                    Box(modifier = Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp))) {
                        QrCodeScannerView(
                            modifier = Modifier.fillMaxSize(),
                            onQrCodeScanned = { scannedCode ->
                                prefs.targetQrCode = scannedCode
                                targetQr = scannedCode
                                showScanKeyDialog = false
                                Toast.makeText(context, "Neuer QR-Schlüssel gespeichert!", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    TextButton(onClick = { showScanKeyDialog = false }) { Text("Abbrechen", color = Color(0xFFF87171)) }
                }
            }
        }
    }

    // Show QR Dialog
    if (showQrViewDialog) {
        Dialog(onDismissRequest = { showQrViewDialog = false }) {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                modifier = Modifier.fillMaxWidth().padding(16.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Dein Wecker QR-Code", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Drucke diesen Code aus oder platziere ihn im Bad / an der Kaffeemaschine.", color = Color(0xFF94A3B8), fontSize = 13.sp, textAlign = TextAlign.Center)
                    Spacer(modifier = Modifier.height(20.dp))
                    qrBitmap?.let { bitmap ->
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "QR Code Schlüssel",
                            modifier = Modifier.size(220.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(12.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(20.dp))
                    Button(
                        onClick = { showQrViewDialog = false },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
                    ) { Text("Schließen") }
                }
            }
        }
    }
}
