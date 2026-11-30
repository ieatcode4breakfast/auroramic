package com.auroramic.android

import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

private val Bg = Color(0xFF0B0C10)
private val CardBg = Color(0xFF14141A)
private val CardBorder = Color(0xFF2D2D35)
private val TextPrimary = Color(0xFFE6E8F0)
private val TextMuted = Color(0xFF9AA0B4)
private val AccentCyan = Color(0xFF00E5FF)
private val AccentBlue = Color(0xFF38A8FF)
private val SendBlue = Color(0xFF0084FF)
private val SuccessGreen = Color(0xFF2ED573)
private val ErrorRed = Color(0xFFFF4757)
private val Amber = Color(0xFFFFA502)
private val PendingDot = Color(0xFF3A3A44)
private val FieldBg = Color(0xFF101218)

private const val GROQ_SIGNUP_URL = "https://console.groq.com/keys"

@Composable
fun AuroraMicTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = AccentBlue,
            onPrimary = Color.White,
            secondary = AccentCyan,
            onSecondary = Color(0xFF04121F),
            background = Bg,
            onBackground = TextPrimary,
            surface = CardBg,
            onSurface = TextPrimary,
            surfaceVariant = Color(0xFF1A1A22),
            onSurfaceVariant = TextMuted,
            error = ErrorRed,
        ),
        content = content,
    )
}

@Composable
fun SetupScreen(refreshKey: Int) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }

    var savedKey by remember(refreshKey) { mutableStateOf(Prefs.apiKey(context)) }
    var micGranted by remember(refreshKey) {
        mutableStateOf(checkPermission(context, Manifest.permission.RECORD_AUDIO))
    }
    var notificationsGranted by remember(refreshKey) {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                checkPermission(context, Manifest.permission.POST_NOTIFICATIONS),
        )
    }
    var rawKey by remember { mutableStateOf("") }
    var revealed by remember { mutableStateOf(false) }
    var keyError by remember { mutableStateOf<String?>(null) }

    val accessibilityEnabled = remember(refreshKey) { isAccessibilityEnabled(context) }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        micGranted = granted
        Prefs.setMicRequested(context)
    }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> notificationsGranted = granted }

    val saveKey: () -> Unit = {
        when (val result = ApiKeyRules.validate(rawKey)) {
            is ApiKeyRules.Result.Valid -> {
                Prefs.saveApiKey(context, result.key)
                savedKey = result.key
                rawKey = ""
                keyError = null
            }
            ApiKeyRules.Result.Empty -> keyError = "API key cannot be empty"
            ApiKeyRules.Result.Multiline -> keyError = "API key must be a single line"
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Bg) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(top = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Header()

            StepCard(1, "Groq API key", savedKey != null) {
                OutlinedTextField(
                    value = rawKey,
                    onValueChange = {
                        rawKey = it
                        keyError = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Groq API key") },
                    placeholder = { Text("gsk_…", color = TextMuted) },
                    singleLine = true,
                    visualTransformation = if (revealed) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    colors = auroraFieldColors(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = saveKey,
                        enabled = rawKey.isNotBlank(),
                        colors = primaryButtonColors(),
                    ) {
                        Text(if (savedKey == null) "Save" else "Update")
                    }
                    Spacer(Modifier.width(4.dp))
                    TextButton(onClick = { revealed = !revealed }) {
                        Text(if (revealed) "Hide" else "Show", color = AccentBlue)
                    }
                }
                keyError?.let { Text(it, color = ErrorRed, fontSize = 13.sp) }
                savedKey?.let {
                    Text("Key saved ••••${it.takeLast(4)}", color = SuccessGreen, fontSize = 13.sp)
                }
                TextButton(onClick = { openUrl(context, GROQ_SIGNUP_URL) }) {
                    Text("Sign up for a free Groq API key", color = AccentBlue, fontSize = 13.sp)
                }
            }

            StepCard(2, "Microphone access", micGranted) {
                StatusLine(
                    text = if (micGranted) "Granted" else "Required to record",
                    done = micGranted,
                )
                if (!micGranted) {
                    val permanentlyDenied = activity != null &&
                        Prefs.micRequested(context) &&
                        !ActivityCompat.shouldShowRequestPermissionRationale(
                            activity,
                            Manifest.permission.RECORD_AUDIO,
                        )
                    Button(
                        onClick = {
                            if (permanentlyDenied) {
                                openAppSettings(context)
                            } else {
                                Prefs.setMicRequested(context)
                                micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        colors = primaryButtonColors(),
                    ) {
                        Text(
                            if (permanentlyDenied) {
                                "Open app settings"
                            } else {
                                "Grant microphone access"
                            },
                        )
                    }
                    Text(
                        "Audio is captured in memory only while you dictate, then sent to Groq.",
                        color = TextMuted,
                        fontSize = 12.sp,
                    )
                }
            }

            StepCard(3, "Notifications", notificationsGranted) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    StatusLine(text = "No permission needed on this version", done = true)
                } else if (notificationsGranted) {
                    StatusLine(text = "Allowed", done = true)
                } else {
                    StatusLine(text = "Optional — shows the recording notification", done = false)
                    Button(
                        onClick = {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        },
                        colors = primaryButtonColors(),
                    ) {
                        Text("Allow notifications")
                    }
                }
            }

            StepCard(4, "Accessibility service", accessibilityEnabled) {
                StatusLine(
                    text = if (accessibilityEnabled) "Enabled" else "Not enabled",
                    done = accessibilityEnabled,
                )
                Button(
                    onClick = { openAccessibilitySettings(context) },
                    colors = primaryButtonColors(),
                ) {
                    Text(if (accessibilityEnabled) "Accessibility settings" else "Enable AuroraMic")
                }
                Text(
                    "On Android 13+, if the toggle is greyed out: App info → ⋮ → " +
                        "Allow restricted settings, then try again.",
                    color = Amber,
                    fontSize = 12.sp,
                )
            }

            StepCard(5, "Try it", false) {
                var testText by remember { mutableStateOf("") }
                var lastSent by remember { mutableStateOf("") }
                OutlinedTextField(
                    value = testText,
                    onValueChange = { testText = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 96.dp),
                    placeholder = {
                        Text(
                            "Focus this field, then tap the floating mic and speak.",
                            color = TextMuted,
                        )
                    },
                    minLines = 3,
                    // Behaves like a chat box so the pill's Send tab can be tried here too.
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (testText.isNotBlank()) {
                                lastSent = testText.trim()
                                testText = ""
                            }
                        },
                    ),
                    colors = auroraFieldColors(),
                )
                if (lastSent.isNotEmpty()) {
                    Text("Sent: $lastSent", color = SuccessGreen, fontSize = 13.sp)
                }
                Text(
                    "The pill appears only while a text field is focused and types " +
                        "straight into it at the cursor.",
                    color = TextMuted,
                    fontSize = 12.sp,
                )
            }

            Text(
                "Long-press the floating pill to come back to this screen.",
                color = TextMuted,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun Header() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(
            painter = painterResource(R.drawable.auroramic_logo),
            contentDescription = null,
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(14.dp)),
        )
        Spacer(Modifier.width(14.dp))
        Column {
            Text("AuroraMic", color = TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text(
                "Floating voice-to-text for any app, powered by Groq Whisper.",
                color = TextMuted,
                fontSize = 13.sp,
            )
        }
    }
}

