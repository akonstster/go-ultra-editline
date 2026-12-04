package app.goultra.transfer.ui

import android.Manifest
import android.content.Context
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.media.AudioManager
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.annotation.SuppressLint
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Checkbox
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import kotlinx.coroutines.delay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.sqrt
import kotlin.math.abs
import java.io.File
import java.util.UUID

private fun AudioDeviceInfo.isBluetoothMic(): Boolean =
    type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || type == AudioDeviceInfo.TYPE_BLE_HEADSET

@Suppress("DEPRECATION")
private class BluetoothMicRoute(private val context: Context, private val audio: AudioManager) : AutoCloseable {
    private val previousMode = audio.mode
    private var requested = false

    @SuppressLint("MissingPermission")
    suspend fun connect(input: AudioDeviceInfo): Boolean {
        audio.mode = AudioManager.MODE_IN_COMMUNICATION
        if (Build.VERSION.SDK_INT >= 31) {
            val endpoints = audio.availableCommunicationDevices.filter { it.type == input.type }
            val output = endpoints.firstOrNull { it.id == input.id ||
                input.address.isNotEmpty() && it.address == input.address }
                ?: endpoints.singleOrNull() ?: return false
            requested = audio.setCommunicationDevice(output)
            if (!requested) return false
            return withTimeoutOrNull(5_000L) {
                while (audio.communicationDevice?.id != output.id) delay(50L)
                true
            } ?: false
        }
        audio.startBluetoothSco()
        requested = true
        val filter = IntentFilter(AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED)
        return withTimeoutOrNull(5_000L) {
            while (context.registerReceiver(null, filter)?.getIntExtra(AudioManager.EXTRA_SCO_AUDIO_STATE, -1) !=
                AudioManager.SCO_AUDIO_STATE_CONNECTED) delay(50L)
            audio.isBluetoothScoOn = true
            true
        } ?: false
    }

    override fun close() {
        try {
            if (requested) {
                if (Build.VERSION.SDK_INT >= 31) audio.clearCommunicationDevice()
                else {
                    audio.isBluetoothScoOn = false
                    audio.stopBluetoothSco()
                }
            }
        } finally {
            if (audio.mode == AudioManager.MODE_IN_COMMUNICATION) audio.mode = previousMode
        }
    }
}

