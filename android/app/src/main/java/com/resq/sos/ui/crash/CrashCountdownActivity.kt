package com.resq.sos.ui.crash

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.resq.sos.domain.crash.CrashMonitorService
import com.resq.sos.ui.theme.ResqPalette
import com.resq.sos.ui.theme.ResqTheme
import kotlinx.coroutines.delay

/**
 * Shows over the lock screen for the cancel window. The countdown itself lives in
 * [CrashMonitorService] so the alert still fires if this activity is never shown.
 */
class CrashCountdownActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }

        val impactG = intent.getDoubleExtra(EXTRA_IMPACT_G, 0.0)
        val confidence = intent.getDoubleExtra(EXTRA_CONFIDENCE, 0.0)

        setContent {
            ResqTheme {
                CountdownScreen(
                    impactG = impactG,
                    confidence = confidence,
                    onCancel = {
                        CrashMonitorService.cancelCountdown(this@CrashCountdownActivity)
                        finish()
                    },
                    onSendNow = {
                        CrashMonitorService.sendNow(this@CrashCountdownActivity)
                        finish()
                    },
                    onFinished = { finish() },
                )
            }
        }
    }

    companion object {
        const val EXTRA_IMPACT_G = "impact_g"
        const val EXTRA_CONFIDENCE = "confidence"
        const val EXTRA_SECONDS = "seconds"
    }
}

@Composable
private fun CountdownScreen(
    impactG: Double,
    confidence: Double,
    onCancel: () -> Unit,
    onSendNow: () -> Unit,
    onFinished: () -> Unit,
) {
    val remaining by CrashMonitorService.remainingSeconds.collectAsState()
    var sawCountdown by remember { mutableStateOf(false) }

    LaunchedEffect(remaining) {
        if (remaining > 0) sawCountdown = true
        if (sawCountdown && remaining == 0) {
            delay(1_500)
            onFinished()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF1A0708), Color(0xFF0B0F14)))),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                Icons.Filled.Warning,
                contentDescription = null,
                tint = ResqPalette.red,
                modifier = Modifier.size(56.dp),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                "Possible crash detected",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "%.1f g impact · %d%% confidence".format(impactG, (confidence * 100).toInt()),
                fontSize = 13.sp,
                color = ResqPalette.muted,
            )
            Spacer(Modifier.height(28.dp))

            Text(
                if (remaining > 0) "$remaining" else "Sending…",
                fontSize = 96.sp,
                fontWeight = FontWeight.Black,
                color = ResqPalette.red,
            )
            Text(
                if (remaining > 0) "SOS will be sent to responders, police and your guardians"
                else "Alert is being sent with your live location",
                fontSize = 13.sp,
                color = ResqPalette.muted,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(40.dp))

            Button(
                onClick = onCancel,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ResqPalette.green, contentColor = Color(0xFF06210F)),
            ) {
                Text("I'M OK — CANCEL", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }

            Spacer(Modifier.height(12.dp))

            OutlinedButton(
                onClick = onSendNow,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = ResqPalette.red),
            ) {
                Text("SEND SOS NOW", fontWeight = FontWeight.SemiBold)
            }

            Spacer(Modifier.height(20.dp))

            Text(
                "Screen broken or touch not working? Press the power button 3 times to cancel.",
                fontSize = 12.sp,
                color = ResqPalette.muted,
                textAlign = TextAlign.Center,
            )
        }
    }
}
