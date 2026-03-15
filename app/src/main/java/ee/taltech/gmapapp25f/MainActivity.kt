package ee.taltech.gmapapp25f

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.location.Location
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.ViewModelProvider
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.PermissionStatus
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import com.google.android.gms.location.LocationServices
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.MapsInitializer
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.BitmapDescriptor
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import ee.taltech.gmapapp25f.ui.theme.GMapApp25fTheme
import kotlinx.coroutines.flow.collect
import androidx.core.content.ContextCompat
import kotlin.math.roundToInt
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val vm by viewModels<LocationViewModel> {
        ViewModelProvider.AndroidViewModelFactory.getInstance(application)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        createNotificationChannel()


        setContent {
            GMapApp25fTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    PermissionCheckView(
                        vm = vm,
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE)
                as NotificationManager
            val existing = notificationManager.getNotificationChannel(
                AppConstants.NOTIFICATION_CHANNEL_ID
            )
            if (existing != null) {
                return
            }
            val channel = NotificationChannel(
                AppConstants.NOTIFICATION_CHANNEL_ID,
                "Tracking",
                NotificationManager.IMPORTANCE_HIGH
            )
            channel.description = "Tracking updates"
            channel.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            channel.setSound(null, null)
            channel.setShowBadge(false)
            notificationManager.createNotificationChannel(channel)
        }
    }
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun PermissionCheckView(vm: LocationViewModel, modifier: Modifier = Modifier) {
    Log.d("MainActivity", "PermissionCheckView")

    val context = LocalContext.current
    var hasRequestedLocationPermission by rememberSaveable { mutableStateOf(false) }
    var hasRequestedNotificationPermission by rememberSaveable { mutableStateOf(false) }

    val locationPermissions = listOf(
        android.Manifest.permission.ACCESS_FINE_LOCATION,
        android.Manifest.permission.ACCESS_COARSE_LOCATION
    )
    val notificationPermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        listOf(android.Manifest.permission.POST_NOTIFICATIONS)
    } else {
        emptyList()
    }
    val permissionStates = rememberMultiplePermissionsState(
        locationPermissions + notificationPermissions
    )

    val hasLocationPermission = permissionStates.permissions.any { permission ->
        permission.permission in locationPermissions &&
            permission.status is PermissionStatus.Granted
    }
    val hasNotificationPermission = if (notificationPermissions.isEmpty()) {
        true
    } else {
        permissionStates.permissions.any { permission ->
            permission.permission in notificationPermissions &&
                permission.status is PermissionStatus.Granted
        }
    }
    val shouldShowLocationRationale = permissionStates.permissions.any { permission ->
        permission.permission in locationPermissions &&
            permission.status is PermissionStatus.Denied &&
            (permission.status as PermissionStatus.Denied).shouldShowRationale
    }
    val shouldShowNotificationRationale = permissionStates.permissions.any { permission ->
        permission.permission in notificationPermissions &&
            permission.status is PermissionStatus.Denied &&
            (permission.status as PermissionStatus.Denied).shouldShowRationale
    }

    if (!hasLocationPermission) {
        if (shouldShowLocationRationale) {
            PermissionRequestContent(
                modifier = modifier,
                message = "Location permission is required to show your position on the map.",
                primaryButtonText = "Grant location permission",
                onPrimaryClick = {
                    hasRequestedLocationPermission = true
                    permissionStates.launchMultiplePermissionRequest()
                }
            )
        } else {
            val message = if (hasRequestedLocationPermission) {
                "Location permission was denied or revoked. Enable it in Settings to continue."
            } else {
                "Location permission is required to show the map."
            }
            val primaryButtonText = if (hasRequestedLocationPermission) {
                "Open Settings"
            } else {
                "Grant location permission"
            }
            PermissionRequestContent(
                modifier = modifier,
                message = message,
                primaryButtonText = primaryButtonText,
                onPrimaryClick = {
                    if (hasRequestedLocationPermission) {
                        openAppSettings(context)
                    } else {
                        hasRequestedLocationPermission = true
                        permissionStates.launchMultiplePermissionRequest()
                    }
                }
            )
        }
        return
    }

    if (!hasNotificationPermission) {
        if (shouldShowNotificationRationale) {
            PermissionRequestContent(
                modifier = modifier,
                message = "Notification permission is required for background tracking.",
                primaryButtonText = "Grant notification permission",
                onPrimaryClick = {
                    hasRequestedNotificationPermission = true
                    permissionStates.launchMultiplePermissionRequest()
                }
            )
        } else {
            val message = if (hasRequestedNotificationPermission) {
                "Notification permission was denied. Enable it in Settings to see tracking updates."
            } else {
                "Notification permission is required for tracking updates."
            }
            val primaryButtonText = if (hasRequestedNotificationPermission) {
                "Open Settings"
            } else {
                "Grant notification permission"
            }
            PermissionRequestContent(
                modifier = modifier,
                message = message,
                primaryButtonText = primaryButtonText,
                onPrimaryClick = {
                    if (hasRequestedNotificationPermission) {
                        openAppSettings(context)
                    } else {
                        hasRequestedNotificationPermission = true
                        permissionStates.launchMultiplePermissionRequest()
                    }
                }
            )
        }
        return
    }

    val authState by vm.authState.collectAsState()
    if (!authState.isAuthenticated && !authState.isGuest) {
        AuthScreen(
            modifier = modifier,
            authState = authState,
            onLogin = vm::login,
            onRegister = vm::register,
            onContinueOffline = vm::continueOffline
        )
        return
    }

    // launch the service, has 5 sec to turn into fg service
    //val context = LocalContext.current
    //val serviceIntent = Intent(context.applicationContext, LocationService::class.java)
    //context.startForegroundService(serviceIntent)

    MapView(vm, authState, modifier)
}

