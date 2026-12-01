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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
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
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
fun AuroraWhisperTheme(content: @Composable () -> Unit) {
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

    var appEnabled by remember(refreshKey) { mutableStateOf(Prefs.isEnabled(context)) }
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
    var verifyingKey by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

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
        if (!verifyingKey) {
            when (val result = ApiKeyRules.validate(rawKey)) {
                is ApiKeyRules.Result.Valid -> {
                    verifyingKey = true
                    keyError = null
                    coroutineScope.launch {
                        try {
                            val check = withContext(Dispatchers.IO) {
                                Transcriber().verifyApiKey(result.key)
                            }
                            when (check) {
                                ApiKeyVerification.Valid -> {
                                    Prefs.saveApiKey(context, result.key)
                                    savedKey = result.key
                                    rawKey = ""
                                    keyError = null
                                }
                                is ApiKeyVerification.Failed -> {
                                    keyError = check.message
                                }
                            }
                        } finally {
                            verifyingKey = false
                        }
                    }
                }
                ApiKeyRules.Result.Empty -> keyError = "Paste your API key first"
                ApiKeyRules.Result.Multiline -> keyError = "Your API key should be on a single line"
                ApiKeyRules.Result.InvalidChars -> keyError = "That API key has spaces or invalid characters — check and try again"
            }
        }
    }

    val scrollState = rememberScrollState()
    var tryItFocused by remember { mutableStateOf(false) }
    val imeBottomPx = WindowInsets.ime.getBottom(LocalDensity.current)

    LaunchedEffect(tryItFocused, imeBottomPx) {
        if (tryItFocused && imeBottomPx > 0) {
            scrollState.scrollTo(scrollState.maxValue)
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Bg) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp)
                .padding(top = 24.dp, bottom = 36.dp),
        ) {
            Header(
                enabled = appEnabled,
                onEnabledChange = { checked ->
                    appEnabled = checked
                    Prefs.setEnabled(context, checked)
                },
            )

            SetupSection(1, "Groq API key", savedKey != null) {
                OutlinedTextField(
                    value = rawKey,
                    onValueChange = {
                        rawKey = it
                        keyError = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Paste your API key") },
                    placeholder = { Text("gsk_…", color = TextMuted) },
                    singleLine = true,
                    visualTransformation = if (revealed) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { revealed = !revealed }) {
                            EyeIcon(revealed = revealed, tint = TextMuted)
                        }
                    },
                    colors = auroraFieldColors(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        keyError?.let { Text(it, color = ErrorRed, fontSize = 13.sp) }
                        savedKey?.let {
                            Text("Saved ••••${it.takeLast(4)}", color = SuccessGreen, fontSize = 13.sp)
                        }
                        Text(
                            "Get a free Groq API key",
                            color = AccentBlue,
                            fontSize = 13.sp,
                            modifier = Modifier.clickable { openUrl(context, GROQ_SIGNUP_URL) },
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Button(
                        onClick = saveKey,
                        enabled = rawKey.isNotBlank() && !verifyingKey,
                        colors = primaryButtonColors(),
                    ) {
                        Text(
                            when {
                                verifyingKey -> "Checking…"
                                savedKey == null -> "Save"
                                else -> "Update"
                            },
                        )
                    }
                }
            }

            SetupSection(2, "Microphone", micGranted) {
                StatusLine(
                    text = if (micGranted) "Allowed" else "Needed to hear your voice",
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
                                "Open settings"
                            } else {
                                "Allow microphone"
                            },
                        )
                    }
                    Text(
                        "Only listens while you're recording, then sends the clip to Groq to turn into text.",
                        color = TextMuted,
                        fontSize = 12.sp,
                    )
                }
            }

            SetupSection(3, "Notifications", notificationsGranted) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    StatusLine(text = "Ready to go", done = true)
                } else if (notificationsGranted) {
                    StatusLine(text = "Allowed", done = true)
                } else {
                    StatusLine(text = "Optional — shows a banner while recording", done = false)
                    Button(
                        onClick = {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        },
                        colors = primaryButtonColors(),
                    ) {
                        Text("Allow")
                    }
                }
            }

            SetupSection(4, "Typing access", accessibilityEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    StatusLine(
                        text = if (accessibilityEnabled) "On" else "Off",
                        done = accessibilityEnabled,
                    )
                    Button(
                        onClick = { openAccessibilitySettings(context) },
                        colors = primaryButtonColors(),
                    ) {
                        Text(if (accessibilityEnabled) "Open settings" else "Turn on")
                    }
                }
                Text(
                    "If the switch is greyed out, open App info → ⋮ → Allow restricted settings, " +
                        "then come back here.",
                    color = Amber,
                    fontSize = 12.sp,
                )
            }

            SetupSection(5, "Try it out", done = null) {
                var testText by remember { mutableStateOf("") }
                var lastSent by remember { mutableStateOf("") }
                OutlinedTextField(
                    value = testText,
                    onValueChange = { testText = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 96.dp)
                        .onFocusChanged { tryItFocused = it.isFocused },
                    placeholder = {
                        Text(
                            "Tap here, tap the floating mic, and start talking.",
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
                    "The floating mic shows up whenever you're typing and puts your words right " +
                        "where you left off. Hold the mic button anytime to open this screen.",
                    color = TextMuted,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun Header(
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(R.drawable.aurorawhisper_logo),
            contentDescription = null,
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(14.dp)),
        )
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                "AuroraWhisper",
                color = TextPrimary,
                fontSize = 23.sp,
                lineHeight = 25.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                if (enabled) {
                    "Voice typing in any app"
                } else {
                    "Paused — switch back on anytime"
                },
                color = if (enabled) TextMuted else Amber,
                fontSize = 12.sp,
                lineHeight = 15.sp,
            )
        }
        Spacer(Modifier.width(12.dp))
        CompactSwitch(
            checked = enabled,
            onCheckedChange = onEnabledChange,
        )
    }
}

