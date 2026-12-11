package com.nova3d.mobile

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova3d.mobile.ai.mesh.NovaMeshLabBridge
import com.nova3d.mobile.ai.mesh.NovaVec3
import com.nova3d.mobile.ai.mesh.NovaMeshDocument
import com.nova3d.mobile.ai.mesh.NovaMeshFace
import org.json.JSONArray
import org.json.JSONObject

private val MeshPanel = Color(0xFF141927)
private val MeshAccent = Color(0xFF56D9E8)
private fun encodeMesh(mesh: NovaMeshDocument): String = JSONObject().apply {
    put("objectId", mesh.objectId); put("objectName", mesh.objectName); put("revision", mesh.revision)
    put("vertices", JSONArray().apply { mesh.vertices.forEach { put(JSONArray().put(it.x).put(it.y).put(it.z)) } })
    put("faces", JSONArray().apply { mesh.faces.forEach { face -> put(JSONObject().put("indices", JSONArray(face.indices)).put("materialSlot", face.materialSlot)) } })
}.toString()
private fun decodeMesh(raw: String?): NovaMeshDocument? = runCatching {
    val root = JSONObject(raw ?: return null)
    val va = root.getJSONArray("vertices")
    val vertices = (0 until va.length()).map { i -> va.getJSONArray(i).let { NovaVec3(it.getDouble(0).toFloat(), it.getDouble(1).toFloat(), it.getDouble(2).toFloat()) } }
    val fa = root.getJSONArray("faces")
    val faces = (0 until fa.length()).map { i -> fa.getJSONObject(i).let { f -> val a=f.getJSONArray("indices"); NovaMeshFace((0 until a.length()).map { a.getInt(it) }, f.optInt("materialSlot",0)) } }
    NovaMeshDocument(root.getString("objectId"), root.getString("objectName"), vertices, faces, root.optInt("revision",0))
}.getOrNull()

@Composable
internal fun NovaMeshLabPanel(selectedObject: ScenePrimitive?, visible: Boolean, onClose: () -> Unit, onPreviewInFilament: (ByteArray) -> Unit) {
    if (!visible || selectedObject == null) return
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("nova_mesh_lab", Context.MODE_PRIVATE) }
    var mesh by remember(selectedObject.id) { mutableStateOf(decodeMesh(prefs.getString(selectedObject.id, null)) ?: NovaMeshLabBridge.open(selectedObject)) }
    var selectedVertex by remember(mesh.objectId) { mutableIntStateOf(0) }
    var message by remember(mesh.objectId) { mutableStateOf("Editable topology loaded • changes auto-save on this device.") }
    LaunchedEffect(mesh) { prefs.edit().putString(mesh.objectId, encodeMesh(mesh)).apply() }
    val issues = mesh.validate()
    Surface(color = MeshPanel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("MESH LAB  /  " + selectedObject.name, color = MeshAccent, fontSize = 11.sp)
                    Text(mesh.vertices.size.toString() + " vertices  •  " + mesh.faces.size + " faces  •  rev " + mesh.revision, color = Color.White, fontSize = 10.sp)
                }
                TextButton(onClick = onClose) { Text("Close", color = MeshAccent) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { mesh = NovaMeshLabBridge.open(selectedObject); selectedVertex = 0; message = "Mesh reset from selected scene primitive." }, modifier = Modifier.weight(1f)) { Text("Reset mesh", fontSize = 10.sp) }
                OutlinedButton(onClick = { message = if (issues.isEmpty()) "Topology validation passed." else issues.joinToString(" ") }, modifier = Modifier.weight(1f)) { Text("Validate", fontSize = 10.sp) }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = { runCatching { mesh = mesh.extrudeFace(0, 0.25f); message = "Face 0 extruded by 0.25 units." }.onFailure { message = it.message ?: "Extrusion failed." } }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7359D9))) { Text("Extrude face 0", fontSize = 10.sp) }
                OutlinedButton(onClick = { runCatching { mesh = mesh.subdivideFace(0); message = "Triangle face 0 subdivided." }.onFailure { message = it.message ?: "Subdivision needs a triangular face." } }) { Text("Subdivide face 0", fontSize = 10.sp) }
            }
            Text("VERTEX EDIT  •  SELECTED #" + selectedVertex, color = MeshAccent, fontSize = 9.sp)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                mesh.vertices.take(24).forEachIndexed { index, _ -> FilterChip(selected = selectedVertex == index, onClick = { selectedVertex = index }, label = { Text(index.toString(), fontSize = 9.sp) }) }
            }
            val v = mesh.vertices.getOrNull(selectedVertex)
            if (v != null) {
                Text("X " + "%.2f".format(v.x) + "   Y " + "%.2f".format(v.y) + "   Z " + "%.2f".format(v.z), color = Color.White, fontSize = 10.sp)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf("X−" to NovaVec3(-.1f,0f,0f), "X+" to NovaVec3(.1f,0f,0f), "Y−" to NovaVec3(0f,-.1f,0f), "Y+" to NovaVec3(0f,.1f,0f), "Z−" to NovaVec3(0f,0f,-.1f), "Z+" to NovaVec3(0f,0f,.1f)).forEach { (label, delta) ->
                        OutlinedButton(onClick = { runCatching { mesh = mesh.moveVertex(selectedVertex, delta) } }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 3.dp)) { Text(label, fontSize = 9.sp) }
                    }
                }
            }
            Text(if (issues.isEmpty()) "TOPOLOGY: VALID" else "TOPOLOGY: " + issues.size + " ISSUE(S)", color = if (issues.isEmpty()) Color(0xFF65D68A) else Color(0xFFFFC66D), fontSize = 9.sp)
            Text(message, color = Color(0xFF929AAF), fontSize = 9.sp)
            Text("Mesh edits are saved locally. Preview exports the edited topology as GLB and opens it in the native Filament Studio viewport.", color = Color(0xFF929AAF), fontSize = 9.sp)
            Button(onClick = {
                runCatching {
                    val editable = EditableMesh(
                        mesh.vertices.map { MeshPoint(it.x, it.y, it.z) },
                        mesh.faces.map { MeshPolygon(it.indices) }
                    )
                    exportEditableMeshToGlb(editable, mesh.objectName)
                }.onSuccess(onPreviewInFilament)
                    .onFailure { message = "Viewport preview failed: ${it.message ?: "invalid mesh"}" }
            }, modifier = Modifier.fillMaxWidth()) { Text("Preview edited mesh in Studio", fontSize = 10.sp) }
            OutlinedButton(onClick = { message = mesh.toObj().take(1800) }, modifier = Modifier.fillMaxWidth()) { Text("Generate OBJ preview", fontSize = 10.sp) }
            if (message.startsWith("# NOVA Mesh Lab")) Text(message, color = Color.White, fontSize = 8.sp, lineHeight = 11.sp)
        }
    }
}