@Composable
private fun StepCard(
    number: Int,
    title: String,
    done: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CardBg)
            .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(if (done) SuccessGreen else PendingDot),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                "$number. $title",
                color = TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        content()
    }
}

@Composable
private fun StatusLine(text: String, done: Boolean) {
    Text(text, color = if (done) SuccessGreen else TextMuted, fontSize = 13.sp)
}

@Composable
private fun auroraFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    focusedContainerColor = FieldBg,
    unfocusedContainerColor = FieldBg,
    cursorColor = AccentBlue,
    focusedBorderColor = AccentBlue,
    unfocusedBorderColor = CardBorder,
    focusedLabelColor = AccentBlue,
    unfocusedLabelColor = TextMuted,
)

@Composable
private fun primaryButtonColors() = ButtonDefaults.buttonColors(
    containerColor = SendBlue,
    contentColor = Color.White,
    disabledContainerColor = Color(0xFF232330),
    disabledContentColor = TextMuted,
)

private fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

private fun checkPermission(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

private fun isAccessibilityEnabled(context: Context): Boolean {
    val component = ComponentName(context, AuroraAccessibilityService::class.java)
    val enabled = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
    ) ?: return false
    return enabled.split(':').any { entry ->
        entry.equals(component.flattenToString(), ignoreCase = true) ||
            entry.equals(component.flattenToShortString(), ignoreCase = true)
    }
}

private fun openAppSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

private fun openAccessibilitySettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

private fun openUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