@SuppressLint("MissingPermission")
@Composable
fun MapView(vm: LocationViewModel, authState: AuthUiState, modifier: Modifier = Modifier) {
    Log.d("MainActivity", "MapView called")

    //val defaultLocation = LatLng(59.39554842790086, 24.66412190495401)
    val defaultLocation = LatLng(64.86391639372523, -18.0357436126989)

    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(defaultLocation, 10f)
    }

    var isMapLoaded by remember { mutableStateOf(false) }

    var mapLocation by remember { mutableStateOf<LatLng?>(null) }
    var showStopDialog by rememberSaveable { mutableStateOf(false) }
    var isHistoryMode by rememberSaveable { mutableStateOf(false) }
    var renameSessionId by rememberSaveable { mutableStateOf<Long?>(null) }
    var renameText by rememberSaveable { mutableStateOf("") }
    var optionsExpanded by rememberSaveable { mutableStateOf(false) }
    var followHeading by rememberSaveable { mutableStateOf(false) }
    var followPosition by rememberSaveable { mutableStateOf(true) }
    var showPaceSettings by rememberSaveable { mutableStateOf(false) }

    val uiState by vm.uiState.collectAsState()
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val context = LocalContext.current
    val fusedLocationClient = remember {
        LocationServices.getFusedLocationProviderClient(context)
    }
    var mapsInitialized by remember { mutableStateOf(false) }
    val currentMarkerIcon = remember(mapsInitialized) {
        if (mapsInitialized) {
            bitmapDescriptorFromDrawable(context, R.drawable.ic_marker_waypoint)
        } else {
            null
        }
    }
    val checkpointMarkerIcon = remember(mapsInitialized) {
        if (mapsInitialized) {
            bitmapDescriptorFromDrawable(context, R.drawable.ic_marker_checkpoint)
        } else {
            null
        }
    }
    val waypointMarkerIcon = remember(mapsInitialized) {
        if (mapsInitialized) {
            bitmapDescriptorFromDrawable(context, R.drawable.ic_marker_current)
        } else {
            null
        }
    }

    LaunchedEffect(Unit) {
        MapsInitializer.initialize(context.applicationContext)
        mapsInitialized = true
    }

    LaunchedEffect(Unit) {
        vm.gpxExportEvents.collect { event ->
            when (event) {
                is GpxExportEvent.Success -> {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/gpx+xml"
                        putExtra(Intent.EXTRA_STREAM, event.uri)
                        putExtra(Intent.EXTRA_SUBJECT, event.sessionName)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(shareIntent, "Share GPX"))
                }

                is GpxExportEvent.Failure -> {
                    Toast.makeText(context, event.message, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        fusedLocationClient.locationAvailability.addOnSuccessListener { locationAvailability ->
            Log.d("MainActivity", "locationAvailability received $locationAvailability")
        }
    }

    LaunchedEffect(isMapLoaded, isHistoryMode) {
        if (!isMapLoaded || isHistoryMode) {
            return@LaunchedEffect
        }
        fusedLocationClient.lastLocation.addOnSuccessListener { lastLocation ->
            Log.d("MainActivity", "lastLocation received $lastLocation")
            if (lastLocation != null) {
                mapLocation = LatLng(
                    lastLocation.latitude,
                    lastLocation.longitude
                )
            }
        }
    }

    val currentLatLng = uiState.currentLocation?.let { location ->
        LatLng(location.latitude, location.longitude)
    }
    LaunchedEffect(currentLatLng) {
        if (!isHistoryMode && currentLatLng != null) {
            mapLocation = currentLatLng
        }
    }

    val activeTrackPoints = if (isHistoryMode) {
        uiState.selectedSessionTrack
    } else {
        uiState.trackPoints
    }
    val trackSegments = remember(activeTrackPoints) {
        buildTrackSegments(activeTrackPoints)
    }
    val paceLegendItems = remember(uiState.paceSettings) {
        buildPaceLegendItems(uiState.paceSettings)
    }

    LaunchedEffect(isHistoryMode, activeTrackPoints) {
        if (isHistoryMode && activeTrackPoints.isNotEmpty()) {
            mapLocation = activeTrackPoints.last().toLatLng()
        }
    }

    LaunchedEffect(isHistoryMode, uiState.sessions) {
        if (isHistoryMode && uiState.selectedSessionId == null && uiState.sessions.isNotEmpty()) {
            vm.selectSession(uiState.sessions.first().id)
        }
    }

    val markerState = remember { MarkerState(position = defaultLocation) }
    LaunchedEffect(mapLocation, isMapLoaded, followPosition, isHistoryMode) {
        val target = mapLocation ?: return@LaunchedEffect
        markerState.position = target
        if (isMapLoaded && followPosition && !isHistoryMode) {
            cameraPositionState.move(CameraUpdateFactory.newLatLng(target))
        }
    }

    val mapContent: @Composable (Modifier) -> Unit = { mapModifier ->
        Box(modifier = mapModifier) {
            GoogleMap(
                modifier = Modifier.fillMaxSize(),
                cameraPositionState = cameraPositionState,
                onMapLoaded = { isMapLoaded = true }
            ) {
                val heading = uiState.compassHeadingDegrees
                if (!isHistoryMode && mapLocation != null) {
                    Marker(
                        state = markerState,
                        title = "Current location",
                        icon = currentMarkerIcon,
                        anchor = Offset(0.5f, 0.5f),
                        flat = true,
                        rotation = heading ?: 0f
                    )
                }
                trackSegments.forEach { segment ->
                    Polyline(
                        points = listOf(segment.start, segment.end),
                        color = paceToColor(segment.speedMps, uiState.paceSettings),
                        width = 8f
                    )
                }
                val checkpoints = if (isHistoryMode) {
                    uiState.selectedSessionCheckpoints
                } else {
                    uiState.checkpoints
                }
                checkpoints.forEach { checkpoint ->
                    Marker(
                        state = MarkerState(
                            position = LatLng(checkpoint.latitude, checkpoint.longitude)
                        ),
                        title = "Checkpoint",
                        icon = checkpointMarkerIcon,
                        anchor = Offset(0.5f, 0.5f)
                    )
                }
                if (!isHistoryMode) {
                    uiState.waypoint?.let { waypoint ->
                        Marker(
                            state = MarkerState(position = waypoint.toLatLng()),
                            title = "Waypoint",
                            icon = waypointMarkerIcon,
                            anchor = Offset(0.5f, 0.5f)
                        )
                    }
                }
            }
            if (!isMapLoaded) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
            val heading = uiState.compassHeadingDegrees
            if (uiState.isCompassEnabled && heading != null) {
                CompassIndicator(
                    headingDegrees = heading,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                )
            }
            PaceLegendCard(
                items = paceLegendItems,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
            )
        }
    }

    LaunchedEffect(followHeading, uiState.compassHeadingDegrees, isMapLoaded) {
        if (!followHeading || !isMapLoaded) {
            return@LaunchedEffect
        }
        val heading = uiState.compassHeadingDegrees ?: return@LaunchedEffect
        val position = cameraPositionState.position
        val updated = CameraPosition.Builder(position).bearing(heading).build()
        cameraPositionState.move(CameraUpdateFactory.newCameraPosition(updated))
    }

    if (isLandscape) {
        Row(modifier = modifier.fillMaxSize()) {
            TopControlBar(
                isHistoryMode = isHistoryMode,
                isCompassEnabled = uiState.isCompassEnabled,
                followHeading = followHeading,
                followPosition = followPosition,
                syncIntervalLabel = formatIntervalLabel(uiState.syncIntervalMs),
                gpsIntervalLabel = formatIntervalLabel(uiState.gpsUpdateIntervalMs),
                logoutLabel = if (authState.isGuest) "Sign in" else "Logout",
                onNorthUp = {
                    followHeading = false
                    val position = cameraPositionState.position
                    val updated = CameraPosition.Builder(position).bearing(0f).build()
                    cameraPositionState.move(CameraUpdateFactory.newCameraPosition(updated))
                },
                onReset = {
                    val target = if (isHistoryMode) {
                        activeTrackPoints.lastOrNull()?.toLatLng() ?: mapLocation
                    } else {
                        mapLocation
                    } ?: defaultLocation
                    cameraPositionState.move(CameraUpdateFactory.newLatLngZoom(target, 16f))
                },
                onToggleCompass = { vm.setCompassEnabled(!uiState.isCompassEnabled) },
                optionsExpanded = optionsExpanded,
                onOptionsToggle = { optionsExpanded = !optionsExpanded },
                onOptionsDismiss = { optionsExpanded = false },
                onToggleFollowHeading = { followHeading = !followHeading },
                onToggleFollowPosition = { followPosition = !followPosition },
                onCycleSyncInterval = {
                    val next = nextInterval(uiState.syncIntervalMs, SYNC_INTERVAL_OPTIONS)
                    vm.setSyncIntervalMs(next)
                },
                onCycleGpsInterval = {
                    val next = nextInterval(uiState.gpsUpdateIntervalMs, GPS_INTERVAL_OPTIONS)
                    vm.setGpsUpdateIntervalMs(next)
                },
                onLogout = { vm.logout() },
                onPaceSettings = { showPaceSettings = true },
                onSelectTrack = { isHistoryMode = false },
                onSelectHistory = { isHistoryMode = true },
                modifier = Modifier
                    .widthIn(min = 100.dp, max = 160.dp)
                    .fillMaxHeight(),
                isLandscape = true
            )
            VerticalDivider()
            mapContent(Modifier.weight(1f).fillMaxHeight())
            VerticalDivider()
            if (!isHistoryMode) {
                TrackingStatsBar(
                    isTracking = uiState.isTracking,
                    stats = uiState.stats,
                    onStart = { vm.startTracking() },
                    onStop = { showStopDialog = true },
                    onAddCheckpoint = { vm.addCheckpoint() },
                    onAddWaypoint = { vm.addWaypoint() },
                    modifier = Modifier
                        .widthIn(min = 200.dp, max = 260.dp)
                        .fillMaxHeight(),
                    isLandscape = true
                )
            } else {
                HistoryPanel(
                    modifier = Modifier
                        .widthIn(min = 200.dp, max = 260.dp)
                        .fillMaxHeight(),
                    sessions = uiState.sessions,
                    selectedSessionId = uiState.selectedSessionId,
                    isTracking = uiState.isTracking,
                    onSelect = { vm.selectSession(it) },
                    onRename = {
                        renameSessionId = it
                        val session = uiState.sessions.firstOrNull { item -> item.id == it }
                        renameText = session?.name.orEmpty()
                    },
                    onDelete = { vm.deleteSession(it) },
                    onExport = { vm.exportSessionGpx(it) },
                    onResume = {
                        isHistoryMode = false
                        vm.resumeSession(it)
                    }
                )
            }
        }
    } else {
        Column(modifier = modifier.fillMaxSize()) {
            TopControlBar(
                isHistoryMode = isHistoryMode,
                isCompassEnabled = uiState.isCompassEnabled,
                followHeading = followHeading,
                followPosition = followPosition,
                syncIntervalLabel = formatIntervalLabel(uiState.syncIntervalMs),
                gpsIntervalLabel = formatIntervalLabel(uiState.gpsUpdateIntervalMs),
                logoutLabel = if (authState.isGuest) "Sign in" else "Logout",
                onNorthUp = {
                    followHeading = false
                    val position = cameraPositionState.position
                    val updated = CameraPosition.Builder(position).bearing(0f).build()
                    cameraPositionState.move(CameraUpdateFactory.newCameraPosition(updated))
                },
                onReset = {
                    val target = if (isHistoryMode) {
                        activeTrackPoints.lastOrNull()?.toLatLng() ?: mapLocation
                    } else {
                        mapLocation
                    } ?: defaultLocation
                    cameraPositionState.move(CameraUpdateFactory.newLatLngZoom(target, 16f))
                },
                onToggleCompass = { vm.setCompassEnabled(!uiState.isCompassEnabled) },
                optionsExpanded = optionsExpanded,
                onOptionsToggle = { optionsExpanded = !optionsExpanded },
                onOptionsDismiss = { optionsExpanded = false },
                onToggleFollowHeading = { followHeading = !followHeading },
                onToggleFollowPosition = { followPosition = !followPosition },
                onCycleSyncInterval = {
                    val next = nextInterval(uiState.syncIntervalMs, SYNC_INTERVAL_OPTIONS)
                    vm.setSyncIntervalMs(next)
                },
                onCycleGpsInterval = {
                    val next = nextInterval(uiState.gpsUpdateIntervalMs, GPS_INTERVAL_OPTIONS)
                    vm.setGpsUpdateIntervalMs(next)
                },
                onLogout = { vm.logout() },
                onPaceSettings = { showPaceSettings = true },
                onSelectTrack = { isHistoryMode = false },
                onSelectHistory = { isHistoryMode = true },
                modifier = Modifier.fillMaxWidth(),
                isLandscape = false
            )
            mapContent(Modifier.weight(1f).fillMaxWidth())
            if (!isHistoryMode) {
                TrackingStatsBar(
                    isTracking = uiState.isTracking,
                    stats = uiState.stats,
                    onStart = { vm.startTracking() },
                    onStop = { showStopDialog = true },
                    onAddCheckpoint = { vm.addCheckpoint() },
                    onAddWaypoint = { vm.addWaypoint() },
                    modifier = Modifier.fillMaxWidth(),
                    isLandscape = false
                )
            } else {
                HistoryPanel(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp),
                    sessions = uiState.sessions,
                    selectedSessionId = uiState.selectedSessionId,
                    isTracking = uiState.isTracking,
                    onSelect = { vm.selectSession(it) },
                    onRename = {
                        renameSessionId = it
                        val session = uiState.sessions.firstOrNull { item -> item.id == it }
                        renameText = session?.name.orEmpty()
                    },
                    onDelete = { vm.deleteSession(it) },
                    onExport = { vm.exportSessionGpx(it) },
                    onResume = {
                        isHistoryMode = false
                        vm.resumeSession(it)
                    }
                )
            }
        }
    }
        if (showStopDialog) {
            AlertDialog(
                onDismissRequest = { showStopDialog = false },
                title = { Text(text = "Stop session?") },
                text = { Text(text = "Your current tracking session will be stopped.") },
                confirmButton = {
                    TextButton(onClick = {
                        showStopDialog = false
                        vm.stopTracking()
                    }) {
                        Text(text = "Stop")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showStopDialog = false }) {
                        Text(text = "Cancel")
                    }
                }
            )
        }
        if (renameSessionId != null) {
            AlertDialog(
                onDismissRequest = { renameSessionId = null },
                title = { Text(text = "Rename session") },
                text = {
                    TextField(
                        value = renameText,
                        onValueChange = { renameText = it },
                        singleLine = true
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        val sessionId = renameSessionId
                        if (sessionId != null) {
                            vm.renameSession(sessionId, renameText)
                        }
                        renameSessionId = null
                    }) {
                        Text(text = "Save")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { renameSessionId = null }) {
                        Text(text = "Cancel")
                    }
                }
            )
        }
        if (showPaceSettings) {
            PaceSettingsDialog(
                settings = uiState.paceSettings,
                onDismiss = { showPaceSettings = false },
                onFastMaxChange = vm::setPaceFastMax,
                onModerateMaxChange = vm::setPaceModerateMax,
                onEasyMaxChange = vm::setPaceEasyMax
            )
        }
    }

