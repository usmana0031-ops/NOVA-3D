package com.nova3d.mobile

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale

private val Ink = Color(0xFF090B13)
private val Panel = Color(0xFF141927)
private val Violet = Color(0xFF9274FF)
private val Cyan = Color(0xFF56D9E8)
private val Muted = Color(0xFF929AAF)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { Nova3DApp() }
    }
}

@Composable
private fun Nova3DApp() {
    var selected by remember { mutableStateOf("Studio") }
    val context = androidx.compose.ui.platform.LocalContext.current
    val projectPrefs = remember { context.getSharedPreferences("nova3d_project", android.content.Context.MODE_PRIVATE) }
    var modelUri by remember { mutableStateOf<String?>(projectPrefs.getString("model_uri", null)) }
    val importModel = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    it, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            modelUri = it.toString()
            projectPrefs.edit().putString("model_uri", it.toString()).apply()
            selected = "Studio"
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(
        background = Ink, surface = Panel, primary = Violet,
        secondary = Cyan, onBackground = Color.White, onSurface = Color.White
    )) {
        Scaffold(
            containerColor = Ink,
            bottomBar = {
                NavigationBar(containerColor = Panel, contentColor = Muted) {
                    listOf(
                        "Studio" to Icons.Default.ViewInAr,
                        "Projects" to Icons.Default.FolderOpen,
                        "Assets" to Icons.Default.Category,
                        "Director" to Icons.Default.AutoAwesome
                    ).forEach { (name, icon) ->
                        NavigationBarItem(
                            selected = selected == name,
                            onClick = { selected = name },
                            icon = { Icon(icon, contentDescription = name) },
                            label = { Text(name, fontSize = 10.sp) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Cyan,
                                selectedTextColor = Color.White,
                                indicatorColor = Violet.copy(alpha = 0.18f),
                                unselectedIconColor = Muted,
                                unselectedTextColor = Muted
                            )
                        )
                    }
                }
            }
        ) { padding ->
            Column(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color(0xFF11182A), Ink))
                ).padding(padding).padding(horizontal = 18.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("NOVA", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
                        Text("3D  /  CREATIVE STUDIO", color = Cyan, fontSize = 9.sp, letterSpacing = 2.sp)
                    }
                    Surface(shape = RoundedCornerShape(50), color = Violet.copy(alpha = .16f)) {
                        Row(Modifier.padding(horizontal = 11.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.OfflineBolt, null, tint = Cyan, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("NATIVE 3D", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                when (selected) {
                    "Studio" -> StudioScreen(
                        modelUri = modelUri,
                        onImport = { importModel.launch(arrayOf("model/gltf-binary", "model/gltf+json", "application/octet-stream")) }
                    )
                    "Projects" -> SimpleScreen("Your projects", "Project save/load is the next workspace milestone.")
                    "Assets" -> SimpleScreen("Asset library", "Import a GLB or glTF model from your device using the Studio button.")
                    else -> SimpleScreen("AI Director", "Scene planning and AI provider integration are not connected yet. Free-first and offline-safe design is planned.")
                }
            }
        }
    }
}

@Composable
private fun StudioScreen(modelUri: String?, onImport: () -> Unit) {
    var tool by remember { mutableStateOf("Move") }
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("nova3d_project", android.content.Context.MODE_PRIVATE) }
    var x by remember { mutableFloatStateOf(prefs.getFloat("x", 0f)) }
    var y by remember { mutableFloatStateOf(prefs.getFloat("y", 0f)) }
    var z by remember { mutableFloatStateOf(prefs.getFloat("z", 0f)) }
    var rx by remember { mutableFloatStateOf(prefs.getFloat("rx", 0f)) }
    var ry by remember { mutableFloatStateOf(prefs.getFloat("ry", 0f)) }
    var rz by remember { mutableFloatStateOf(prefs.getFloat("rz", 0f)) }
    var uniformScale by remember { mutableFloatStateOf(prefs.getFloat("scale", 1f)) }
    var projectSaved by remember { mutableStateOf(false) }

    Text("3D WORKSPACE", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text("Scene Editor", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
        Text("ORBIT • PINCH ZOOM", color = Cyan, fontSize = 9.sp)
    }
    Spacer(Modifier.height(12.dp))

    Box(Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(22.dp)).background(Color(0xFF111827))) {
        val engine = rememberEngine()
        val engineModelLoader = rememberModelLoader(engine)
        val location = modelUri ?: "models/nova_starter.gltf"
        key(location) {
            val instance = rememberModelInstance(engineModelLoader, location)
            val nodePosition = remember(x, y, z) { Position(x, y, z) }
            val nodeRotation = remember(rx, ry, rz) { Rotation(rx, ry, rz) }
            val nodeScale = remember(uniformScale) { Scale(uniformScale) }
            SceneView(modifier = Modifier.fillMaxSize(), engine = engine, modelLoader = engineModelLoader) {
                instance?.let {
                    ModelNode(
                        modelInstance = it,
                        position = nodePosition,
                        rotation = nodeRotation,
                        scale = nodeScale,
                        isEditable = true
                    )
                }
            }
            if (instance == null) {
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Cyan, strokeWidth = 2.dp, modifier = Modifier.size(25.dp))
                    Spacer(Modifier.height(9.dp))
                    Text(if (modelUri == null) "Loading NOVA starter scene…" else "Loading imported model…", color = Color.White, fontSize = 11.sp)
                }
            }
        }
        Surface(Modifier.align(Alignment.TopStart).padding(10.dp), color = Color(0xAA090B13), shape = RoundedCornerShape(8.dp)) {
            Text("LIVE VIEWPORT", Modifier.padding(horizontal = 9.dp, vertical = 6.dp), color = Cyan, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        }
    }

    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        listOf("Move" to Icons.Default.OpenWith, "Rotate" to Icons.Default.Refresh, "Scale" to Icons.Default.AspectRatio).forEach { (name, icon) ->
            Surface(
                modifier = Modifier.weight(1f),
                onClick = { tool = name },
                color = if (tool == name) Violet.copy(alpha = .24f) else Panel,
                shape = RoundedCornerShape(11.dp)
            ) {
                Column(Modifier.padding(vertical = 9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(icon, null, tint = if (tool == name) Cyan else Muted, modifier = Modifier.size(19.dp))
                    Text(name, color = if (tool == name) Color.White else Muted, fontSize = 10.sp)
                }
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    Surface(color = Panel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("$tool TRANSFORM", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                TextButton(onClick = { x=0f; y=0f; z=0f; rx=0f; ry=0f; rz=0f; uniformScale=1f }) {
                    Text("Reset", color = Violet, fontSize = 11.sp)
                }
            }
            when (tool) {
                "Move" -> {
                    AxisSlider("X", x, -3f, 3f) { x = it }
                    AxisSlider("Y", y, -3f, 3f) { y = it }
                    AxisSlider("Z", z, -3f, 3f) { z = it }
                }
                "Rotate" -> {
                    AxisSlider("X°", rx, -180f, 180f) { rx = it }
                    AxisSlider("Y°", ry, -180f, 180f) { ry = it }
                    AxisSlider("Z°", rz, -180f, 180f) { rz = it }
                }
                else -> AxisSlider("Uniform", uniformScale, 0.2f, 4f) { uniformScale = it }
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onImport, modifier = Modifier.weight(1.25f).height(48.dp), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = Violet)) {
            Icon(Icons.Default.FileOpen, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Import Model", fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
        OutlinedButton(
            onClick = {
                prefs.edit()
                    .putFloat("x", x).putFloat("y", y).putFloat("z", z)
                    .putFloat("rx", rx).putFloat("ry", ry).putFloat("rz", rz)
                    .putFloat("scale", uniformScale)
                    .putString("model_uri", modelUri)
                    .apply()
                projectSaved = true
            },
            modifier = Modifier.weight(1f).height(48.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Cyan)
        ) {
            Icon(Icons.Default.Save, null, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(5.dp))
            Text(if (projectSaved) "Saved" else "Save Scene", fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
    Spacer(Modifier.height(10.dp))
    Text("SCENE OBJECT", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
    Spacer(Modifier.height(6.dp))
    Surface(color = Panel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.ViewInAr, tint = Violet, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(if (modelUri == null) "NOVA Starter Scene" else "Imported 3D Asset", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text("Whole-model transforms • X/Y/Z controls", color = Muted, fontSize = 10.sp)
            }
            Icon(Icons.Default.CheckCircle, tint = Cyan, contentDescription = "Loaded")
        }
    }
    Spacer(Modifier.height(6.dp))
    Text("Drag to orbit • Pinch to zoom • Transform sliders edit the loaded model", color = Muted, fontSize = 10.sp)
}

@Composable
private fun AxisSlider(label: String, value: Float, min: Float, max: Float, onValue: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Muted, fontSize = 11.sp, modifier = Modifier.width(38.dp))
        Slider(
            value = value.coerceIn(min, max),
            onValueChange = onValue,
            valueRange = min..max,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(thumbColor = Cyan, activeTrackColor = Violet, inactiveTrackColor = Color(0xFF343B4E))
        )
        Text(String.format(java.util.Locale.US, "%.2f", value), color = Color.White, fontSize = 10.sp, modifier = Modifier.width(43.dp))
    }
}

@Composable
private fun SimpleScreen(title: String, description: String) {
    Text(title, color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(8.dp))
    Text(description, color = Muted, fontSize = 13.sp)
}
