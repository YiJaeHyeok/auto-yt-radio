package com.autoytradio.app.ui

import android.Manifest
import android.app.Activity
import android.app.SearchManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.speech.RecognizerIntent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.autoytradio.app.AutoYtRadioApp
import com.autoytradio.app.R
import com.autoytradio.app.RadioController
import com.autoytradio.app.domain.PlayHistoryItem
import com.autoytradio.app.domain.QuickPreset
import com.autoytradio.app.domain.RadioUiState
import com.autoytradio.app.domain.SearchMode
import com.autoytradio.app.domain.VideoCandidate
import com.autoytradio.app.ui.theme.AutoYtRadioTheme
import com.autoytradio.app.ui.theme.CockpitColors
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val controller = AutoYtRadioApp.controller(this)
        handleVoiceSearchIntent(intent, controller)
        setContent {
            AutoYtRadioTheme {
                AutoYtRadioScreen(controller = controller)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleVoiceSearchIntent(intent, AutoYtRadioApp.controller(this))
    }

    private fun handleVoiceSearchIntent(intent: Intent?, controller: RadioController) {
        if (intent?.action == MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) {
            val query = intent.getStringExtra(SearchManager.QUERY)?.trim().orEmpty()
            if (query.isNotBlank()) {
                controller.searchAndPlay(query, autoLaunch = true)
            } else {
                controller.playFavoriteChannel(controller.favorites.value.firstOrNull() ?: "안될과학")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoYtRadioScreen(controller: RadioController) {
    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current

    val uiState by controller.uiState.collectAsState()
    val favorites by controller.favorites.collectAsState()
    val quickPresets by controller.quickPresets.collectAsState()
    val drivingMode by controller.drivingModeEnabled.collectAsState()
    val history by controller.history.collectAsState()
    val candidates by controller.lastCandidates.collectAsState()
    val currentCandidateIndex by controller.currentCandidateIndex.collectAsState()
    val searchMode by controller.searchMode.collectAsState()

    var hasMicPermission by remember { mutableStateOf(controller.hasAudioPermission()) }
    var hasOverlayPermission by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var testQuery by remember { mutableStateOf("") }
    var newPresetInput by remember { mutableStateOf("") }
    var newChannelInput by remember { mutableStateOf("") }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showCarGuideDialog by remember { mutableStateOf(false) }

    // Keep screen awake while Driving Mode is active
    DisposableEffect(drivingMode, activity) {
        if (drivingMode) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Refresh permission states whenever returning from Android System Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasMicPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                hasOverlayPermission = Settings.canDrawOverlays(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasMicPermission = results[Manifest.permission.RECORD_AUDIO] == true || controller.hasAudioPermission()
    }

    // Crash-safe native Google voice input dialog for Galaxy S24 Ultra phone screen
    val phoneVoiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (spoken.isNotBlank()) {
                testQuery = spoken
                controller.searchAndPlay(spoken, autoLaunch = true)
            }
        }
    }

    fun launchPhoneVoiceInput() {
        val voiceIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "예: 안될과학 심해소설 영상 틀어줘")
        }
        runCatching {
            phoneVoiceLauncher.launch(voiceIntent)
        }.onFailure {
            controller.startVoiceSearch()
        }
    }

    fun requestRequiredPermissions() {
        val perms = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
        micPermissionLauncher.launch(perms)
    }

    fun openOverlaySettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        )
        context.startActivity(intent)
    }

    fun onVoiceTap() {
        if (!hasMicPermission) {
            requestRequiredPermissions()
        } else if (uiState is RadioUiState.Listening) {
            controller.stopVoiceSearch()
        } else {
            launchPhoneVoiceInput()
        }
    }

    Scaffold(
        containerColor = CockpitColors.Canvas
    ) { innerPadding ->
        if (drivingMode) {
            DrivingCockpitScreen(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(innerPadding),
                uiState = uiState,
                presets = quickPresets,
                candidatesCount = candidates.size,
                currentCandidateIndex = currentCandidateIndex,
                hasHistory = history.isNotEmpty(),
                onVoiceTap = ::onVoiceTap,
                onPresetTap = { controller.playPreset(it) },
                onNextCandidate = { controller.playNextCandidate() },
                onReplay = { controller.replayCurrent() },
                onExitDrivingMode = { controller.setDrivingMode(false) }
            )
        } else {
            StandardCockpitScreen(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(innerPadding),
                uiState = uiState,
                searchMode = searchMode,
                hasMicPermission = hasMicPermission,
                hasOverlayPermission = hasOverlayPermission,
                testQuery = testQuery,
                newPresetInput = newPresetInput,
                newChannelInput = newChannelInput,
                quickPresets = quickPresets,
                favorites = favorites,
                candidates = candidates,
                currentCandidateIndex = currentCandidateIndex,
                history = history,
                onEnterDrivingMode = { controller.setDrivingMode(true) },
                onOpenCarGuide = { showCarGuideDialog = true },
                onOpenSettings = { showSettingsSheet = true },
                onRequestMic = ::requestRequiredPermissions,
                onRequestOverlay = ::openOverlaySettings,
                onVoiceTap = ::onVoiceTap,
                onNextCandidate = { controller.playNextCandidate() },
                onReplay = { controller.replayCurrent() },
                onFallbackSearch = { controller.fallbackOpenYouTubeSearch(it) },
                onTestQueryChange = { testQuery = it },
                onRunSearch = {
                    if (testQuery.isNotBlank()) {
                        controller.searchAndPlay(testQuery, autoLaunch = true)
                    }
                },
                onNewPresetInputChange = { newPresetInput = it },
                onAddPreset = {
                    if (newPresetInput.isNotBlank()) {
                        controller.addQuickPreset(newPresetInput)
                        newPresetInput = ""
                    }
                },
                onPlayPreset = { controller.playPreset(it) },
                onRemovePreset = { controller.removeQuickPreset(it.id) },
                onPlayCandidate = { controller.playVideoCandidate(it) },
                onNewChannelInputChange = { newChannelInput = it },
                onAddChannel = {
                    if (newChannelInput.isNotBlank()) {
                        controller.addFavoriteChannel(newChannelInput)
                        newChannelInput = ""
                    }
                },
                onPlayChannel = { controller.playFavoriteChannel(it) },
                onRemoveChannel = { controller.removeFavoriteChannel(it) },
                onPlayHistory = { controller.playHistoryItem(it) }
            )
        }
    }

    if (showSettingsSheet) {
        SettingsBottomSheet(
            controller = controller,
            onDismiss = { showSettingsSheet = false }
        )
    }

    if (showCarGuideDialog) {
        CarSetupGuideDialog(onDismiss = { showCarGuideDialog = false })
    }
}