internal class ProjectVoiceover(private val context: Context, private val vm: CameraController, private val projectId: String,
                                private val scope: CoroutineScope) {
    private data class Take(val recorder: MediaRecorder, val file: File, val start: Long, var end: Long, val recordedAtMs: Long,
                            var bluetoothConfirmed: Boolean = false) {
        fun bluetoothInput(): Boolean? = runCatching { recorder.routedDevice?.isBluetoothMic() }.getOrNull()
    }
    private var take by mutableStateOf<Take?>(null)
    val recording: Boolean get() = take != null
    var armed by mutableStateOf(false)
        private set
    private val prefs = context.getSharedPreferences("voiceover", Context.MODE_PRIVATE)
    private val audio = context.getSystemService(AudioManager::class.java)
    private var meter: AudioRecord? = null
    private var meterJob: Job? = null
    private var recordRouteJob: Job? = null
    private var meterRoute: BluetoothMicRoute? = null
    private var recordRoute: BluetoothMicRoute? = null
    private val meterSamples = ShortArray(1024)
    var gain by mutableStateOf(prefs.getFloat("gain", 1f).toDouble())
        private set
    var monitorLevel by mutableStateOf(prefs.getFloat("monitorLevel",
        if (prefs.contains("muteMonitor")) {
            if (prefs.getBoolean("muteMonitor", true)) 0f else 1f
        } else 0.25f).toDouble())
        private set
    val playbackGain: Float get() = if (armed || recording) monitorLevel.toFloat() else 1f
    var autoStart by mutableStateOf(prefs.getBoolean("autoStart", true))
        private set
    var inputId by mutableStateOf(prefs.getInt("input", 0))
        private set
    var playingPosition: () -> Long? = { null }
    var startPlayback: () -> Unit = {}
    @SuppressLint("MissingPermission")
    fun inputs(): List<AudioDeviceInfo> {
        val inputs = audio?.getDevices(AudioManager.GET_DEVICES_INPUTS).orEmpty().toList()
        val bluetoothOutputs = if (Build.VERSION.SDK_INT >= 31) {
            runCatching { audio?.availableCommunicationDevices.orEmpty().filter { it.isBluetoothMic() } }.getOrDefault(emptyList())
        } else emptyList()
        return (inputs + bluetoothOutputs).distinctBy { it.id }
    }

    private fun selectedDevice(): AudioDeviceInfo? = inputs().firstOrNull { it.id == inputId }

    private fun reportBluetoothFailure() {
        vm.message = tr("Bluetooth-микрофон недоступен", "Bluetooth microphone unavailable")
    }

    fun startMeter() {
        stopMeter()
        if (recording || armed) return
        val selected = selectedDevice()
        if (selected?.isBluetoothMic() != true) {
            openMeter(selected)
            return
        }
        val manager = audio ?: return
        val route = BluetoothMicRoute(context, manager)
        meterRoute = route
        meterJob = scope.launch {
            try {
                if (!route.connect(selected)) {
                    stopMeter()
                    reportBluetoothFailure()
                } else openMeter(selected)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                stopMeter()
                reportBluetoothFailure()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun openMeter(selected: AudioDeviceInfo?) {
        val rate = 16_000
        val minBytes = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBytes <= 0) return
        var opened: AudioRecord? = null
        try {
            val input = AudioRecord.Builder().setAudioSource(if (selected?.isBluetoothMic() == true)
                MediaRecorder.AudioSource.VOICE_COMMUNICATION else MediaRecorder.AudioSource.MIC)
                .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(maxOf(minBytes, 8192)).build()
            opened = input
            if (selected?.isSource == true && !selected.isBluetoothMic()) check(input.setPreferredDevice(selected))
            input.startRecording()
            meter = input
        } catch (_: Exception) {
            opened?.release()
            if (selected?.isBluetoothMic() == true) {
                stopMeter()
                reportBluetoothFailure()
            }
        }
    }

    fun meterLevel(level: Double): Float {
        if (recording) return inputLevel()
        val count = meter?.read(meterSamples, 0, meterSamples.size, AudioRecord.READ_NON_BLOCKING) ?: return 0f
        var peak = 0
        for (i in 0 until count) peak = maxOf(peak, abs(meterSamples[i].toInt()))
        return sqrt((peak / 32768.0 * level).coerceIn(0.0, 1.0)).toFloat()
    }

    fun stopMeter() {
        meterJob?.cancel()
        meterJob = null
        val active = meter
        meter = null
        runCatching { active?.stop() }
        active?.release()
        val route = meterRoute
        meterRoute = null
        runCatching { route?.close() }
    }
    fun setOptions(gain: Double = this.gain, monitor: Double = monitorLevel, auto: Boolean = autoStart, input: Int = inputId) {
        this.gain = gain
        monitorLevel = monitor
        autoStart = auto
        inputId = input
        prefs.edit().putFloat("gain", gain.toFloat()).putFloat("monitorLevel", monitor.toFloat())
            .putBoolean("autoStart", auto).putInt("input", input).apply()
    }

    fun requestStart() {
        val selected = selectedDevice()
        val monitoredRoute = meterRoute?.takeIf { selected?.isBluetoothMic() == true && meter != null }
        if (monitoredRoute != null) meterRoute = null
        stopMeter()
        if (monitoredRoute != null) {
            recordRoute = monitoredRoute
            startOnReadyRoute()
            return
        }
        if (selected?.isBluetoothMic() == true) {
            val manager = audio ?: return
            val route = BluetoothMicRoute(context, manager)
            recordRoute = route
            armed = true
            recordRouteJob = scope.launch {
                val ready = try { route.connect(selected) } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) { false }
                recordRouteJob = null
                if (!ready) {
                    finish()
                    reportBluetoothFailure()
                } else startOnReadyRoute()
            }
            return
        }
        if (playingPosition() != null) start()
        else if (autoStart) {
            armed = true
            startPlayback()
        }
    }

    private fun startOnReadyRoute() {
        if (playingPosition() != null) {
            armed = false
            start()
        } else if (autoStart) {
            armed = true
            startPlayback()
        } else {
            finish()
            vm.message = tr("Не удалось начать запись", "Could not start recording")
        }
    }

    fun inputLevel(): Float = take?.let {
        val peak = runCatching { it.recorder.maxAmplitude }.getOrDefault(0) / 32768.0
        sqrt((peak * gain).coerceIn(0.0, 1.0)).toFloat()
    } ?: 0f

    @Suppress("DEPRECATION")
    fun start() {
        if (take != null) return
        if (playingPosition() == null) {
            finish()
            vm.message = tr("Не удалось начать запись", "Could not start recording")
            return
        }
        val file = File(File(context.filesDir, "voiceovers"), "voice-${UUID.randomUUID()}.m4a")
        var recorder: MediaRecorder? = null
        try {
            file.parentFile?.mkdirs()
            val opened = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
            recorder = opened
            opened.setAudioSource(if (recordRoute != null) MediaRecorder.AudioSource.VOICE_COMMUNICATION else MediaRecorder.AudioSource.MIC)
            if (inputId != 0) {
                val device = selectedDevice()
                check(recordRoute != null || device?.isSource == true && opened.setPreferredDevice(device))
            }
            opened.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            opened.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            opened.setAudioChannels(1)
            opened.setAudioSamplingRate(if (recordRoute == null) 48_000 else 16_000)
            opened.setAudioEncodingBitRate(if (recordRoute == null) 96_000 else 48_000)
            opened.setOutputFile(file.path)
            opened.setOnErrorListener { _, _, _ -> finish() }
            opened.prepare()
            opened.start()
            val recordedAtMs = System.currentTimeMillis()
            val at = playingPosition() ?: error("Playback stopped during recorder startup")
            take = Take(opened, file, at, at, recordedAtMs)
        } catch (_: Exception) {
            recorder?.release()
            file.delete()
            finish()
            vm.message = tr("Не удалось начать запись", "Could not start recording")
        }
    }

    fun updateClock(at: Long, playing: Boolean) {
        if (armed && playing && recordRouteJob?.isActive != true) {
            armed = false
            start()
        }
        val session = take ?: return
        if (recordRoute != null && !session.bluetoothConfirmed) {
            when (session.bluetoothInput()) {
                true -> session.bluetoothConfirmed = true
                false -> {
                    finish(save = false)
                    reportBluetoothFailure()
                    return
                }
                null -> Unit
            }
        }
        if (!playing || at < session.end - 300L) finish()
        else session.end = maxOf(at, session.end)
    }

    fun finish(save: Boolean = true) {
        armed = false
        recordRouteJob?.cancel()
        recordRouteJob = null
        val session = take
        take = null
        val route = recordRoute
        recordRoute = null
        if (session == null) {
            runCatching { route?.close() }
            return
        }
        val routeOk = !save || route == null || (session.bluetoothInput() ?: session.bluetoothConfirmed)
        val saved = runCatching { session.recorder.stop() }.isSuccess
        session.recorder.release()
        runCatching { route?.close() }
        if (saved && save && routeOk) {
            vm.addVoiceover(projectId, session.file, session.start, session.end - session.start, gain, session.recordedAtMs)
        } else {
            session.file.delete()
            if (!routeOk) reportBluetoothFailure()
            else if (save) vm.message = tr("Не удалось сохранить дубляж", "Could not save voiceover")
        }
    }
}

@Composable
internal fun rememberProjectVoiceover(
    vm: CameraController, projectId: String, canRecord: Boolean,
): Pair<ProjectVoiceover, () -> Unit> {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val session = remember(context, vm, projectId, scope) { ProjectVoiceover(context, vm, projectId, scope) }
    val allowed by rememberUpdatedState(canRecord)
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && allowed) session.requestStart()
        if (!granted) vm.message = tr("Не удалось начать запись", "Could not start recording")
    }
    DisposableEffect(lifecycle, session) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                session.stopMeter()
                session.finish()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            session.stopMeter()
            session.finish()
        }
    }
    LaunchedEffect(session.armed) {
        if (session.armed) {
            delay(8_000L)
            if (session.armed) {
                session.finish()
                vm.message = tr("Не удалось начать запись", "Could not start recording")
            }
        }
    }
    return session to {
        if (session.recording || session.armed) {
            if (session.recording) session.playingPosition()?.let { session.updateClock(it, true) }
            session.finish()
        }
        else if (allowed) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                session.requestStart()
            } else permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
}

