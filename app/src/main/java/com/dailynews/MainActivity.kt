package com.dailynews

import android.app.TimePickerDialog
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DayTextStyle
import java.util.Locale

// ---- palette (matches the HTML mockup) ----
private val WarmWhite = Color(0xFFFBF7EF)
private val Ink = Color(0xFF2B2622)
private val Muted = Color(0xFF9C9286)
private val Hairline = Color(0xFFEAE2D5)
private val Accent = Color(0xFFB08642)

// ---- bundled fonts: PT Serif + PT Sans (res/font, OFL licensed) ----
private val Serif = FontFamily(
    Font(R.font.pt_serif_regular, FontWeight.Normal),
    Font(R.font.pt_serif_bold, FontWeight.Bold),
)
private val Sans = FontFamily(
    Font(R.font.pt_sans_regular, FontWeight.Normal),
    Font(R.font.pt_sans_bold, FontWeight.Bold),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { App() }
    }
}

@Composable
fun App() {
    val scheme = lightColorScheme(
        primary = Accent,
        onPrimary = WarmWhite,
        background = WarmWhite,
        surface = WarmWhite,
        onBackground = Ink,
        onSurface = Ink,
        secondaryContainer = Color(0xFFEBDDC4),
        onSecondaryContainer = Ink,
    )
    MaterialTheme(colorScheme = scheme) {
        Surface(color = WarmWhite, modifier = Modifier.fillMaxSize()) {
            var showSettings by remember { mutableStateOf(false) }
            if (showSettings) SettingsScreen(onDone = { showSettings = false })
            else HomeScreen(onSettings = { showSettings = true })
        }
    }
}

@Composable
fun HomeScreen(onSettings: () -> Unit) {
    val context = LocalContext.current
    val headlines by context.headlinesFlow().collectAsState(initial = emptyList())
    val today = remember { LocalDate.now() }
    val day = remember { today.dayOfWeek.getDisplayName(DayTextStyle.FULL, Locale.getDefault()) }
    val fullDate = remember { today.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.getDefault())) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp),
    ) {
        // header: eyebrow title + settings gear (top right)
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 22.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "HEADLINES OF THE DAY",
                fontFamily = Sans,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                letterSpacing = 1.8.sp,
                color = Accent,
            )
            IconButton(onClick = onSettings) {
                Icon(painterResource(R.drawable.ic_settings), contentDescription = "Settings", tint = Ink)
            }
        }

        // masthead: the date as the serif hero
        Spacer(Modifier.height(12.dp))
        Text(day, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 32.sp, color = Ink)
        Text(fullDate, fontFamily = Serif, fontSize = 17.sp, color = Muted, modifier = Modifier.padding(top = 4.dp))

        Spacer(Modifier.height(22.dp))

        if (headlines.isEmpty()) {
            Text(
                "Your top 5 headlines will appear here after the next daily update. Add news links and your AI provider in Settings.",
                fontFamily = Serif, fontSize = 16.sp, lineHeight = 24.sp, color = Muted,
                modifier = Modifier.padding(top = 20.dp),
            )
        } else {
            headlines.forEachIndexed { i, text ->
                HorizontalDivider(color = Hairline)
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp)) {
                    Text(
                        "${i + 1}",
                        fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 18.sp,
                        color = Accent, modifier = Modifier.width(26.dp),
                    )
                    Text(text, fontFamily = Serif, fontSize = 16.sp, lineHeight = 24.sp, color = Ink)
                }
            }
            HorizontalDivider(color = Hairline)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun SettingsScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var linksText by remember { mutableStateOf("") }
    var provider by remember { mutableStateOf("claude") }
    var apiKey by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf(DEFAULT_PROMPT) }
    var hour by remember { mutableStateOf(7) }
    var minute by remember { mutableStateOf(0) }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        val s = context.loadSettings()
        linksText = s.links.joinToString("\n")
        provider = s.provider
        apiKey = s.apiKey
        model = s.model
        prompt = s.prompt
        hour = s.hour
        minute = s.minute
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 18.dp),
    ) {
        TextButton(onClick = onDone, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
            Text("‹ Back", fontFamily = Sans, fontWeight = FontWeight.Bold, color = Accent)
        }
        Text(
            "Settings", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 28.sp, color = Ink,
            modifier = Modifier.padding(top = 6.dp, bottom = 18.dp),
        )

        FieldLabel("News links (one per line)")
        Field(linksText, { linksText = it }, Modifier.heightIn(min = 110.dp), placeholder = "https://example.com/news")

        Spacer(Modifier.height(20.dp))
        FieldLabel("AI provider")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            ProviderChip("Claude", "claude", provider) { provider = it }
            ProviderChip("ChatGPT", "openai", provider) { provider = it }
            ProviderChip("Copilot", "copilot", provider) { provider = it }
        }

        Spacer(Modifier.height(20.dp))
        FieldLabel("API key")
        Field(apiKey, { apiKey = it }, singleLine = true, password = true)

        Spacer(Modifier.height(20.dp))
        FieldLabel("Model (optional)")
        Field(model, { model = it }, singleLine = true, placeholder = "default for provider")

        Spacer(Modifier.height(20.dp))
        FieldLabel("Update time")
        val timeText = String.format(Locale.getDefault(), "%02d:%02d", hour, minute)
        OutlinedButton(
            onClick = { TimePickerDialog(context, { _, h, m -> hour = h; minute = m }, hour, minute, true).show() },
            modifier = Modifier.padding(top = 8.dp),
        ) { Text(timeText, fontFamily = Sans, color = Ink) }

        Spacer(Modifier.height(20.dp))
        FieldLabel("Prompt")
        Field(prompt, { prompt = it }, Modifier.heightIn(min = 120.dp))
        Text(
            "Use {headlines} where the scraped headlines should be inserted.",
            fontFamily = Sans, fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 6.dp),
        )

        Spacer(Modifier.height(28.dp))
        Button(
            onClick = {
                scope.launch {
                    val links = linksText.lines().map { it.trim() }.filter { it.isNotEmpty() }
                    context.saveSettings(SettingsData(links, provider, apiKey, model, prompt, hour, minute))
                    scheduleDaily(context, hour, minute)
                    refreshNow(context)
                    onDone()
                }
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = WarmWhite),
        ) { Text("Save & update now", fontFamily = Sans, fontWeight = FontWeight.Bold) }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun FieldLabel(text: String) =
    Text(text, fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Ink)

@Composable
private fun Field(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    singleLine: Boolean = false,
    password: Boolean = false,
    placeholder: String = "",
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = singleLine,
        textStyle = TextStyle(fontFamily = Sans, color = Ink, fontSize = 14.sp),
        placeholder = if (placeholder.isEmpty()) null else {
            { Text(placeholder, fontFamily = Sans, color = Muted, fontSize = 14.sp) }
        },
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Accent,
            unfocusedBorderColor = Hairline,
            cursorColor = Accent,
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProviderChip(label: String, value: String, selected: String, onSelect: (String) -> Unit) {
    FilterChip(
        selected = selected == value,
        onClick = { onSelect(value) },
        label = { Text(label, fontFamily = Sans) },
    )
}