@Composable
private fun DrivingCockpitScreen(
    modifier: Modifier,
    uiState: RadioUiState,
    presets: List<QuickPreset>,
    candidatesCount: Int,
    currentCandidateIndex: Int,
    hasHistory: Boolean,
    onVoiceTap: () -> Unit,
    onPresetTap: (QuickPreset) -> Unit,
    onNextCandidate: () -> Unit,
    onReplay: () -> Unit,
    onExitDrivingMode: () -> Unit
) {
    val isListening = uiState is RadioUiState.Listening
    val isSearching = uiState is RadioUiState.Searching
    val accentColor by animateColorAsState(
        targetValue = when (uiState) {
            is RadioUiState.Listening -> CockpitColors.Rose
            is RadioUiState.Playing -> CockpitColors.Emerald
            else -> CockpitColors.Amber
        },
        label = "drivingAccent"
    )
    val pulseTransition = rememberInfiniteTransition(label = "drivingPulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (isListening) 1.07f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(700),
            repeatMode = RepeatMode.Reverse
        ),
        label = "drivingScale"
    )

    Column(
        modifier = modifier.padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(CockpitColors.Emerald)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "주행 모드 · 화면 켜짐 유지",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = CockpitColors.TextPrimary
                )
            }
            Surface(
                onClick = onExitDrivingMode,
                shape = RoundedCornerShape(12.dp),
                color = CockpitColors.SurfaceElevated,
                border = BorderStroke(1.dp, CockpitColors.Border)
            ) {
                Text(
                    text = "기본 화면",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = CockpitColors.TextPrimary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                )
            }
        }

        Surface(
            onClick = { if (!isSearching) onVoiceTap() },
            shape = RoundedCornerShape(28.dp),
            color = CockpitColors.Surface,
            border = BorderStroke(2.dp, accentColor.copy(alpha = 0.7f)),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                accentColor.copy(alpha = 0.14f),
                                CockpitColors.Surface
                            )
                        )
                    )
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(124.dp)
                            .scale(pulseScale)
                            .clip(CircleShape)
                            .background(accentColor.copy(alpha = 0.2f))
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(94.dp)
                                .clip(CircleShape)
                                .background(accentColor)
                        ) {
                            if (isSearching) {
                                CircularProgressIndicator(
                                    color = CockpitColors.Canvas,
                                    strokeWidth = 4.dp,
                                    modifier = Modifier.size(38.dp)
                                )
                            } else {
                                Icon(
                                    painter = painterResource(
                                        if (isListening) R.drawable.ic_car_stop else R.drawable.ic_car_mic
                                    ),
                                    contentDescription = "음성 검색",
                                    tint = CockpitColors.Canvas,
                                    modifier = Modifier.size(46.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(22.dp))

                    when (uiState) {
                        RadioUiState.Idle -> {
                            Text(
                                text = "아무 곳이나 터치하고 말하세요",
                                fontSize = 22.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = CockpitColors.TextPrimary,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "\"안될과학 심해소설 영상 틀어줘\"",
                                fontSize = 15.sp,
                                color = CockpitColors.TextSecondary,
                                textAlign = TextAlign.Center
                            )
                        }
                        is RadioUiState.Listening -> {
                            Text(
                                text = "듣고 있습니다...",
                                fontSize = 24.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = CockpitColors.Rose
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = uiState.partialText.ifBlank { "원하는 채널과 주제를 말씀하세요" },
                                fontSize = 16.sp,
                                color = CockpitColors.TextPrimary,
                                textAlign = TextAlign.Center
                            )
                        }
                        is RadioUiState.Searching -> {
                            Text(
                                text = "최적 라디오 영상 찾는 중...",
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Bold,
                                color = CockpitColors.Amber
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "\"${uiState.spokenText}\"",
                                fontSize = 15.sp,
                                color = CockpitColors.TextSecondary,
                                textAlign = TextAlign.Center
                            )
                        }
                        is RadioUiState.Playing -> {
                            val badge = if (candidatesCount > 1) {
                                "재생 중 · 후보 ${currentCandidateIndex + 1}/$candidatesCount"
                            } else {
                                "YouTube로 재생 전송됨"
                            }
                            Text(
                                text = badge,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = CockpitColors.Emerald
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = uiState.video.title,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = CockpitColors.TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            val dur = uiState.video.durationLabel?.let { " · $it" }.orEmpty()
                            Text(
                                text = "${uiState.video.channelName}$dur",
                                fontSize = 14.sp,
                                color = CockpitColors.TextSecondary
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = CockpitColors.EmeraldSoft
                            ) {
                                Text(
                                    text = "터치해서 새로 말하기",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = CockpitColors.Emerald,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }
                        is RadioUiState.Error -> {
                            Text(
                                text = uiState.message,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = CockpitColors.Rose,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "다시 터치해서 말씀해 주세요",
                                fontSize = 14.sp,
                                color = CockpitColors.TextSecondary
                            )
                        }
                    }
                }
            }
        }

        if (candidatesCount > 1 || uiState is RadioUiState.Playing || hasHistory) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (candidatesCount > 1) {
                    Button(
                        onClick = onNextCandidate,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CockpitColors.Emerald,
                            contentColor = CockpitColors.Canvas
                        ),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .weight(1.3f)
                            .height(60.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_car_next),
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "다음 후보 영상",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
                OutlinedButton(
                    onClick = onReplay,
                    border = BorderStroke(1.5.dp, CockpitColors.Border),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(60.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = CockpitColors.Amber,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "다시 재생",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = CockpitColors.TextPrimary
                    )
                }
            }
        }

        val topFour = presets.take(4)
        if (topFour.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                topFour.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowItems.forEach { preset ->
                            Surface(
                                onClick = { onPresetTap(preset) },
                                shape = RoundedCornerShape(18.dp),
                                color = CockpitColors.SurfaceElevated,
                                border = BorderStroke(1.dp, CockpitColors.Border),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(74.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(CockpitColors.AmberGlow)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            tint = CockpitColors.Amber,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = preset.label,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = CockpitColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        if (rowItems.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StandardCockpitScreen(
    modifier: Modifier,
    uiState: RadioUiState,
    searchMode: SearchMode,
    hasMicPermission: Boolean,
    hasOverlayPermission: Boolean,
    testQuery: String,
    newPresetInput: String,
    newChannelInput: String,
    quickPresets: List<QuickPreset>,
    favorites: List<String>,
    candidates: List<VideoCandidate>,
    currentCandidateIndex: Int,
    history: List<PlayHistoryItem>,
    onEnterDrivingMode: () -> Unit,
    onOpenCarGuide: () -> Unit,
    onOpenSettings: () -> Unit,
    onRequestMic: () -> Unit,
    onRequestOverlay: () -> Unit,
    onVoiceTap: () -> Unit,
    onNextCandidate: () -> Unit,
    onReplay: () -> Unit,
    onFallbackSearch: (String) -> Unit,
    onTestQueryChange: (String) -> Unit,
    onRunSearch: () -> Unit,
    onNewPresetInputChange: (String) -> Unit,
    onAddPreset: () -> Unit,
    onPlayPreset: (QuickPreset) -> Unit,
    onRemovePreset: (QuickPreset) -> Unit,
    onPlayCandidate: (VideoCandidate) -> Unit,
    onNewChannelInputChange: (String) -> Unit,
    onAddChannel: () -> Unit,
    onPlayChannel: (String) -> Unit,
    onRemoveChannel: (String) -> Unit,
    onPlayHistory: (PlayHistoryItem) -> Unit
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "내 라디오",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = CockpitColors.TextPrimary,
                        letterSpacing = (-0.5).sp,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    ModeBadge(mode = searchMode)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = onEnterDrivingMode,
                        shape = RoundedCornerShape(12.dp),
                        color = CockpitColors.Amber
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_car_directions),
                                contentDescription = "주행 모드",
                                tint = CockpitColors.Canvas,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "주행 모드",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = CockpitColors.Canvas,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    Surface(
                        onClick = onOpenCarGuide,
                        shape = RoundedCornerShape(12.dp),
                        color = CockpitColors.Surface,
                        border = BorderStroke(1.dp, CockpitColors.Border)
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "CR-V",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = CockpitColors.Amber,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    Surface(
                        onClick = onOpenSettings,
                        shape = RoundedCornerShape(12.dp),
                        color = CockpitColors.Surface,
                        border = BorderStroke(1.dp, CockpitColors.Border)
                    ) {
                        Box(
                            modifier = Modifier.padding(10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "설정",
                                tint = CockpitColors.TextPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }
        }

        item {
            ReadinessCard(
                hasMic = hasMicPermission,
                hasOverlay = hasOverlayPermission,
                onRequestMic = onRequestMic,
                onRequestOverlay = onRequestOverlay
            )
        }

        item {
            VoiceHeroCard(
                uiState = uiState,
                candidatesCount = candidates.size,
                currentCandidateIndex = currentCandidateIndex,
                onToggleVoice = onVoiceTap,
                onNextCandidate = onNextCandidate,
                onReplay = onReplay,
                onFallbackSearch = onFallbackSearch
            )
        }

        item {
            DrivingTipsStrip(onOpenCarGuide = onOpenCarGuide)
        }

        item {
            QuickPresetsCard(
                presets = quickPresets,
                newPresetInput = newPresetInput,
                onInputChange = onNewPresetInputChange,
                onAdd = onAddPreset,
                onPlay = onPlayPreset,
                onRemove = onRemovePreset
            )
        }

        if (candidates.size > 1) {
            item {
                SectionLabel("방금 검색된 다른 후보 (터치 시 바로 전환)")
            }
            items(candidates.drop(1).take(4), key = { it.videoId }) { candidate ->
                CandidateRow(
                    candidate = candidate,
                    onClick = { onPlayCandidate(candidate) }
                )
            }
        }

        item {
            TextTesterCard(
                query = testQuery,
                onQueryChange = onTestQueryChange,
                onRunSearch = onRunSearch
            )
        }

        item {
            FavoritesCard(
                favorites = favorites,
                newChannelInput = newChannelInput,
                onInputChange = onNewChannelInputChange,
                onAdd = onAddChannel,
                onPlay = onPlayChannel,
                onRemove = onRemoveChannel
            )
        }

        if (history.isNotEmpty()) {
            item {
                SectionLabel("최근 재생 (차량 화면에도 동기화)")
            }
            items(history.take(5), key = { "${it.videoId}_${it.playedAtMillis}" }) { item ->
                HistoryRow(
                    item = item,
                    onClick = { onPlayHistory(item) }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

@Composable
private fun DrivingTipsStrip(onOpenCarGuide: () -> Unit) {
    Surface(
        onClick = onOpenCarGuide,
        shape = RoundedCornerShape(14.dp),
        color = CockpitColors.Surface,
        border = BorderStroke(1.dp, CockpitColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "CR-V 운전 중 3초 사용법",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = CockpitColors.Amber
                )
                Text(
                    text = "핸들 말하기 1초 길게 → \"내 라디오에서 ~ 틀어줘\"  ·  다음곡(▶▶) 2번 따닥",
                    fontSize = 11.sp,
                    color = CockpitColors.TextSecondary,
                    maxLines = 2,
                    lineHeight = 16.sp
                )
            }
        }
    }
}

@Composable
private fun QuickPresetsCard(
    presets: List<QuickPreset>,
    newPresetInput: String,
    onInputChange: (String) -> Unit,
    onAdd: () -> Unit,
    onPlay: (QuickPreset) -> Unit,
    onRemove: (QuickPreset) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CockpitColors.Surface,
        border = BorderStroke(1.dp, CockpitColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "⚡ 원터치 주행 프리셋",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = CockpitColors.TextPrimary
                    )
                    Text(
                        text = "주행 모드와 CR-V 화면 상단에 바로 뜹니다",
                        fontSize = 11.sp,
                        color = CockpitColors.TextMuted
                    )
                }
                Text(
                    text = "${presets.size}개",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = CockpitColors.Amber
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                presets.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { preset ->
                            Surface(
                                onClick = { onPlay(preset) },
                                shape = RoundedCornerShape(14.dp),
                                color = CockpitColors.SurfaceElevated,
                                border = BorderStroke(1.dp, CockpitColors.BorderSubtle),
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = "재생",
                                        tint = CockpitColors.Amber,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = preset.label,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = CockpitColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { onRemove(preset) },
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "삭제",
                                            tint = CockpitColors.TextMuted,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                        if (rowItems.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = newPresetInput,
                    onValueChange = onInputChange,
                    placeholder = {
                        Text(
                            "프리셋 추가 (예: 안될과학 우주 영상)",
                            fontSize = 12.sp,
                            color = CockpitColors.TextMuted
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onAdd() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CockpitColors.Amber,
                        unfocusedBorderColor = CockpitColors.Border,
                        focusedTextColor = CockpitColors.TextPrimary,
                        unfocusedTextColor = CockpitColors.TextPrimary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = onAdd,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CockpitColors.AmberGlow,
                        contentColor = CockpitColors.Amber
                    ),
                    border = BorderStroke(1.dp, CockpitColors.Amber.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "프리셋 추가", modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun ModeBadge(mode: SearchMode) {
    val isAi = mode == SearchMode.GEMINI_AND_YOUTUBE_API || mode == SearchMode.GEMINI_AND_ZERO_KEY
    val bg = if (isAi) CockpitColors.AmberGlow else CockpitColors.EmeraldSoft
    val fg = if (isAi) CockpitColors.Amber else CockpitColors.Emerald
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bg
    ) {
        Text(
            text = mode.badgeText,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun ReadinessCard(
    hasMic: Boolean,
    hasOverlay: Boolean,
    onRequestMic: () -> Unit,
    onRequestOverlay: () -> Unit
) {
    val allReady = hasMic && hasOverlay
    if (allReady) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = CockpitColors.EmeraldDark.copy(alpha = 0.7f),
            border = BorderStroke(1.dp, CockpitColors.Emerald.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = CockpitColors.Emerald,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "S24 Ultra · CR-V 주행 준비 완료 (마이크 + 백그라운드 실행)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = CockpitColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        return
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CockpitColors.Surface,
        border = BorderStroke(1.dp, CockpitColors.Amber.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_car_warning),
                    contentDescription = null,
                    tint = CockpitColors.Amber,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "주행 전 1회 권한 설정 (필수)",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = CockpitColors.TextPrimary
                )
            }
            PermissionActionRow(
                title = "1. 마이크 권한",
                subtitle = "차량 화면에서 음성 명령을 듣기 위해 필요",
                granted = hasMic,
                buttonText = "허용",
                onClick = onRequestMic
            )
            PermissionActionRow(
                title = "2. 다른 앱 위에 표시",
                subtitle = "화면 꺼진 상태에서도 YouTube 자동 실행",
                granted = hasOverlay,
                buttonText = "설정 열기",
                onClick = onRequestOverlay
            )
        }
    }
}

@Composable
private fun PermissionActionRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    buttonText: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = CockpitColors.TextPrimary)
            Text(text = subtitle, fontSize = 11.sp, color = CockpitColors.TextSecondary)
        }
        Spacer(modifier = Modifier.width(12.dp))
        if (granted) {
            Text(
                text = "완료",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = CockpitColors.Emerald
            )
        } else {
            Button(
                onClick = onClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = CockpitColors.Amber,
                    contentColor = CockpitColors.Canvas
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(text = buttonText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun VoiceHeroCard(
    uiState: RadioUiState,
    candidatesCount: Int,
    currentCandidateIndex: Int,
    onToggleVoice: () -> Unit,
    onNextCandidate: () -> Unit,
    onReplay: () -> Unit,
    onFallbackSearch: (String) -> Unit
) {
    val isListening = uiState is RadioUiState.Listening
    val isSearching = uiState is RadioUiState.Searching

    val pulseTransition = rememberInfiniteTransition(label = "micPulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (isListening) 1.09f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(750),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scale"
    )
    val buttonColor by animateColorAsState(
        targetValue = when (uiState) {
            is RadioUiState.Listening -> CockpitColors.Rose
            is RadioUiState.Playing -> CockpitColors.Emerald
            else -> CockpitColors.Amber
        },
        label = "btnColor"
    )

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = CockpitColors.Surface,
        border = BorderStroke(
            1.2.dp,
            if (isListening) CockpitColors.Rose.copy(alpha = 0.65f) else CockpitColors.Border
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            buttonColor.copy(alpha = 0.08f),
                            CockpitColors.Surface
                        )
                    )
                )
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(96.dp)
                    .scale(pulseScale)
                    .clip(CircleShape)
                    .background(buttonColor.copy(alpha = 0.17f))
                    .clickable(enabled = !isSearching, onClick = onToggleVoice)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(74.dp)
                        .clip(CircleShape)
                        .background(buttonColor)
                ) {
                    if (isSearching) {
                        CircularProgressIndicator(
                            color = CockpitColors.Canvas,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(28.dp)
                        )
                    } else {
                        Icon(
                            painter = painterResource(if (isListening) R.drawable.ic_car_stop else R.drawable.ic_car_mic),
                            contentDescription = "음성 검색",
                            tint = CockpitColors.Canvas,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            when (uiState) {
                RadioUiState.Idle -> {
                    Text(
                        text = "터치하고 말하세요",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = CockpitColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "\"안될과학에서 심해소설 관련 영상 틀어줘\"",
                        fontSize = 13.sp,
                        color = CockpitColors.TextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
                is RadioUiState.Listening -> {
                    Text(
                        text = "듣고 있습니다...",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = CockpitColors.Rose
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = uiState.partialText.ifBlank { "원하는 채널과 주제를 자연스럽게 말씀해 주세요" },
                        fontSize = 14.sp,
                        color = CockpitColors.TextPrimary,
                        textAlign = TextAlign.Center
                    )
                }
                is RadioUiState.Searching -> {
                    Text(
                        text = "최적의 라디오 영상 찾는 중...",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = CockpitColors.Amber
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "\"${uiState.spokenText}\"",
                        fontSize = 13.sp,
                        color = CockpitColors.TextSecondary
                    )
                }
                is RadioUiState.Playing -> {
                    val idxLabel = if (candidatesCount > 1) " · 후보 ${currentCandidateIndex + 1}/$candidatesCount" else ""
                    Text(
                        text = "YouTube로 재생 전송됨$idxLabel",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = CockpitColors.Emerald
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = uiState.video.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = CockpitColors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    val dur = uiState.video.durationLabel?.let { " · $it" }.orEmpty()
                    Text(
                        text = "${uiState.video.channelName}$dur",
                        fontSize = 12.sp,
                        color = CockpitColors.TextSecondary
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (candidatesCount > 1) {
                            Button(
                                onClick = onNextCandidate,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CockpitColors.Emerald,
                                    contentColor = CockpitColors.Canvas
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1.2f)
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_car_next),
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("다음 후보", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        OutlinedButton(
                            onClick = onReplay,
                            border = BorderStroke(1.dp, CockpitColors.Border),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = CockpitColors.Amber,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("다시 재생", fontSize = 13.sp, color = CockpitColors.TextPrimary)
                        }
                    }
                }
                is RadioUiState.Error -> {
                    Text(
                        text = uiState.message,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = CockpitColors.Rose,
                        textAlign = TextAlign.Center
                    )
                    if (!uiState.lastQuery.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = { onFallbackSearch(uiState.lastQuery) },
                            border = BorderStroke(1.dp, CockpitColors.Border),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("YouTube 앱에서 직접 검색 열기", color = CockpitColors.TextPrimary, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TextTesterCard(
    query: String,
    onQueryChange: (String) -> Unit,
    onRunSearch: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CockpitColors.Surface,
        border = BorderStroke(1.dp, CockpitColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "직접 검색 테스트",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = CockpitColors.TextPrimary
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = { Text("예: 안될과학 심해소설 틀어줘", fontSize = 13.sp, color = CockpitColors.TextMuted) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onRunSearch() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CockpitColors.Amber,
                        unfocusedBorderColor = CockpitColors.Border,
                        focusedTextColor = CockpitColors.TextPrimary,
                        unfocusedTextColor = CockpitColors.TextPrimary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = onRunSearch,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CockpitColors.Amber,
                        contentColor = CockpitColors.Canvas
                    ),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 16.dp)
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = "검색", modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun FavoritesCard(
    favorites: List<String>,
    newChannelInput: String,
    onInputChange: (String) -> Unit,
    onAdd: () -> Unit,
    onPlay: (String) -> Unit,
    onRemove: (String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CockpitColors.Surface,
        border = BorderStroke(1.dp, CockpitColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "⭐ 즐겨찾기 채널 (최신 영상)",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = CockpitColors.TextPrimary
                )
                Text(
                    text = "${favorites.size}개",
                    fontSize = 12.sp,
                    color = CockpitColors.TextMuted
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = newChannelInput,
                    onValueChange = onInputChange,
                    placeholder = { Text("채널 이름 추가 (예: 사물궁이)", fontSize = 13.sp, color = CockpitColors.TextMuted) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onAdd() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CockpitColors.Amber,
                        unfocusedBorderColor = CockpitColors.Border,
                        focusedTextColor = CockpitColors.TextPrimary,
                        unfocusedTextColor = CockpitColors.TextPrimary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = onAdd,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CockpitColors.SurfaceElevated,
                        contentColor = CockpitColors.Amber
                    ),
                    border = BorderStroke(1.dp, CockpitColors.Border),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "추가", modifier = Modifier.size(20.dp))
                }
            }

            favorites.forEach { channel ->
                Surface(
                    onClick = { onPlay(channel) },
                    shape = RoundedCornerShape(12.dp),
                    color = CockpitColors.SurfaceElevated
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "재생",
                            tint = CockpitColors.Amber,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = channel,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = CockpitColors.TextPrimary
                            )
                            Text(
                                text = "터치하면 최신 라디오 영상 바로 재생",
                                fontSize = 11.sp,
                                color = CockpitColors.TextMuted
                            )
                        }
                        IconButton(onClick = { onRemove(channel) }, modifier = Modifier.size(32.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "삭제",
                                tint = CockpitColors.TextMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CandidateRow(candidate: VideoCandidate, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = CockpitColors.Surface,
        border = BorderStroke(1.dp, CockpitColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = CockpitColors.Amber)
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = candidate.title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = CockpitColors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val dur = candidate.durationLabel?.let { " · $it" }.orEmpty()
                Text(
                    text = "${candidate.channelName}$dur",
                    fontSize = 11.sp,
                    color = CockpitColors.TextSecondary
                )
            }
        }
    }
}

@Composable
private fun HistoryRow(item: PlayHistoryItem, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = CockpitColors.Surface,
        border = BorderStroke(1.dp, CockpitColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_car_history),
                contentDescription = null,
                tint = CockpitColors.TextMuted,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = CockpitColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.channelName.ifBlank { item.query },
                    fontSize = 11.sp,
                    color = CockpitColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = CockpitColors.TextSecondary,
        modifier = Modifier.padding(top = 4.dp)
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsBottomSheet(
    controller: RadioController,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var geminiKey by remember { mutableStateOf(controller.settings.geminiApiKey) }
    var youtubeKey by remember { mutableStateOf(controller.settings.youtubeApiKey) }
    var preferLongForm by remember { mutableStateOf(controller.settings.preferLongForm) }
    var testStatus by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = CockpitColors.Surface,
        contentColor = CockpitColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("엔진 & 무료 API 키 설정", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(
                text = "API 키를 비워두셔도 100% 무료 즉시 모드로 바로 작동합니다. Google AI Studio 무료 Gemini 키를 넣으면 복잡한 말도 더 정교하게 찾아줍니다.",
                fontSize = 12.sp,
                color = CockpitColors.TextSecondary,
                lineHeight = 18.sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("라디오용 긴 영상 우선 (쇼츠 제외)", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text("90초 미만 쇼츠를 거르고 10분 이상 영상을 우선 선택", fontSize = 11.sp, color = CockpitColors.TextMuted)
                }
                Switch(
                    checked = preferLongForm,
                    onCheckedChange = { preferLongForm = it },
                    colors = SwitchDefaults.colors(checkedThumbColor = CockpitColors.Canvas, checkedTrackColor = CockpitColors.Amber)
                )
            }

            OutlinedTextField(
                value = geminiKey,
                onValueChange = { geminiKey = it },
                label = { Text("Gemini API Key (선택 · 무료)") },
                placeholder = { Text("aistudio.google.com 에서 무료 발급") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = youtubeKey,
                onValueChange = { youtubeKey = it },
                label = { Text("YouTube Data API v3 Key (선택 · 무료)") },
                placeholder = { Text("비워두면 기본 무료 검색 사용") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (testStatus != null) {
                Text(
                    text = testStatus.orEmpty(),
                    fontSize = 12.sp,
                    color = if (testStatus!!.contains("성공")) CockpitColors.Emerald else CockpitColors.Amber
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        testStatus = "Gemini 연결 확인 중..."
                        scope.launch {
                            val res = controller.testGeminiKey(geminiKey.trim())
                            testStatus = res.getOrElse { it.message ?: "연결 실패" }
                        }
                    },
                    enabled = geminiKey.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Gemini 테스트", color = CockpitColors.TextPrimary)
                }
                Button(
                    onClick = {
                        controller.updateApiKeys(geminiKey, youtubeKey, preferLongForm)
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CockpitColors.Amber,
                        contentColor = CockpitColors.Canvas
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("저장", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun CarSetupGuideDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CockpitColors.Surface,
        titleContentColor = CockpitColors.TextPrimary,
        textContentColor = CockpitColors.TextSecondary,
        title = { Text("CR-V Android Auto 1회 연결 가이드", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("개인용으로 직접 설치한 앱이 CR-V 화면에 뜨려면 Android Auto에서 딱 한 번만 옵션을 켜주면 됩니다:", fontSize = 13.sp)
                Text("1. S24 Ultra 설정 → 연결된 기기 → Android Auto", fontSize = 13.sp, color = CockpitColors.TextPrimary)
                Text("2. 맨 아래 '버전' 항목을 10번 연속 터치 → 개발자 설정 활성화", fontSize = 13.sp, color = CockpitColors.TextPrimary)
                Text("3. 우측 상단 점 3개(⋮) → 개발자 설정 → '알 수 없는 소스' 체크 ✅", fontSize = 13.sp, color = CockpitColors.TextPrimary)
                Text("4. CR-V 핸들 말하기 버튼 길게(1초) → \"내 라디오에서 안될과학 심해소설 틀어줘\" 🎙️", fontSize = 13.sp, color = CockpitColors.Amber)
                Text("5. 또는 CR-V 화면에서 '내 라디오' 앱 터치 / 핸들 다음곡(▶▶) 2번 따닥!", fontSize = 13.sp, color = CockpitColors.TextPrimary)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("확인", color = CockpitColors.Amber, fontWeight = FontWeight.Bold)
            }
        }
    )
}