@Composable
internal fun VoiceoverSettings(session: ProjectVoiceover, canStart: Boolean, waitingForPlayback: Boolean,
                              onRecord: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var visible by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
    var permitted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permitted = it }
    var inputs by remember { mutableStateOf(session.inputs()) }
    var peak by remember { mutableStateOf(0f) }
    var monitorGain by remember { mutableStateOf(session.gain) }
    val locked = session.recording || session.armed
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { source, _ ->
            visible = source.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    DisposableEffect(session, permitted, session.inputId, locked, visible) {
        if (permitted && !locked && visible) session.startMeter()
        onDispose { session.stopMeter() }
    }
    LaunchedEffect(session, permitted) {
        if (permitted) while (true) {
            peak = maxOf(session.meterLevel(monitorGain), peak * 0.7f)
            delay(45L)
        }
    }
    LaunchedEffect(session) {
        while (true) {
            delay(750L)
            val current = session.inputs()
            if (inputs.map { it.id } != current.map { it.id }) inputs = current
        }
    }
    val devices = inputs.mapNotNull { input ->
        val label = when (input.type) {
            AudioDeviceInfo.TYPE_BUILTIN_MIC -> tr("Микрофон телефона", "Phone microphone")
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET -> "Bluetooth · ${input.productName}"
            AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB · ${input.productName}"
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> tr("Проводная гарнитура", "Wired headset")
            AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_LINE_DIGITAL -> tr("Линейный вход", "Line input")
            else -> return@mapNotNull null
        }
        input.id to label
    }.groupBy { it.second }.toSortedMap().values.map { matches ->
        matches.firstOrNull { it.first == session.inputId } ?: matches.first()
    }
    LaunchedEffect(devices, locked) {
        if (!locked && session.inputId != 0 && devices.none { it.first == session.inputId }) {
            session.setOptions(input = 0)
        }
    }
    PickerSheet(onDismiss = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text(tr("Дубляж", "Voiceover"), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(12.dp))
            Text(tr("Микрофон", "Microphone"), style = MaterialTheme.typography.labelLarge)
            Column(Modifier.selectableGroup()) {
                (listOf(0 to tr("Системный", "System default")) + devices)
                    .forEach { (id, name) ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .selectable(selected = id == session.inputId, enabled = !locked, role = Role.RadioButton) {
                                session.setOptions(input = id)
                            }.padding(horizontal = 4.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(id == session.inputId, onClick = null, enabled = !locked)
                            Text(name, modifier = Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
            }
            HorizontalDivider(Modifier.padding(vertical = 10.dp))
            Level(tr("Громкость микрофона", "Microphone level"), session.gain, "voiceover",
                onPreview = { monitorGain = it }) { session.setOptions(gain = it) }
            LinearProgressIndicator(
                progress = { peak }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(7.dp),
                color = Color(0xFF42CE70),
            )
            if (!permitted) TextButton({ permission.launch(Manifest.permission.RECORD_AUDIO) }) {
                Text(tr("Проверить микрофон", "Test microphone"))
            }
            HorizontalDivider(Modifier.padding(top = 16.dp, bottom = 6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(session.autoStart, { session.setOptions(auto = it) })
                Text(tr("Автостарт воспроизведения", "Start playback automatically"))
            }
            Level(tr("Звук проекта при записи", "Project sound while recording"), session.monitorLevel, "voiceover-monitor") {
                session.setOptions(monitor = it)
            }
            if (waitingForPlayback && !locked) {
                Text(tr("Запустите воспроизведение или включите автостарт.", "Start playback or turn on automatic start."),
                    style = MaterialTheme.typography.bodySmall)
            }
            Button(onRecord, enabled = canStart || locked, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Text(if (locked) tr("Стоп", "Stop") else tr("Начать запись", "Start recording"))
            }
        }
    }
}