@Composable
private fun TopControlBar(
    isHistoryMode: Boolean,
    isCompassEnabled: Boolean,
    followHeading: Boolean,
    followPosition: Boolean,
    syncIntervalLabel: String,
    gpsIntervalLabel: String,
    logoutLabel: String,
    onNorthUp: () -> Unit,
    onReset: () -> Unit,
    onToggleCompass: () -> Unit,
    optionsExpanded: Boolean,
    onOptionsToggle: () -> Unit,
    onOptionsDismiss: () -> Unit,
    onToggleFollowHeading: () -> Unit,
    onToggleFollowPosition: () -> Unit,
    onCycleSyncInterval: () -> Unit,
    onCycleGpsInterval: () -> Unit,
    onLogout: () -> Unit,
    onPaceSettings: () -> Unit,
    onSelectTrack: () -> Unit,
    onSelectHistory: () -> Unit,
    modifier: Modifier = Modifier,
    isLandscape: Boolean
) {
    val followHeadingLabel = if (followHeading) {
        "Follow heading (on)"
    } else {
        "Follow heading"
    }
    val followPositionLabel = if (followPosition) {
        "Follow position (on)"
    } else {
        "Follow position"
    }
    val compassTint = if (isCompassEnabled) Color(0xFF1E88E5) else Color.Unspecified

    if (isLandscape) {
        Column(
            modifier = modifier
                .background(Color(0xFFF7F7F7))
                .padding(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.weight(1f))
            IconButton(onClick = onNorthUp) {
                Icon(
                    painter = painterResource(android.R.drawable.ic_menu_compass),
                    contentDescription = "North-Up"
                )
            }
            IconButton(onClick = onReset) {
                Icon(
                    painter = painterResource(android.R.drawable.ic_menu_revert),
                    contentDescription = "Reset"
                )
            }
            IconButton(onClick = onToggleCompass) {
                Icon(
                    painter = painterResource(android.R.drawable.ic_menu_mylocation),
                    contentDescription = "Compass",
                    tint = compassTint
                )
            }
            Box {
                IconButton(onClick = onOptionsToggle) {
                    Icon(
                        painter = painterResource(android.R.drawable.ic_menu_manage),
                        contentDescription = "Options"
                    )
                }
                DropdownMenu(
                    expanded = optionsExpanded,
                    onDismissRequest = onOptionsDismiss
                ) {
                    DropdownMenuItem(
                        text = { Text(text = followHeadingLabel) },
                        onClick = {
                            onOptionsDismiss()
                            onToggleFollowHeading()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(text = followPositionLabel) },
                        onClick = {
                            onOptionsDismiss()
                            onToggleFollowPosition()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(text = "Sync interval: $syncIntervalLabel") },
                        onClick = {
                            onOptionsDismiss()
                            onCycleSyncInterval()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(text = "GPS interval: $gpsIntervalLabel") },
                        onClick = {
                            onOptionsDismiss()
                            onCycleGpsInterval()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(text = logoutLabel) },
                        onClick = {
                            onOptionsDismiss()
                            onLogout()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(text = "Pace ranges") },
                        onClick = {
                            onOptionsDismiss()
                            onPaceSettings()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(text = "Track") },
                        onClick = {
                            onOptionsDismiss()
                            if (isHistoryMode) {
                                onSelectTrack()
                            }
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(text = "History") },
                        onClick = {
                            onOptionsDismiss()
                            if (!isHistoryMode) {
                                onSelectHistory()
                            }
                        }
                    )
                }
            }
            Spacer(modifier = Modifier.weight(1f))
        }
    } else {
        Column(modifier = modifier) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFF7F7F7))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onNorthUp) {
                    Icon(
                        painter = painterResource(android.R.drawable.ic_menu_compass),
                        contentDescription = "North-Up"
                    )
                }
                IconButton(onClick = onReset) {
                    Icon(
                        painter = painterResource(android.R.drawable.ic_menu_revert),
                        contentDescription = "Reset"
                    )
                }
                IconButton(onClick = onToggleCompass) {
                    Icon(
                        painter = painterResource(android.R.drawable.ic_menu_mylocation),
                        contentDescription = "Compass",
                        tint = compassTint
                    )
                }
                Box {
                    IconButton(onClick = onOptionsToggle) {
                        Icon(
                            painter = painterResource(android.R.drawable.ic_menu_manage),
                            contentDescription = "Options"
                        )
                    }
                    DropdownMenu(
                        expanded = optionsExpanded,
                        onDismissRequest = onOptionsDismiss
                    ) {
                        DropdownMenuItem(
                            text = { Text(text = followHeadingLabel) },
                            onClick = {
                                onOptionsDismiss()
                                onToggleFollowHeading()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(text = followPositionLabel) },
                            onClick = {
                                onOptionsDismiss()
                                onToggleFollowPosition()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(text = "Sync interval: $syncIntervalLabel") },
                            onClick = {
                                onOptionsDismiss()
                                onCycleSyncInterval()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(text = "GPS interval: $gpsIntervalLabel") },
                            onClick = {
                                onOptionsDismiss()
                                onCycleGpsInterval()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(text = logoutLabel) },
                            onClick = {
                                onOptionsDismiss()
                                onLogout()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(text = "Pace ranges") },
                            onClick = {
                                onOptionsDismiss()
                                onPaceSettings()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(text = "Track") },
                            onClick = {
                                onOptionsDismiss()
                                if (isHistoryMode) {
                                    onSelectTrack()
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(text = "History") },
                            onClick = {
                                onOptionsDismiss()
                                if (!isHistoryMode) {
                                    onSelectHistory()
                                }
                            }
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color(0xFFBDBDBD))
            )
        }
    }
}