@Composable
private fun CompactSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) AccentBlue else Color(0xFF262834),
        label = "switchTrack",
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) Color.White else TextMuted,
        label = "switchThumb",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 18.dp else 0.dp,
        label = "switchOffset",
    )
    Box(
        modifier = Modifier
            .size(width = 40.dp, height = 22.dp)
            .clip(CircleShape)
            .background(trackColor)
            .border(
                width = 1.dp,
                color = if (checked) AccentBlue else CardBorder,
                shape = CircleShape,
            )
            .toggleable(
                value = checked,
                role = Role.Switch,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onValueChange = onCheckedChange,
            )
            .padding(3.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(16.dp)
                .clip(CircleShape)
                .background(thumbColor),
        )
    }
}

@Composable
private fun EyeIcon(revealed: Boolean, tint: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(
            width = 1.7.dp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
        // Smooth rounded eye contour (cubic curves with gentle rounded ends, no sharp corners).
        val eye = Path().apply {
            moveTo(w * 0.10f, h * 0.50f)
            cubicTo(w * 0.16f, h * 0.25f, w * 0.34f, h * 0.18f, w * 0.50f, h * 0.18f)
            cubicTo(w * 0.66f, h * 0.18f, w * 0.84f, h * 0.25f, w * 0.90f, h * 0.50f)
            cubicTo(w * 0.84f, h * 0.75f, w * 0.66f, h * 0.82f, w * 0.50f, h * 0.82f)
            cubicTo(w * 0.34f, h * 0.82f, w * 0.16f, h * 0.75f, w * 0.10f, h * 0.50f)
            close()
        }
        drawPath(eye, color = tint, style = stroke)
        drawCircle(
            color = tint,
            radius = h * 0.135f,
            center = Offset(w * 0.5f, h * 0.5f),
            style = stroke,
        )
        if (revealed) {
            drawLine(
                color = tint,
                start = Offset(w * 0.18f, h * 0.82f),
                end = Offset(w * 0.82f, h * 0.18f),
                strokeWidth = 1.7.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun SetupSection(
    number: Int,
    title: String,
    done: Boolean?,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "$number. $title",
                color = TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (done != null) {
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (done) SuccessGreen else PendingDot),
                )
            }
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
