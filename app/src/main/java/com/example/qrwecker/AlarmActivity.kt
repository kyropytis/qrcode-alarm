package com.example.qrwecker

import android.Manifest
import android.app.KeyguardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.example.qrwecker.alarm.AlarmManagerHelper
import com.example.qrwecker.alarm.AlarmService
import com.example.qrwecker.data.PreferencesManager

import com.example.qrwecker.theme.QRWeckerTheme
import com.example.qrwecker.ui.QrCodeScannerView

class AlarmActivity : ComponentActivity() {

    private lateinit var prefs: PreferencesManager
    private val requestCameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
            // Camera permission result handled inside UI state
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        prefs = PreferencesManager(this)

        // Ensure activity turns screen on and shows above keyguard/lock screen
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            // Actively dismiss keyguard so QR scanner is reachable without swiping
            val keyguardManager = getSystemService(KeyguardManager::class.java)
            keyguardManager?.requestDismissKeyguard(this, null)
        }
        @Suppress("DEPRECATION")
        window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD or
                    WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
        )

        // Request camera permission if not granted
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }

        setContent {
            QRWeckerTheme {
                AlarmScreenContent(
                    targetQrCode = prefs.targetQrCode,
                    onAlarmDeactivated = {
                        stopAlarmService()
                        AlarmManagerHelper.scheduleNextAlarm(this)
                        finish()
                    }
                )
            }
        }


    }

    private fun stopAlarmService() {
        val stopServiceIntent = Intent(this, AlarmService::class.java).apply {
            action = AlarmService.ACTION_STOP_ALARM
        }
        // NOTE: deliberately NOT using startForegroundService here – if the service
        // is already gone, that would require startForeground() within 5s and can
        // crash. This activity is in the foreground, so plain startService is allowed.
        try {
            startService(stopServiceIntent)
        } catch (e: Exception) {
            // Service might already be gone – that's fine.
        }
        // Belt and braces: force-stop the service even if the STOP action got lost.
        try {
            stopService(stopServiceIntent)
        } catch (e: Exception) {
            // Ignore
        }
    }

    @Deprecated("Deprecated in Java", ReplaceWith("Don't allow back button to dismiss alarm without QR code"))
    override fun onBackPressed() {
        // Prevent closing alarm with back button without scanning QR code!
    }
}

@Composable
fun AlarmScreenContent(
    targetQrCode: String,
    onAlarmDeactivated: () -> Unit
) {
    val context = LocalContext.current
    var scannedResultState by remember { mutableStateOf<ScanState>(ScanState.Idle) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    // Emergency stop countdown: if the camera is broken or permission is denied,
    // the alarm would ring forever with no way to silence it. After a grace
    // period a manual stop option appears so the user is never locked in.
    var emergencyStopVisible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(EMERGENCY_STOP_AFTER_MS)
        emergencyStopVisible = true
    }

    fun processScannedQr(scannedCode: String) {
        if (scannedResultState is ScanState.Success) return

        if (scannedCode.trim() == targetQrCode.trim()) {
            scannedResultState = ScanState.Success
            mainHandler.postDelayed({
                onAlarmDeactivated()
            }, 1200)
        } else {
            scannedResultState = ScanState.WrongCode(scannedCode)
            mainHandler.postDelayed({
                if (scannedResultState is ScanState.WrongCode) {
                    scannedResultState = ScanState.Idle
                }
            }, 2500)
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF0F172A)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Camera scanner view
            QrCodeScannerView(
                modifier = Modifier.fillMaxSize(),
                onQrCodeScanned = { code ->
                    processScannedQr(code)
                }
            )

            // Dark overlay frame with scan area
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Header Banner
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xDD1E293B)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "🔔 WECKER KLINGELT!",
                            color = Color(0xFFF87171),
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Scanne den richtigen QR-Code zum Deaktivieren",
                            color = Color.White,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                // Target box overlay
                Box(
                    modifier = Modifier
                        .size(260.dp)
                        .border(
                            width = 4.dp,
                            color = when (scannedResultState) {
                                is ScanState.Success -> Color(0xFF22C55E)
                                is ScanState.WrongCode -> Color(0xFFEF4444)
                                else -> Color(0xFF38BDF8)
                            },
                            shape = RoundedCornerShape(24.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (scannedResultState is ScanState.Success) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Erfolg",
                            tint = Color(0xFF22C55E),
                            modifier = Modifier.size(96.dp)
                        )
                    }
                }

                // Emergency stop (only after grace period – keeps the QR challenge intact)
                if (emergencyStopVisible && scannedResultState !is ScanState.Success) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0x661E293B)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onAlarmDeactivated() }
                    ) {
                        Text(
                            text = "⚠️ Kamera geht nicht? Hier tippen zum manuellen Stoppen",
                            color = Color(0xFF94A3B8),
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp)
                        )
                    }
                }

                // Feedback Banner
                AnimatedVisibility(
                    visible = true,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = when (scannedResultState) {
                                is ScanState.Success -> Color(0xFF15803D)
                                is ScanState.WrongCode -> Color(0xFFB91C1C)
                                else -> Color(0xCC0F172A)
                            }
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            when (scannedResultState) {
                                is ScanState.Success -> {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = Color.White
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "RICHTIGER CODE! Wecker aus...",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp
                                    )
                                }
                                is ScanState.WrongCode -> {
                                    Icon(
                                        imageVector = Icons.Default.Warning,
                                        contentDescription = null,
                                        tint = Color.White
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "FALSCHER QR-CODE!",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp
                                    )
                                }
                                else -> {
                                    Text(
                                        text = "Kamera sucht nach QR-Code...",
                                        color = Color(0xFF94A3B8),
                                        fontSize = 14.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

sealed class ScanState {
    object Idle : ScanState()
    object Success : ScanState()
    data class WrongCode(val code: String) : ScanState()
}

/** Grace period before the manual "emergency stop" option becomes tappable. */
private const val EMERGENCY_STOP_AFTER_MS = 2 * 60 * 1000L // 2 minutes
