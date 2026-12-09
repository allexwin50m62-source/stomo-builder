package com.stomo.builder.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.stomo.builder.R
import com.stomo.builder.model.ErofsCompression
import com.stomo.builder.model.ImageContainerFormat
import com.stomo.builder.model.ImageSizeMode
import com.stomo.builder.model.OutputFilesystem
import com.stomo.builder.model.VbmetaPatchMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: StomoViewModel = viewModel()) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val darkTheme = androidx.compose.foundation.isSystemInDarkTheme()
    val lifecycleOwner = LocalLifecycleOwner.current
    val consoleListState = rememberLazyListState()
    val consoleLogs by remember {
        derivedStateOf { vm.logs.filter(::shouldShowBuildLogInConsole) }
    }
    val consoleScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset = Offset(x = 0f, y = available.y)

            override suspend fun onPostFling(
                consumed: Velocity,
                available: Velocity
            ): Velocity = Velocity(x = 0f, y = available.y)
        }
    }
    val clipboardManager = LocalClipboardManager.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val copiedMessage = stringResource(R.string.console_copied)
    var showStockSourceDialog by remember { mutableStateOf(false) }
    var showStartBuildConfirmation by remember { mutableStateOf(false) }
    var showCancelBuildConfirmation by remember { mutableStateOf(false) }
    var consolePointerPressed by remember { mutableStateOf(false) }
    var consoleFollowTail by remember { mutableStateOf(true) }
    var hasAllFilesPermission by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()
        )
    }

    SideEffect {
        (context as? Activity)?.window?.let { window ->
            window.navigationBarColor = colorScheme.surface.toArgb()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isNavigationBarContrastEnforced = false
            }
            androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                .isAppearanceLightNavigationBars = !darkTheme
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasAllFilesPermission =
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val stockZipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        vm.onSelectStock(uri)
    }
    val stockFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        vm.onSelectStock(uri)
    }
    val devicesPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        vm.onSelectStomoDevices(uri)
    }
    val basePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        vm.onSelectStomoBase(uri)
    }
    LaunchedEffect(consoleLogs.size) {
        if (consoleLogs.isNotEmpty() && consoleFollowTail && !consolePointerPressed) {
            consoleListState.animateScrollToItem(consoleLogs.lastIndex)
        }
    }

    if (showStartBuildConfirmation && !vm.isBuilding) {
        AlertDialog(
            onDismissRequest = { showStartBuildConfirmation = false },
            title = { DialogTitle(stringResource(R.string.confirm_start_build_title)) },
            text = { Text(stringResource(R.string.confirm_start_build_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showStartBuildConfirmation = false
                    vm.startBuild()
                }) {
                    Text(stringResource(R.string.btn_start_build))
                }
            },
            dismissButton = {
                TextButton(onClick = { showStartBuildConfirmation = false }) {
                    Text(stringResource(R.string.addon_cancel))
                }
            }
        )
    }

    if (showCancelBuildConfirmation && vm.isBuilding) {
        AlertDialog(
            onDismissRequest = { showCancelBuildConfirmation = false },
            title = { DialogTitle(stringResource(R.string.confirm_cancel_build_title)) },
            text = { Text(stringResource(R.string.confirm_cancel_build_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showCancelBuildConfirmation = false
                    vm.cancelBuild()
                }) {
                    Text(stringResource(R.string.btn_cancel_build))
                }
            },
            dismissButton = {
                TextButton(onClick = { showCancelBuildConfirmation = false }) {
                    Text(stringResource(R.string.addon_cancel))
                }
            }
        )
    }

    if (showStockSourceDialog && !vm.isBuilding) {
        AlertDialog(
            onDismissRequest = { showStockSourceDialog = false },
            title = { DialogTitle(stringResource(R.string.stock_select_source_title)) },
            confirmButton = {
                TextButton(onClick = {
                    showStockSourceDialog = false
                    stockZipPicker.launch(arrayOf("application/zip", "application/octet-stream"))
                }) {
                    Text(stringResource(R.string.stock_select_zip))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showStockSourceDialog = false
                    stockFolderPicker.launch(null)
                }) {
                    Text(stringResource(R.string.stock_select_folder))
                }
            }
        )
    }

    if (vm.isPreparingAddons) {
        AlertDialog(
            onDismissRequest = {},
            title = { DialogTitle(stringResource(R.string.addon_loading_title)) },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(16.dp))
                    Text(stringResource(R.string.addon_loading_message))
                }
            },
            confirmButton = {}
        )
    } else if (vm.addonPreparationError != null && !vm.isBuilding) {
        AlertDialog(
            onDismissRequest = vm::dismissAddonPreparationError,
            title = { DialogTitle(stringResource(R.string.addon_error_title)) },
            text = { Text(vm.addonPreparationError.orEmpty()) },
            confirmButton = {
                TextButton(onClick = vm::dismissAddonPreparationError) {
                    Text(stringResource(R.string.addon_confirm))
                }
            }
        )
    } else if (vm.showAddonSelectionDialog && !vm.isBuilding) {
        vm.addonCatalog?.let { catalog ->
            AlertDialog(
                onDismissRequest = vm::cancelAddonSelection,
                title = { DialogTitle(stringResource(R.string.addon_dialog_title)) },
                text = {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 440.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(stringResource(R.string.addon_dialog_description))
                        Spacer(Modifier.height(16.dp))

                        Text(
                            text = stringResource(R.string.addon_android_version),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (catalog.androidVersions.isEmpty()) {
                            Text(
                                text = stringResource(R.string.addon_no_version_folders),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            AddonRadioOption(
                                label = stringResource(R.string.addon_no_version),
                                selected = vm.selectedBaseVersion == null,
                                enabled = !vm.isBuilding,
                                onClick = { vm.selectBaseVersion(null) }
                            )
                            catalog.androidVersions.forEach { version ->
                                AddonRadioOption(
                                    label = version,
                                    selected = vm.selectedBaseVersion == version,
                                    enabled = !vm.isBuilding,
                                    onClick = { vm.selectBaseVersion(version) }
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.addon_device_variant),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (catalog.deviceVariants.isEmpty()) {
                            Text(
                                text = stringResource(R.string.addon_no_device_folders),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            AddonRadioOption(
                                label = stringResource(R.string.addon_no_device),
                                selected = vm.selectedDeviceVariant == null,
                                enabled = !vm.isBuilding,
                                onClick = { vm.selectDeviceVariant(null) }
                            )
                            catalog.deviceVariants.forEach { variant ->
                                AddonRadioOption(
                                    label = variant,
                                    selected = vm.selectedDeviceVariant == variant,
                                    enabled = !vm.isBuilding,
                                    onClick = { vm.selectDeviceVariant(variant) }
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = vm::confirmAddonSelection) {
                        Text(stringResource(R.string.addon_confirm))
                    }
                },
                dismissButton = {
                    TextButton(onClick = vm::cancelAddonSelection) {
                        Text(stringResource(R.string.addon_cancel))
                    }
                }
            )
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.app_subtitle),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = TopAppBarDefaults.largeTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 3.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                Button(
                    onClick = {
                        if (vm.isBuilding) {
                            showCancelBuildConfirmation = true
                        } else {
                            showStartBuildConfirmation = true
                        }
                    },
                    enabled = if (vm.isBuilding) {
                        !vm.isCancellingBuild
                    } else {
                        vm.stockUri != null && !vm.isPreparingAddons
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (vm.isBuilding) Color(0xFFC62828) else Color(0xFF2E7D32),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .height(56.dp)
                ) {
                    if (vm.isBuilding) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.5.dp,
                            color = Color.White
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            stringResource(
                                if (vm.isCancellingBuild) R.string.btn_cancelling_build
                                else R.string.btn_cancel_build
                            ),
                            fontWeight = FontWeight.SemiBold
                        )
                    } else {
                        Icon(Icons.Rounded.Build, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.btn_start_build), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
                start = 16.dp,
                end = 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.section_console),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            enabled = vm.logs.isNotEmpty(),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.defaultMinSize(minWidth = 0.dp, minHeight = 0.dp),
                            onClick = {
                                val payload = buildLogClipboardPayload(
                                    vm.logs,
                                    context.getString(R.string.console_truncated_header)
                                )
                                val message = try {
                                    clipboardManager.setText(AnnotatedString(payload.text))
                                    if (payload.truncated) {
                                        context.getString(R.string.console_copied_truncated)
                                    } else {
                                        copiedMessage
                                    }
                                } catch (_: RuntimeException) {
                                    context.getString(R.string.console_copy_failed)
                                }
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(message)
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.btn_copy_log),
                                maxLines = 1
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(230.dp)
                            .nestedScroll(consoleScrollConnection)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .padding(12.dp)
                    ) {
                        LazyColumn(
                            state = consoleListState,
                            modifier = Modifier.pointerInput(consoleListState) {
                                awaitEachGesture {
                                    awaitFirstDown(
                                        requireUnconsumed = false,
                                        pass = PointerEventPass.Initial
                                    )
                                    val firstVisibleIndex = consoleListState.firstVisibleItemIndex
                                    val firstVisibleOffset = consoleListState.firstVisibleItemScrollOffset
                                    consolePointerPressed = true
                                    try {
                                        do {
                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                        } while (event.changes.any { it.pressed })
                                    } finally {
                                        val listMoved =
                                            firstVisibleIndex != consoleListState.firstVisibleItemIndex ||
                                                firstVisibleOffset != consoleListState.firstVisibleItemScrollOffset
                                        if (listMoved) {
                                            consoleFollowTail = !consoleListState.canScrollForward
                                        }
                                        consolePointerPressed = false
                                    }
                                }
                            }
                        ) {
                            if (consoleLogs.isEmpty()) {
                                item {
                                    Text(
                                        text = stringResource(R.string.console_idle),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                itemsIndexed(consoleLogs) { _, logLine ->
                                    Text(
                                        text = buildAnnotatedString {
                                            if (isErrorBuildLogLine(logLine)) {
                                                pushStyle(
                                                    SpanStyle(
                                                        color = Color(0xFFFF1744),
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                )
                                            }
                                            append(logLine)
                                            if (isErrorBuildLogLine(logLine)) pop()
                                        },
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        lineHeight = 14.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                    FilledTonalButton(
                        onClick = vm::toggleBuildPause,
                        enabled = vm.isBuilding && !vm.isCancellingBuild,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            if (vm.isBuildPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            contentDescription = null
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(
                                if (vm.isBuildPaused) R.string.btn_resume_build
                                else R.string.btn_pause_build
                            ),
                            maxLines = 1
                        )
                    }
                }
            }

            if (!hasAllFilesPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        ),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.perm_storage_banner),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            FilledTonalButton(onClick = {
                                val intent = Intent(
                                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    Uri.parse("package:${context.packageName}")
                                )
                                context.startActivity(intent)
                            }, enabled = !vm.isBuilding) {
                                Text(stringResource(R.string.btn_grant))
                            }
                        }
                    }
                }
            }

            // Secao 1: Botoes Stock ROM, Stomo Devices e Stomo Base
            item {
                Text(
                    text = stringResource(R.string.section_inputs),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            item {
                ZipSelectorCard(
                    title = stringResource(R.string.btn_stock_rom),
                    subtitle = vm.stockName?.let { name ->
                        if (vm.stockIsFolder) {
                            stringResource(R.string.stock_folder_selected, name)
                        } else {
                            name
                        }
                    } ?: stringResource(R.string.not_selected),
                    icon = Icons.Rounded.SystemUpdate,
                    isSelected = vm.stockUri != null,
                    enabled = !vm.isBuilding && !vm.isPreparingAddons,
                    onClick = { showStockSourceDialog = true }
                )
            }

            item {
                ZipSelectorCard(
                    title = stringResource(R.string.btn_stomo_devices),
                    subtitle = vm.stomoDevicesName ?: stringResource(R.string.optional_not_selected),
                    icon = Icons.Rounded.Smartphone,
                    isSelected = vm.stomoDevicesUri != null,
                    enabled = !vm.isBuilding && !vm.isPreparingAddons,
                    onClick = { devicesPicker.launch(arrayOf("application/zip", "application/octet-stream")) }
                )
            }

            item {
                ZipSelectorCard(
                    title = stringResource(R.string.btn_stomo_base),
                    subtitle = vm.stomoBaseName ?: stringResource(R.string.optional_not_selected),
                    icon = Icons.Rounded.Layers,
                    isSelected = vm.stomoBaseUri != null,
                    enabled = !vm.isBuilding && !vm.isPreparingAddons,
                    onClick = { basePicker.launch(arrayOf("application/zip", "application/octet-stream")) }
                )
            }

            item {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.output_filesystem_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            item {
                val opts = vm.options
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            OutputFilesystem.values().forEach { filesystem ->
                                val selected = opts.outputFilesystem == filesystem
                                val label = when (filesystem) {
                                    OutputFilesystem.AUTOMATIC -> stringResource(R.string.output_filesystem_automatic)
                                    OutputFilesystem.EROFS -> stringResource(R.string.output_filesystem_erofs)
                                    OutputFilesystem.EXT4 -> stringResource(R.string.output_filesystem_ext4)
                                    OutputFilesystem.F2FS -> stringResource(R.string.output_filesystem_f2fs)
                                }
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .selectable(
                                            selected = selected,
                                            enabled = !vm.isBuilding && !vm.isPreparingAddons,
                                            role = Role.RadioButton,
                                            onClick = { vm.selectOutputFilesystem(filesystem) }
                                        ),
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    },
                                    contentColor = if (selected) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    border = BorderStroke(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant
                                    )
                                ) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 11.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                        Text(
                            text = stringResource(R.string.output_filesystem_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (opts.outputFilesystem == OutputFilesystem.AUTOMATIC ||
                            opts.outputFilesystem == OutputFilesystem.EROFS
                        ) {
                            Text(
                                text = stringResource(R.string.erofs_compression_label),
                                style = MaterialTheme.typography.labelLarge
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                ErofsCompression.values().forEach { compression ->
                                    val label = when (compression) {
                                        ErofsCompression.LZ4HC -> stringResource(R.string.erofs_compression_lz4hc)
                                        ErofsCompression.LZ4 -> stringResource(R.string.erofs_compression_lz4)
                                        ErofsCompression.LZMA -> stringResource(R.string.erofs_compression_lzma)
                                    }
                                    BuildOptionChip(
                                        label = label,
                                        selected = opts.erofsCompression == compression,
                                        enabled = !vm.isBuilding && !vm.isPreparingAddons,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        vm.updateOptions(opts.copy(erofsCompression = compression))
                                    }
                                }
                            }
                            Text(
                                text = stringResource(R.string.erofs_level_label, opts.erofsLevel),
                                style = MaterialTheme.typography.labelLarge
                            )
                            Slider(
                                value = opts.erofsLevel.toFloat(),
                                onValueChange = { vm.updateOptions(opts.copy(erofsLevel = it.roundToInt())) },
                                valueRange = 0f..9f,
                                steps = 8,
                                enabled = !vm.isBuilding && !vm.isPreparingAddons
                            )
                        }
                        if (opts.outputFilesystem == OutputFilesystem.AUTOMATIC ||
                            opts.outputFilesystem == OutputFilesystem.EXT4 ||
                            opts.outputFilesystem == OutputFilesystem.F2FS
                        ) {
                            Text(
                                text = stringResource(R.string.image_size_mode_label),
                                style = MaterialTheme.typography.labelLarge
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                ImageSizeMode.values().forEach { sizeMode ->
                                    BuildOptionChip(
                                        label = when (sizeMode) {
                                            ImageSizeMode.AUTOMATIC -> stringResource(R.string.image_size_auto)
                                            ImageSizeMode.ORIGINAL -> stringResource(R.string.image_size_original)
                                        },
                                        selected = opts.imageSizeMode == sizeMode,
                                        enabled = !vm.isBuilding && !vm.isPreparingAddons,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        vm.updateOptions(
                                            opts.copy(
                                                imageSizeMode = sizeMode,
                                                ext4Shrink = if (sizeMode == ImageSizeMode.ORIGINAL) false else opts.ext4Shrink
                                            )
                                        )
                                    }
                                }
                            }
                        }
                        if (opts.outputFilesystem == OutputFilesystem.AUTOMATIC ||
                            opts.outputFilesystem == OutputFilesystem.EXT4
                        ) {
                            Text(
                                text = stringResource(R.string.ext4_mode_label),
                                style = MaterialTheme.typography.labelLarge
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(true, false).forEach { readOnly ->
                                    BuildOptionChip(
                                        label = stringResource(
                                            if (readOnly) R.string.ext4_mode_readonly else R.string.ext4_mode_readwrite
                                        ),
                                        selected = opts.ext4ReadOnly == readOnly,
                                        enabled = !vm.isBuilding && !vm.isPreparingAddons,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        vm.updateOptions(opts.copy(ext4ReadOnly = readOnly))
                                    }
                                }
                            }
                            PatchSwitchRow(
                                title = stringResource(R.string.ext4_shrink),
                                desc = stringResource(R.string.ext4_shrink_desc),
                                checked = opts.ext4Shrink,
                                onCheckedChange = { vm.updateOptions(opts.copy(ext4Shrink = it)) },
                                enabled = !vm.isBuilding && !vm.isPreparingAddons &&
                                    opts.imageSizeMode == ImageSizeMode.AUTOMATIC
                            )
                        }
                        Text(
                            text = stringResource(R.string.image_container_format_label),
                            style = MaterialTheme.typography.labelLarge
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ImageContainerFormat.values().forEach { format ->
                                BuildOptionChip(
                                    label = stringResource(
                                        if (format == ImageContainerFormat.RAW) {
                                            R.string.image_container_raw
                                        } else {
                                            R.string.image_container_sparse
                                        }
                                    ),
                                    selected = opts.imageContainerFormat == format,
                                    enabled = !vm.isBuilding && !vm.isPreparingAddons,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    vm.updateOptions(opts.copy(imageContainerFormat = format))
                                }
                            }
                        }
                    }
                }
            }

            // Secao 2: Menu de Patches e Customizacoes
            item {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.section_patches),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            item {
                val opts = vm.options
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    )
                ) {
                    Column(modifier = Modifier.padding(vertical = 8.dp)) {
                        PatchSwitchRow(
                            title = stringResource(R.string.opt_screen_capture),
                            desc = stringResource(R.string.opt_screen_capture_desc),
                            checked = opts.patchScreenCapture,
                            onCheckedChange = { vm.updateOptions(opts.copy(patchScreenCapture = it)) },
                            enabled = !vm.isBuilding && !vm.isPreparingAddons
                        )
                        PatchSwitchRow(
                            title = stringResource(R.string.opt_games_spoof),
                            desc = stringResource(R.string.opt_games_spoof_desc),
                            checked = opts.patchGamesSpoof,
                            onCheckedChange = { vm.updateOptions(opts.copy(patchGamesSpoof = it)) },
                            enabled = !vm.isBuilding && !vm.isPreparingAddons
                        )
                        PatchSwitchRow(
                            title = stringResource(R.string.opt_downgrade),
                            desc = stringResource(R.string.opt_downgrade_desc),
                            checked = opts.patchDowngrade,
                            onCheckedChange = { vm.updateOptions(opts.copy(patchDowngrade = it)) },
                            enabled = !vm.isBuilding && !vm.isPreparingAddons
                        )
                        PatchSwitchRow(
                            title = stringResource(R.string.opt_sig_install),
                            desc = stringResource(R.string.opt_sig_install_desc),
                            checked = opts.patchSignatureInstall,
                            onCheckedChange = { vm.updateOptions(opts.copy(patchSignatureInstall = it)) },
                            enabled = !vm.isBuilding && !vm.isPreparingAddons
                        )
                        PatchSwitchRow(
                            title = stringResource(R.string.opt_runtime_trust),
                            desc = stringResource(R.string.opt_runtime_trust_desc),
                            checked = opts.patchRuntimeTrust,
                            onCheckedChange = { vm.updateOptions(opts.copy(patchRuntimeTrust = it)) },
                            enabled = !vm.isBuilding && !vm.isPreparingAddons
                        )
                        PatchSwitchRow(
                            title = stringResource(R.string.opt_reinstall_auto),
                            desc = stringResource(R.string.opt_reinstall_auto_desc),
                            checked = opts.patchReinstallAuto,
                            onCheckedChange = { vm.updateOptions(opts.copy(patchReinstallAuto = it)) },
                            enabled = !vm.isBuilding && !vm.isPreparingAddons
                        )
                        PatchSwitchRow(
                            title = stringResource(R.string.opt_debloater),
                            desc = stringResource(R.string.opt_debloater_desc),
                            checked = opts.enableDebloater,
                            onCheckedChange = { vm.updateOptions(opts.copy(enableDebloater = it)) },
                            enabled = !vm.isBuilding && !vm.isPreparingAddons
                        )
                        PatchSwitchRow(
                            title = stringResource(R.string.opt_build_prop),
                            desc = stringResource(R.string.opt_build_prop_desc),
                            checked = opts.optBuildProp,
                            onCheckedChange = { vm.updateOptions(opts.copy(optBuildProp = it)) },
                            enabled = !vm.isBuilding && !vm.isPreparingAddons
                        )
                        PatchSwitchRow(
                            title = stringResource(R.string.opt_sysconfig),
                            desc = stringResource(R.string.opt_sysconfig_desc),
                            checked = opts.optSysconfig,
                            onCheckedChange = { vm.updateOptions(opts.copy(optSysconfig = it)) },
                            enabled = !vm.isBuilding && !vm.isPreparingAddons
                        )
                        PatchSwitchRow(
                            title = stringResource(R.string.opt_xml_games),
                            desc = stringResource(R.string.opt_xml_games_desc),
                            checked = opts.optXmlGames,
                            onCheckedChange = { vm.updateOptions(opts.copy(optXmlGames = it)) },
                            enabled = !vm.isBuilding && !vm.isPreparingAddons
                        )
                        PatchSwitchRow(
                            title = stringResource(R.string.opt_drm_fix),
                            desc = stringResource(R.string.opt_drm_fix_desc),
                            checked = opts.optRemoveOemCrypto,
                            onCheckedChange = { vm.updateOptions(opts.copy(optRemoveOemCrypto = it)) },
                            enabled = !vm.isBuilding && !vm.isPreparingAddons
                        )
                        PatchSwitchRow(
                            title = stringResource(R.string.opt_wallpapers),
                            desc = stringResource(R.string.opt_wallpapers_desc),
                            checked = opts.fixWallpapers,
                            onCheckedChange = { vm.updateOptions(opts.copy(fixWallpapers = it)) },
                            enabled = !vm.isBuilding && !vm.isPreparingAddons
                        )
                        PatchSwitchRow(
                            title = stringResource(R.string.opt_vbmeta),
                            desc = stringResource(R.string.opt_vbmeta_desc),
                            checked = opts.patchVbmeta,
                            onCheckedChange = { vm.updateOptions(opts.copy(patchVbmeta = it)) },
                            enabled = !vm.isBuilding && !vm.isPreparingAddons
                        )
                        if (opts.patchVbmeta) {
                            Text(
                                text = stringResource(R.string.vbmeta_mode_label),
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelLarge
                            )
                            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                                VbmetaPatchMode.values().forEach { mode ->
                                    AddonRadioOption(
                                        label = stringResource(
                                            when (mode) {
                                                VbmetaPatchMode.VERITY -> R.string.vbmeta_mode_verity
                                                VbmetaPatchMode.VERIFICATION -> R.string.vbmeta_mode_verification
                                                VbmetaPatchMode.BOTH -> R.string.vbmeta_mode_both
                                            }
                                        ),
                                        selected = opts.vbmetaPatchMode == mode,
                                        enabled = !vm.isBuilding && !vm.isPreparingAddons
                                    ) {
                                        vm.updateOptions(opts.copy(vbmetaPatchMode = mode))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.maintainer_label),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            item {
                val opts = vm.options
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    )
                ) {
                    OutlinedTextField(
                        value = opts.maintainer,
                        onValueChange = vm::updateMaintainer,
                        enabled = !vm.isBuilding && !vm.isPreparingAddons,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        supportingText = {
                            Text(stringResource(R.string.maintainer_restrictions))
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii)
                    )
                }
            }

        }
    }
}

@Composable
private fun AddonRadioOption(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick, enabled = enabled)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun BuildOptionChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .height(40.dp)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick
            ),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest
        },
        contentColor = if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ZipSelectorCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    isSelected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    ElevatedCard(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = if (isSelected)
                MaterialTheme.colorScheme.secondaryContainer
            else
                MaterialTheme.colorScheme.surfaceContainer
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isSelected)
                    MaterialTheme.colorScheme.onSecondaryContainer
                else
                    MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Icon(
                imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.FolderOpen,
                contentDescription = null,
                tint = if (isSelected)
                    MaterialTheme.colorScheme.primary
                else
                    MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DialogTitle(text: String) {
    DialogBlurBehind()
    Text(text)
}

@Composable
private fun DialogBlurBehind() {
    val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
    val blurRadius = with(LocalDensity.current) { 28.dp.roundToPx() }
    DisposableEffect(dialogWindow, blurRadius) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && dialogWindow != null) {
            val originalAttributes = dialogWindow.attributes
            val originallyBlurred =
                originalAttributes.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND != 0
            dialogWindow.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            dialogWindow.attributes = dialogWindow.attributes.apply {
                this.blurBehindRadius = blurRadius
            }
            onDispose {
                dialogWindow.attributes = dialogWindow.attributes.apply {
                    blurBehindRadius = originalAttributes.blurBehindRadius
                }
                if (!originallyBlurred) {
                    dialogWindow.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                }
            }
        } else {
            onDispose {}
        }
    }
}

@Composable
private fun PatchSwitchRow(
    title: String,
    desc: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = desc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}