@Composable
private fun HistoryPanel(
    modifier: Modifier,
    sessions: List<SessionSummary>,
    selectedSessionId: Long?,
    isTracking: Boolean,
    onSelect: (Long) -> Unit,
    onRename: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onExport: (Long) -> Unit,
    onResume: (Long) -> Unit
) {
    Column(
        modifier = modifier
            .background(Color(0xFFF7F7F7))
            .padding(8.dp)
    ) {
        Text(text = "Sessions", fontWeight = FontWeight.SemiBold)
        Spacer(modifier = Modifier.height(8.dp))
        if (sessions.isEmpty()) {
            Text(text = "No sessions yet")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(sessions, key = { it.id }) { session ->
                    val isSelected = session.id == selectedSessionId
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (isSelected) {
                                    Color(0xFFE0F2F1)
                                } else {
                                    Color.Transparent
                                }
                            )
                            .clickable { onSelect(session.id) }
                            .padding(8.dp)
                    ) {
                        Text(text = session.name, fontWeight = FontWeight.Medium)
                        Text(text = formatSessionTime(session.startTimeMs), fontSize = 12.sp)
                        Text(
                            text = "Distance: ${formatDistance(session.totalDistanceMeters)}",
                            fontSize = 12.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val canResume = session.endTimeMs == null && !isTracking
                            TextButton(
                                onClick = { onResume(session.id) },
                                enabled = canResume
                            ) {
                                Text(text = "Resume")
                            }
                            TextButton(onClick = { onRename(session.id) }) {
                                Text(text = "Rename")
                            }
                            TextButton(onClick = { onDelete(session.id) }) {
                                Text(text = "Delete")
                            }
                        }
                        TextButton(onClick = { onExport(session.id) }) {
                            Text(text = "Export GPX")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompassIndicator(headingDegrees: Float, modifier: Modifier = Modifier) {
    val normalized = ((headingDegrees % 360f) + 360f) % 360f
    Box(
        modifier = modifier
            .size(72.dp)
            .background(Color(0xCCFFFFFF), CircleShape)
            .border(1.dp, Color(0xFF424242), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "N",
            fontSize = 12.sp,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 6.dp)
        )
        Text(
            text = "${normalized.roundToInt()} deg",
            fontSize = 10.sp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 6.dp)
        )
        Canvas(
            modifier = Modifier
                .size(32.dp)
                .graphicsLayer(rotationZ = -headingDegrees)
        ) {
            val width = size.width
            val height = size.height
            val path = Path().apply {
                moveTo(width / 2f, 0f)
                lineTo(width, height)
                lineTo(width / 2f, height * 0.7f)
                lineTo(0f, height)
                close()
            }
            drawPath(path, color = Color(0xFFD32F2F))
        }
    }
}

@Composable
private fun TrackingStatsBar(
    isTracking: Boolean,
    stats: TrackingStats,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onAddCheckpoint: () -> Unit,
    onAddWaypoint: () -> Unit,
    modifier: Modifier = Modifier,
    isLandscape: Boolean
) {
    val overallColor = Color(0xFF1E88E5)
    val checkpointColor = Color(0xFF00897B)
    val waypointColor = Color(0xFFF4511E)

    Column(
        modifier = modifier
            .background(Color(0xFFF7F7F7))
            .then(if (isLandscape) Modifier.fillMaxHeight() else Modifier.fillMaxWidth())
    ) {
        if (!isLandscape) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color(0xFFBDBDBD))
            )
        }
        if (isLandscape) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .padding(1.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Spacer(modifier = Modifier.weight(1f))
                StatsSectionColumn(
                    title = "Overall",
                    accentColor = overallColor,
                    buttonLabel = if (isTracking) "Stop" else "Start",
                    buttonIconRes = if (isTracking) {
                        android.R.drawable.ic_media_pause
                    } else {
                        android.R.drawable.ic_media_play
                    },
                    buttonEnabled = true,
                    onButtonClick = if (isTracking) onStop else onStart,
                    row1Label = "Distance",
                    row1Value = formatMetersValue(stats.overallDistanceMeters),
                    row2Label = "Duration",
                    row2Value = formatDuration(stats.overallDurationMs),
                    row3Label = "Avg speed",
                    row3Value = formatPaceShort(stats.overallPaceSecondsPerKm),
                    modifier = Modifier.fillMaxWidth(),
                    isCompact = true
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp)
                        .height(1.dp)
                        .background(Color(0xFFBDBDBD))
                )
                StatsSectionColumn(
                    title = "Checkpoint",
                    accentColor = checkpointColor,
                    buttonLabel = "Add CP",
                    buttonIconRes = android.R.drawable.ic_input_add,
                    buttonEnabled = isTracking,
                    onButtonClick = onAddCheckpoint,
                    row1Label = "Distance",
                    row1Value = formatMetersValue(stats.checkpointDistanceMeters),
                    row2Label = "Direct",
                    row2Value = formatMetersOptional(stats.checkpointDirectDistanceMeters),
                    row3Label = "Avg speed",
                    row3Value = formatPaceShort(stats.checkpointPaceSecondsPerKm),
                    modifier = Modifier.fillMaxWidth(),
                    isCompact = true
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp)
                        .height(1.dp)
                        .background(Color(0xFFBDBDBD))
                )
                StatsSectionColumn(
                    title = "Waypoint",
                    accentColor = waypointColor,
                    buttonLabel = "Add WP",
                    buttonIconRes = android.R.drawable.ic_menu_mylocation,
                    buttonEnabled = isTracking,
                    onButtonClick = onAddWaypoint,
                    row1Label = "Distance",
                    row1Value = formatMetersValue(stats.waypointDistanceMeters),
                    row2Label = "Direct",
                    row2Value = formatMetersOptional(stats.waypointDirectDistanceMeters),
                    row3Label = "Avg speed",
                    row3Value = formatPaceShort(stats.waypointPaceSecondsPerKm),
                    modifier = Modifier.fillMaxWidth(),
                    isCompact = true
                )
                Spacer(modifier = Modifier.weight(1f))
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp)
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                StatsSectionColumn(
                    title = "Overall",
                    accentColor = overallColor,
                    buttonLabel = if (isTracking) "Stop" else "Start",
                    buttonIconRes = if (isTracking) {
                        android.R.drawable.ic_media_pause
                    } else {
                        android.R.drawable.ic_media_play
                    },
                    buttonEnabled = true,
                    onButtonClick = if (isTracking) onStop else onStart,
                    row1Label = "Distance",
                    row1Value = formatMetersValue(stats.overallDistanceMeters),
                    row2Label = "Duration",
                    row2Value = formatDuration(stats.overallDurationMs),
                    row3Label = "Avg speed",
                    row3Value = formatPaceShort(stats.overallPaceSecondsPerKm),
                    modifier = Modifier.weight(1f)
                )
                VerticalDivider()
                StatsSectionColumn(
                    title = "Checkpoint",
                    accentColor = checkpointColor,
                    buttonLabel = "Add CP",
                    buttonIconRes = android.R.drawable.ic_input_add,
                    buttonEnabled = isTracking,
                    onButtonClick = onAddCheckpoint,
                    row1Label = "Distance",
                    row1Value = formatMetersValue(stats.checkpointDistanceMeters),
                    row2Label = "Direct",
                    row2Value = formatMetersOptional(stats.checkpointDirectDistanceMeters),
                    row3Label = "Avg speed",
                    row3Value = formatPaceShort(stats.checkpointPaceSecondsPerKm),
                    modifier = Modifier.weight(1f)
                )
                VerticalDivider()
                StatsSectionColumn(
                    title = "Waypoint",
                    accentColor = waypointColor,
                    buttonLabel = "Add WP",
                    buttonIconRes = android.R.drawable.ic_menu_mylocation,
                    buttonEnabled = isTracking,
                    onButtonClick = onAddWaypoint,
                    row1Label = "Distance",
                    row1Value = formatMetersValue(stats.waypointDistanceMeters),
                    row2Label = "Direct",
                    row2Value = formatMetersOptional(stats.waypointDirectDistanceMeters),
                    row3Label = "Avg speed",
                    row3Value = formatPaceShort(stats.waypointPaceSecondsPerKm),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun StatsSectionColumn(
    title: String,
    accentColor: Color,
    buttonLabel: String,
    buttonIconRes: Int,
    buttonEnabled: Boolean,
    onButtonClick: () -> Unit,
    row1Label: String,
    row1Value: String,
    row2Label: String,
    row2Value: String,
    row3Label: String,
    row3Value: String,
    modifier: Modifier = Modifier,
    isCompact: Boolean = false
) {
    val compactScale = 0.75f
    fun scaleDp(value: Float): androidx.compose.ui.unit.Dp {
        return (value * compactScale).dp
    }
    fun scaleSp(value: Float): androidx.compose.ui.unit.TextUnit {
        return (value * compactScale).sp
    }
    val titleFontSize = if (isCompact) scaleSp(11f) else 11.sp
    val buttonTextSize = if (isCompact) scaleSp(12f) else 12.sp
    val iconSize = if (isCompact) scaleDp(20f) else 20.dp
    val buttonPadding = if (isCompact) {
        PaddingValues(horizontal = scaleDp(8f), vertical = scaleDp(6f))
    } else {
        PaddingValues(horizontal = 8.dp, vertical = 6.dp)
    }
    val sectionSpacing = if (isCompact) scaleDp(6f) else 6.dp
    val rowSpacing = if (isCompact) scaleDp(8f) else 8.dp
    val statLabelSize = if (isCompact) scaleSp(11f) else 11.sp
    val statValueSize = if (isCompact) scaleSp(12f) else 12.sp
    val buttonSpacer = if (isCompact) scaleDp(4f) else 4.dp

    Column(
        modifier = modifier.padding(horizontal = if (isCompact) scaleDp(6f) else 6.dp),
        verticalArrangement = Arrangement.spacedBy(sectionSpacing)
    ) {
        Text(
            text = title,
            fontSize = titleFontSize,
            fontWeight = FontWeight.SemiBold,
            color = accentColor
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(rowSpacing),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onButtonClick,
                enabled = buttonEnabled,
                colors = ButtonDefaults.buttonColors(
                    containerColor = accentColor,
                    contentColor = Color.White,
                    disabledContainerColor = accentColor.copy(alpha = 0.4f),
                    disabledContentColor = Color.White.copy(alpha = 0.7f)
                ),
                modifier = Modifier
                    .weight(0.45f)
                    .fillMaxHeight()
                    .then(if (isCompact) Modifier.defaultMinSize(minHeight = 0.dp) else Modifier),
                contentPadding = buttonPadding
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        painter = painterResource(buttonIconRes),
                        contentDescription = null,
                        modifier = Modifier.size(iconSize)
                    )
                    val showLabel = buttonLabel != "Start" && buttonLabel != "Stop"
                    if (showLabel) {
                        Spacer(modifier = Modifier.height(buttonSpacer))
                        Text(
                            text = buttonLabel,
                            fontSize = buttonTextSize,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
            Column(
                modifier = Modifier.weight(0.55f),
                verticalArrangement = Arrangement.spacedBy(sectionSpacing)
            ) {
                if (isCompact) {
                    Text(
                        text = "$row1Label: $row1Value",
                        fontSize = statValueSize,
                        color = accentColor
                    )
                    Text(
                        text = "$row2Label: $row2Value",
                        fontSize = statValueSize,
                        color = accentColor
                    )
                    Text(
                        text = "$row3Label: $row3Value",
                        fontSize = statValueSize,
                        color = accentColor
                    )
                } else {
                    StatValueBlock(
                        label = row1Label,
                        value = row1Value,
                        valueColor = accentColor,
                        labelFontSize = statLabelSize,
                        valueFontSize = statValueSize
                    )
                    StatValueBlock(
                        label = row2Label,
                        value = row2Value,
                        valueColor = accentColor,
                        labelFontSize = statLabelSize,
                        valueFontSize = statValueSize
                    )
                    StatValueBlock(
                        label = row3Label,
                        value = row3Value,
                        valueColor = accentColor,
                        labelFontSize = statLabelSize,
                        valueFontSize = statValueSize
                    )
                }
            }
        }
    }
}

@Composable
private fun StatValueBlock(
    label: String,
    value: String,
    valueColor: Color = Color(0xFF212121),
    labelFontSize: androidx.compose.ui.unit.TextUnit = 11.sp,
    valueFontSize: androidx.compose.ui.unit.TextUnit = 12.sp
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            fontSize = labelFontSize,
            color = Color(0xFF616161)
        )
        Text(
            text = value,
            fontSize = valueFontSize,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Start,
            color = valueColor
        )
    }
}

