package com.streamcloud.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.streamcloud.app.data.nuvio.NuvioAccountService
import com.streamcloud.app.data.nuvio.NuvioDeviceLoginSession
import com.streamcloud.app.data.nuvio.NuvioSession

@Composable
internal fun NuvioQrSignInPanel(
    onAuthenticated: (NuvioSession) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val service = remember(context) { NuvioAccountService.get(context) }
    val latestOnAuthenticated by rememberUpdatedState(onAuthenticated)
    var attempt by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<NuvioQrSignInState>(NuvioQrSignInState.Starting) }
    var linkOpenFailed by remember { mutableStateOf(false) }

    LaunchedEffect(attempt) {
        state = NuvioQrSignInState.Starting
        linkOpenFailed = false
        val deviceSession = service.startDeviceLoginSession("StreamCloud Android TV")
            .getOrElse { error ->
                state = NuvioQrSignInState.Failed(
                    error.message ?: "Could not start Nuvio sign-in.",
                )
                return@LaunchedEffect
            }
        state = NuvioQrSignInState.Waiting(deviceSession)
        service.finishDeviceLoginSession(deviceSession).fold(
            onSuccess = { latestOnAuthenticated(it) },
            onFailure = { error ->
                state = NuvioQrSignInState.Failed(
                    error.message ?: "Nuvio sign-in failed. Try again.",
                )
            },
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when (val current = state) {
            NuvioQrSignInState.Starting -> {
                CircularProgressIndicator()
                Text(
                    "Preparing a secure Nuvio sign-in link…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }

            is NuvioQrSignInState.Waiting -> {
                val qrBitmap = remember(current.session.verificationUriComplete) {
                    createNuvioQrBitmap(current.session.verificationUriComplete)
                }
                if (qrBitmap != null) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = "Nuvio sign-in QR code",
                        modifier = Modifier
                            .size(216.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White)
                            .padding(8.dp),
                    )
                } else {
                    Text(
                        "QR could not be displayed. Use the sign-in code below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                }
                Text(
                    "Scan with your phone and approve the Nuvio sign-in. This TV will connect automatically.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Text(
                    "Or visit ${current.session.verificationUrl} and enter ${formatNuvioUserCode(current.session.userCode)}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Button(
                    onClick = {
                        linkOpenFailed = runCatching {
                            uriHandler.openUri(current.session.verificationUrl)
                        }.isFailure
                    },
                ) {
                    Text("Open sign-in link")
                }
                if (linkOpenFailed) {
                    Text(
                        "Could not open the link on this device. Scan the QR code instead.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                }
                Text(
                    "Waiting for phone approval…",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                )
            }

            is NuvioQrSignInState.Failed -> {
                Text(
                    current.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
                Button(onClick = { attempt += 1 }) {
                    Text("Try again")
                }
            }
        }
        Spacer(Modifier.height(2.dp))
    }
}

private sealed interface NuvioQrSignInState {
    data object Starting : NuvioQrSignInState
    data class Waiting(
        val session: NuvioDeviceLoginSession,
    ) : NuvioQrSignInState
    data class Failed(val message: String) : NuvioQrSignInState
}

private fun createNuvioQrBitmap(value: String): Bitmap? = runCatching {
    val matrix = QRCodeWriter().encode(
        value,
        BarcodeFormat.QR_CODE,
        512,
        512,
        mapOf(EncodeHintType.MARGIN to 1),
    )
    Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888).apply {
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                setPixel(
                    x,
                    y,
                    if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE,
                )
            }
        }
    }
}.getOrNull()

private fun formatNuvioUserCode(value: String): String {
    val normalized = value.uppercase().filter { it.isLetterOrDigit() }.take(6)
    return if (normalized.length <= 3) normalized else "${normalized.take(3)}-${normalized.drop(3)}"
}
