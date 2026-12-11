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
    var modelUri by remember { mutableStateOf<String?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val importModel = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    it, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            modelUri = it.toString()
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
    Text("3D WORKSPACE", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text("Scene Editor", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
        Text("ORBIT  •  PINCH ZOOM", color = Cyan, fontSize = 9.sp)
    }
    Spacer(Modifier.height(12.dp))

    Box(
        Modifier.fillMaxWidth().height(310.dp).clip(RoundedCornerShape(22.dp))
            .background(Color(0xFF111827))
    ) {
        val engine = rememberEngine()
        val engineModelLoader = rememberModelLoader(engine)
        val location = modelUri ?: "models/nova_starter.gltf"
        key(location) {
            val instance = rememberModelInstance(engineModelLoader, location)
            SceneView(
                modifier = Modifier.fillMaxSize(),
                engine = engine,
                modelLoader = engineModelLoader
            ) {
                instance?.let { ModelNode(modelInstance = it, scaleToUnits = 2.2f) }
            }
            if (instance == null) {
                Column(
                    Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(color = Cyan, strokeWidth = 2.dp, modifier = Modifier.size(25.dp))
                    Spacer(Modifier.height(9.dp))
                    Text(if (modelUri == null) "Loading NOVA starter scene…" else "Loading imported model…", color = Color.White, fontSize = 11.sp)
                }
            }
        }
        Surface(
            Modifier.align(Alignment.TopStart).padding(10.dp),
            color = Color(0xAA090B13), shape = RoundedCornerShape(8.dp)
        ) {
            Text("LIVE VIEWPORT", Modifier.padding(horizontal = 9.dp, vertical = 6.dp), color = Cyan, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        }
    }

    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        ToolCard("Select", Icons.Default.TouchApp, Modifier.weight(1f), true)
        ToolCard("Move", Icons.Default.OpenWith, Modifier.weight(1f))
        ToolCard("Rotate", Icons.Default.Refresh, Modifier.weight(1f))
        ToolCard("Scale", Icons.Default.AspectRatio, Modifier.weight(1f))
    }
    Spacer(Modifier.height(13.dp))
    Button(
        onClick = onImport,
        modifier = Modifier.fillMaxWidth().height(50.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Violet)
    ) {
        Icon(Icons.Default.FileOpen, null)
        Spacer(Modifier.width(8.dp))
        Text("Import 3D Model  •  GLB / glTF", fontWeight = FontWeight.Bold)
    }
    Spacer(Modifier.height(13.dp))
    Text("SCENE OBJECTS", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
    Spacer(Modifier.height(7.dp))
    Surface(color = Panel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.ViewInAr, tint = Violet, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(if (modelUri == null) "NOVA Starter Scene" else "Imported 3D Asset", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text(if (modelUri == null) "Primitive mesh • PBR material" else "Device document • GLB / glTF", color = Muted, fontSize = 10.sp)
            }
            Icon(Icons.Default.CheckCircle, tint = Cyan, contentDescription = "Loaded")
        }
    }
    Spacer(Modifier.height(8.dp))
    Text("Drag to orbit • Pinch to zoom • Two-finger pan", color = Muted, fontSize = 10.sp)
}

@Composable
private fun ToolCard(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, active: Boolean = false) {
    Surface(
        modifier = modifier,
        color = if (active) Violet.copy(alpha = .2f) else Panel,
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(Modifier.padding(vertical = 11.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = if (active) Cyan else Muted, modifier = Modifier.size(20.dp))
            Spacer(Modifier.height(5.dp))
            Text(title, color = if (active) Color.White else Muted, fontSize = 10.sp)
        }
    }
}

@Composable
private fun SimpleScreen(title: String, description: String) {
    Text(title, color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(8.dp))
    Text(description, color = Muted, fontSize = 13.sp)
}
