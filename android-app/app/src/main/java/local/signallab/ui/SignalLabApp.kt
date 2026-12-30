package local.signallab.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import local.signallab.SignalLabViewModel
import local.signallab.dsp.DspMode

private enum class Tab(val label: String) { Spectrum("频谱仪"), Pitch("音高与分贝"), Generator("信号发生器") }

private fun hasMicPermission(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun SignalLabApp(vm: SignalLabViewModel = viewModel()) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    val tab = Tab.entries[tabIndex]

    val mode by vm.engine.mode.collectAsStateWithLifecycle()
    val playing by vm.generator.playing.collectAsStateWithLifecycle()

    var granted by rememberSaveable { mutableStateOf(hasMicPermission(context)) }
    var asked by rememberSaveable { mutableStateOf(false) }
    var blocked by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        val activity = context.findActivity()
        blocked = !ok && activity != null &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
    }

    val needsMic = mode == DspMode.Native
    LaunchedEffect(needsMic) {
        if (needsMic && !granted && !asked) {
            asked = true
            launcher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    // 从系统设置返回后刷新授权状态
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = hasMicPermission(context) }
    // 切后台立即静音
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.generator.stop() }

    val analyzing = tab != Tab.Generator && !vm.paused && (!needsMic || granted)
    LaunchedEffect(analyzing, mode, vm.retryKey, lifecycle) {
        if (analyzing) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.runAnalysis(mode) }
        }
    }

    Scaffold(
        topBar = { Header(mode, playing, onStop = vm.generator::stop) },
        bottomBar = {
            NavigationBar(containerColor = Panel) {
                Tab.entries.forEach { item ->
                    NavigationBarItem(
                        selected = item == tab,
                        onClick = { tabIndex = item.ordinal },
                        icon = {
                            Icon(
                                when (item) {
                                    Tab.Spectrum -> Icons.Filled.GraphicEq
                                    Tab.Pitch -> Icons.Filled.MusicNote
                                    Tab.Generator -> Icons.Filled.Waves
                                },
                                contentDescription = null,
                            )
                        },
                        label = { Text(item.label) },
                    )
                }
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (tab != Tab.Generator) {
                if (needsMic && !granted) {
                    Notice("需要麦克风权限才能分析声音", if (blocked) "去设置开启" else "授予权限") {
                        if (blocked) {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null),
                                ),
                            )
                        } else {
                            launcher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                }
                vm.analysisError?.let { Notice(it, "重试", vm::retry) }
            }
            when (tab) {
                Tab.Spectrum -> SpectrumScreen(vm)
                Tab.Pitch -> PitchScreen(vm)
                Tab.Generator -> GeneratorScreen(vm)
            }
        }
    }
}

@Composable
private fun Header(mode: DspMode, playing: Boolean, onStop: () -> Unit) {
    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("SignalLab", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Text(
                if (mode is DspMode.Mock) "▲ 演示模式 · Mock" else "● Native DSP",
                color = if (mode is DspMode.Mock) Amber else Teal,
                fontSize = 12.sp,
                modifier = Modifier
                    .padding(start = 10.dp)
                    .background(PanelHigh, RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
            if (playing) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
                    Button(
                        onClick = onStop,
                        colors = ButtonDefaults.buttonColors(containerColor = Danger),
                    ) { Text("停止发声") }
                }
            }
        }
        if (mode is DspMode.Mock) {
            Text(
                "Native 库未加载，频谱与音高为模拟信号（${mode.reason}）",
                color = Amber,
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Notice(message: String, action: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(PanelHigh, RoundedCornerShape(10.dp)).padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(message, Modifier.weight(1f), color = Amber, fontSize = 13.sp)
        TextButton(onClick = onClick) { Text(action) }
    }
}