@Composable
private fun VerticalDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .fillMaxHeight()
            .background(Color(0xFFBDBDBD))
    )
}

private data class PaceLegendItem(
    val label: String,
    val color: Color
)

@Composable
private fun PaceLegendCard(items: List<PaceLegendItem>, modifier: Modifier = Modifier) {
    if (items.isEmpty()) {
        return
    }
    Column(
        modifier = modifier
            .background(Color(0xCCFFFFFF), RoundedCornerShape(8.dp))
            .border(1.dp, Color(0x33000000), RoundedCornerShape(8.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(text = "Pace legend", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        PaceLegendView(items = items)
    }
}

@Composable
private fun PaceLegendView(items: List<PaceLegendItem>, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items.forEach { item ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(item.color, CircleShape)
                )
                Text(text = item.label, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun PaceSettingsDialog(
    settings: PaceSettings,
    onDismiss: () -> Unit,
    onFastMaxChange: (Double) -> Unit,
    onModerateMaxChange: (Double) -> Unit,
    onEasyMaxChange: (Double) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Pace Ranges") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(text = "Pace ranges (min/km)", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                PaceControl(
                    title = "Fast up to",
                    value = settings.fastMax,
                    range = PACE_FAST_RANGE,
                    step = PACE_STEP,
                    onValueChange = onFastMaxChange
                )
                PaceControl(
                    title = "Moderate up to",
                    value = settings.moderateMax,
                    range = PACE_MODERATE_RANGE,
                    step = PACE_STEP,
                    onValueChange = onModerateMaxChange
                )
                PaceControl(
                    title = "Easy up to",
                    value = settings.easyMax,
                    range = PACE_EASY_RANGE,
                    step = PACE_STEP,
                    onValueChange = onEasyMaxChange
                )
                Text(text = "Legend", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                PaceLegendView(items = buildPaceLegendItems(settings))
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Close")
            }
        }
    )
}

@Composable
private fun PaceControl(
    title: String,
    value: Double,
    range: ClosedRange<Double>,
    step: Double,
    onValueChange: (Double) -> Unit
) {
    val steps = (((range.endInclusive - range.start) / step).toInt() - 1).coerceAtLeast(0)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = "$title ${formatPaceMinutes(value)}", fontSize = 12.sp)
        Slider(
            value = value.toFloat(),
            onValueChange = { newValue ->
                val rounded = roundToStep(newValue.toDouble(), step)
                onValueChange(rounded.coerceIn(range.start, range.endInclusive))
            },
            valueRange = range.start.toFloat()..range.endInclusive.toFloat(),
            steps = steps
        )
    }
}

