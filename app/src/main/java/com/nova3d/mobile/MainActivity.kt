package com.nova3d.mobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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
    MaterialTheme(colorScheme = darkColorScheme(
        background = Ink, surface = Panel, primary = Violet,
        secondary = Cyan, onBackground = Color.White, onSurface = Color.White
    )) {
        Scaffold(
            containerColor = Ink,
            bottomBar = {
                NavigationBar(containerColor = Panel, contentColor = Muted) {
                    val tabs = listOf(
                        "Studio" to Icons.Default.ViewInAr,
                        "Projects" to Icons.Default.FolderOpen,
                        "Assets" to Icons.Default.Category,
                        "Director" to Icons.Default.AutoAwesome
                    )
                    tabs.forEach { (name, icon) ->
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
                ).padding(padding).padding(horizontal = 20.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("NOVA", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
                        Text("3D  /  CREATIVE STUDIO", color = Cyan, fontSize = 9.sp, letterSpacing = 2.sp)
                    }
                    Surface(shape = RoundedCornerShape(50), color = Violet.copy(alpha = .16f)) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.OfflineBolt, null, tint = Cyan, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("OFFLINE FIRST", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                when (selected) {
                    "Studio" -> StudioScreen()
                    "Projects" -> SimpleScreen("Your projects", "Your saved 3D scenes will appear here.")
                    "Assets" -> SimpleScreen("Asset library", "Models, materials, textures and audio.")
                    else -> SimpleScreen("AI Director", "Plan scenes, shots and animation workflows. AI provider integration is not connected yet.")
                }
            }
        }
    }
}

@Composable
private fun StudioScreen() {
    Text("WELCOME BACK", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
    Text("Create beyond limits.", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(18.dp))
    Box(
        Modifier.fillMaxWidth().height(230.dp)
            .background(Brush.linearGradient(listOf(Color(0xFF252044), Color(0xFF102B3A))), RoundedCornerShape(24.dp))
            .padding(18.dp)
    ) {
        Column(Modifier.align(Alignment.TopStart)) {
            Text("3D WORKSPACE", color = Cyan, fontSize = 10.sp, letterSpacing = 2.sp)
            Spacer(Modifier.height(8.dp))
            Text("Your next world
starts here.", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text("Native 3D engine integration is the next milestone.", color = Muted, fontSize = 11.sp)
        }
        Icon(Icons.Default.ViewInAr, null, tint = Violet.copy(alpha = .8f), modifier = Modifier.align(Alignment.BottomEnd).size(76.dp))
    }
    Spacer(Modifier.height(22.dp))
    Text("QUICK START", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        QuickCard("New Scene", "Start a 3D project", Icons.Default.AddBox, Modifier.weight(1f))
        QuickCard("Import Model", "Bring in 3D assets", Icons.Default.FileUpload, Modifier.weight(1f))
    }
    Spacer(Modifier.height(12.dp))
    QuickCard("Animation Lab", "Timeline, keyframes and motion tools", Icons.Default.Animation, Modifier.fillMaxWidth())
    Spacer(Modifier.height(18.dp))
    Text("BUILD STATUS", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
    Spacer(Modifier.height(8.dp))
    Text("Foundation setup  •  3D engine pending", color = Cyan, fontSize = 12.sp)
}

@Composable
private fun QuickCard(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier) {
    Surface(modifier = modifier, color = Panel, shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(16.dp)) {
            Icon(icon, null, tint = Violet, modifier = Modifier.size(25.dp))
            Spacer(Modifier.height(13.dp))
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Spacer(Modifier.height(4.dp))
            Text(subtitle, color = Muted, fontSize = 10.sp)
        }
    }
}

@Composable
private fun SimpleScreen(title: String, description: String) {
    Text(title, color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(8.dp))
    Text(description, color = Muted, fontSize = 13.sp)
}