@Composable
private fun PermissionRequestContent(
    modifier: Modifier,
    message: String,
    primaryButtonText: String,
    onPrimaryClick: () -> Unit
) {
    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(text = message)
        Button(onClick = onPrimaryClick) {
            Text(text = primaryButtonText)
        }
    }
}

@Composable
private fun AuthScreen(
    modifier: Modifier,
    authState: AuthUiState,
    onLogin: (String, String) -> Unit,
    onRegister: (String, String, String, String) -> Unit,
    onContinueOffline: () -> Unit
) {
    var isRegister by rememberSaveable { mutableStateOf(false) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var firstName by rememberSaveable { mutableStateOf("") }
    var lastName by rememberSaveable { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = if (isRegister) "Create account" else "Sign in",
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(16.dp))
        if (isRegister) {
            TextField(
                value = firstName,
                onValueChange = { firstName = it },
                label = { Text(text = "First name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            TextField(
                value = lastName,
                onValueChange = { lastName = it },
                label = { Text(text = "Last name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
        TextField(
            value = email,
            onValueChange = { email = it },
            label = { Text(text = "Email") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))
        TextField(
            value = password,
            onValueChange = { password = it },
            label = { Text(text = "Password") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done
            ),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(12.dp))
        authState.errorMessage?.let { message ->
            Text(text = message, color = Color(0xFFD32F2F), fontSize = 12.sp)
            Spacer(modifier = Modifier.height(8.dp))
        }
        Button(
            onClick = {
                if (isRegister) {
                    onRegister(firstName, lastName, email, password)
                } else {
                    onLogin(email, password)
                }
            },
            enabled = !authState.isLoading,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(text = if (isRegister) "Register" else "Login")
        }
        Spacer(modifier = Modifier.height(8.dp))
        TextButton(onClick = { isRegister = !isRegister }) {
            Text(
                text = if (isRegister) {
                    "Already have an account? Sign in"
                } else {
                    "Need an account? Register"
                }
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "Offline mode keeps data on this device and does not sync.",
            fontSize = 12.sp,
            color = Color(0xFF616161),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(
            onClick = onContinueOffline,
            enabled = !authState.isLoading,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(text = "Continue offline")
        }
    }
}

private fun openAppSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null)
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}

private fun formatDistance(meters: Double): String {
    return if (meters < 1000.0) {
        "${meters.roundToInt()} m"
    } else {
        String.format("%.2f km", meters / 1000.0)
    }
}

private fun formatMetersValue(meters: Double): String {
    val rounded = meters.roundToInt().coerceAtLeast(0)
    return String.format(Locale.US, "%,d", rounded).replace(",", " ")
}

private fun formatMetersOptional(meters: Double?): String {
    return if (meters == null) {
        "--"
    } else {
        formatMetersValue(meters)
    }
}

private fun formatPaceShort(secondsPerKm: Double?): String {
    if (secondsPerKm == null || secondsPerKm.isNaN() || secondsPerKm.isInfinite()) {
        return "--"
    }
    val totalSeconds = secondsPerKm.roundToInt()
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.getDefault(), "%d:%02d", minutes, seconds)
}

private fun formatPaceMinutes(minutesPerKm: Double): String {
    val totalSeconds = (minutesPerKm * 60).roundToInt()
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.getDefault(), "%d:%02d", minutes, seconds)
}

private fun roundToStep(value: Double, step: Double): Double {
    val steps = (value / step).roundToInt()
    return steps * step
}

private fun buildPaceLegendItems(settings: PaceSettings): List<PaceLegendItem> {
    val fastLabel = "Fast <= ${formatPaceMinutes(settings.fastMax)}"
    val moderateLabel = "Moderate <= ${formatPaceMinutes(settings.moderateMax)}"
    val easyLabel = "Easy <= ${formatPaceMinutes(settings.easyMax)}"
    val veryEasyLabel = "Very easy > ${formatPaceMinutes(settings.easyMax)}"
    return listOf(
        PaceLegendItem(fastLabel, Color(0xFFD32F2F)),
        PaceLegendItem(moderateLabel, Color(0xFFF57C00)),
        PaceLegendItem(easyLabel, Color(0xFF388E3C)),
        PaceLegendItem(veryEasyLabel, Color(0xFF1E88E5))
    )
}

private fun formatDuration(durationMs: Long?): String {
    if (durationMs == null || durationMs <= 0L) {
        return "--"
    }
    val totalSeconds = durationMs / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds)
}

private fun formatSessionTime(timestampMs: Long): String {
    val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
    return formatter.format(Date(timestampMs))
}

private fun formatIntervalLabel(intervalMs: Long): String {
    val seconds = (intervalMs / 1000L).coerceAtLeast(1L)
    return "${seconds}s"
}

private fun nextInterval(current: Long, options: List<Long>): Long {
    val index = options.indexOf(current)
    val nextIndex = if (index == -1) 0 else (index + 1) % options.size
    return options[nextIndex]
}

private val SYNC_INTERVAL_OPTIONS = listOf(5000L, 15000L, 30000L)
private val GPS_INTERVAL_OPTIONS = listOf(1000L, 2000L, 5000L, 10000L, 15000L)
private const val PACE_STEP = 0.5
private val PACE_FAST_RANGE = 3.0..14.0
private val PACE_MODERATE_RANGE = 3.5..14.5
private val PACE_EASY_RANGE = 4.0..15.0

private data class TrackSegment(
    val start: LatLng,
    val end: LatLng,
    val speedMps: Double?
)

private fun buildTrackSegments(points: List<TrackPoint>): List<TrackSegment> {
    if (points.size < 2) {
        return emptyList()
    }
    val segments = ArrayList<TrackSegment>(points.size - 1)
    for (index in 1 until points.size) {
        val previous = points[index - 1]
        val current = points[index]
        val speed = current.speedMps ?: calculateSpeed(previous, current)
        segments.add(
            TrackSegment(
                start = previous.toLatLng(),
                end = current.toLatLng(),
                speedMps = speed
            )
        )
    }
    return segments
}

private fun calculateSpeed(previous: TrackPoint, current: TrackPoint): Double? {
    val deltaSeconds = (current.timestampMs - previous.timestampMs) / 1000.0
    if (deltaSeconds <= 0.0) {
        return null
    }
    val results = FloatArray(1)
    Location.distanceBetween(
        previous.latitude,
        previous.longitude,
        current.latitude,
        current.longitude,
        results
    )
    return results[0] / deltaSeconds
}
private fun paceMinutesPerKm(speedMps: Double?): Double? {
    if (speedMps == null || speedMps <= 0.0) {
        return null
    }
    val secondsPerKm = 1000.0 / speedMps
    return secondsPerKm / 60.0
}

private fun paceToColor(speedMps: Double?, settings: PaceSettings): Color {
    val pace = paceMinutesPerKm(speedMps) ?: return Color(0xFF00695C)
    return when {
        pace <= settings.fastMax -> Color(0xFFD32F2F)
        pace <= settings.moderateMax -> Color(0xFFF57C00)
        pace <= settings.easyMax -> Color(0xFF388E3C)
        else -> Color(0xFF1E88E5)
    }
}

private fun lerpColor(start: Color, end: Color, fraction: Float): Color {
    val clamped = fraction.coerceIn(0f, 1f)
    val red = start.red + (end.red - start.red) * clamped
    val green = start.green + (end.green - start.green) * clamped
    val blue = start.blue + (end.blue - start.blue) * clamped
    val alpha = start.alpha + (end.alpha - start.alpha) * clamped
    return Color(red, green, blue, alpha)
}

private fun bitmapDescriptorFromDrawable(
    context: Context,
    drawableRes: Int
): BitmapDescriptor? {
    val drawable = ContextCompat.getDrawable(context, drawableRes) ?: return null
    val sizePx = (24 * context.resources.displayMetrics.density).roundToInt()
    val width = if (drawable.intrinsicWidth > 0) drawable.intrinsicWidth else sizePx
    val height = if (drawable.intrinsicHeight > 0) drawable.intrinsicHeight else sizePx
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawable.setBounds(0, 0, canvas.width, canvas.height)
    drawable.draw(canvas)
    return BitmapDescriptorFactory.fromBitmap(bitmap)
}

/*
@Preview(showBackground = true)
@Composable
fun GreetingPreview() {
    GMapApp25fTheme {
        Greeting("Android")
    }
}
*/
