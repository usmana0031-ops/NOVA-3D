package com.nova3d.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import android.net.Uri
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.math.sqrt

/** Ray-casting hit test for a projected polygon. Points on an edge count as a hit. */
internal fun isPointInsidePolygon(point: Offset, polygon: List<Offset>): Boolean {
    if (polygon.size < 3) return false
    var inside = false
    var previous = polygon.last()
    for (current in polygon) {
        val dx = current.x - previous.x
        val dy = current.y - previous.y
        val cross = (point.x - previous.x) * dy - (point.y - previous.y) * dx
        val dot = (point.x - previous.x) * dx + (point.y - previous.y) * dy
        val lengthSquared = dx * dx + dy * dy
        if (kotlin.math.abs(cross) <= 0.75f && dot >= 0f && dot <= lengthSquared) return true
        if ((current.y > point.y) != (previous.y > point.y)) {
            val crossingX = (previous.x - current.x) * (point.y - current.y) /
                (previous.y - current.y) + current.x
            if (point.x < crossingX) inside = !inside
        }
        previous = current
    }
    return inside
}

/** Lightweight polygon mesh kernel used by NOVA's offline mesh workbench. */
data class MeshPoint(val x: Float, val y: Float, val z: Float) {
    operator fun plus(v: MeshPoint) = MeshPoint(x + v.x, y + v.y, z + v.z)
    operator fun minus(v: MeshPoint) = MeshPoint(x - v.x, y - v.y, z - v.z)
    operator fun times(s: Float) = MeshPoint(x * s, y * s, z * s)
    fun normalized(): MeshPoint { val n = sqrt(x*x + y*y + z*z).coerceAtLeast(1e-6f); return this * (1f/n) }
    fun finite() = x.isFinite() && y.isFinite() && z.isFinite()
}
data class MeshPolygon(val vertices: List<Int>)
data class EditableMesh(val vertices: List<MeshPoint>, val faces: List<MeshPolygon>) {
    fun validate(): List<String> {
        val errors = mutableListOf<String>()
        if (vertices.isEmpty()) errors += "Mesh has no vertices."
        if (faces.isEmpty()) errors += "Mesh has no faces."
        if (vertices.any { !it.finite() }) errors += "Mesh contains non-finite coordinates."
        val edgeUse = mutableMapOf<Pair<Int, Int>, Int>()
        faces.forEachIndexed { i, f ->
            if (f.vertices.size < 3) errors += "Face $i has fewer than three corners."
            if (f.vertices.distinct().size != f.vertices.size) errors += "Face $i repeats a vertex."
            if (f.vertices.any { it !in vertices.indices }) {
                errors += "Face $i references an invalid vertex."
            } else if (f.vertices.size >= 3) {
                val points = f.vertices.map { vertices[it] }
                val origin = points.first()
                var areaVector = MeshPoint(0f, 0f, 0f)
                for (corner in 1 until points.lastIndex) {
                    val a = points[corner] - origin
                    val b = points[corner + 1] - origin
                    areaVector += MeshPoint(
                        a.y * b.z - a.z * b.y,
                        a.z * b.x - a.x * b.z,
                        a.x * b.y - a.y * b.x
                    )
                }
                if (areaVector.x * areaVector.x + areaVector.y * areaVector.y + areaVector.z * areaVector.z < 1e-12f) {
                    errors += "Face $i is degenerate."
                }
                f.vertices.indices.forEach { corner ->
                    val a = f.vertices[corner]
                    val b = f.vertices[(corner + 1) % f.vertices.size]
                    val edge = if (a < b) a to b else b to a
                    edgeUse[edge] = (edgeUse[edge] ?: 0) + 1
                }
            }
        }
        if (edgeUse.values.any { it > 2 }) errors += "Mesh contains a non-manifold edge used by more than two faces."
        return errors
    }
    fun faceNormal(faceIndex: Int): MeshPoint {
        val ids = faces.getOrNull(faceIndex)?.vertices ?: return MeshPoint(0f,1f,0f)
        if (ids.size < 3 || ids.any { it !in vertices.indices }) return MeshPoint(0f,1f,0f)
        val a = vertices[ids[0]]; val b = vertices[ids[1]]; val c = vertices[ids[2]]
        val ab = b-a; val ac = c-a
        return MeshPoint(ab.y*ac.z-ab.z*ac.y, ab.z*ac.x-ab.x*ac.z, ab.x*ac.y-ab.y*ac.x).normalized()
    }
    fun extrudeFace(faceIndex: Int, distance: Float): EditableMesh {
        val face = faces.getOrNull(faceIndex) ?: return this
        if (face.vertices.size < 3 || face.vertices.any { it !in vertices.indices }) return this
        val offset = faceNormal(faceIndex) * distance.coerceIn(-5f,5f)
        val nextVertices = vertices + face.vertices.map { vertices[it] + offset }
        val base = vertices.size
        val top = face.vertices.indices.map { base + it }
        val walls = face.vertices.indices.map { i ->
            val j = (i+1) % face.vertices.size
            MeshPolygon(listOf(face.vertices[i], face.vertices[j], top[j], top[i]))
        }
        val replacement = walls + MeshPolygon(top)
        val nextFaces = faces.toMutableList().also {
            it.removeAt(faceIndex)
            it.addAll(faceIndex, replacement)
        }
        return copy(vertices = nextVertices, faces = nextFaces)
    }
    fun insetFace(faceIndex: Int, amount: Float): EditableMesh {
        val face = faces.getOrNull(faceIndex) ?: return this
        if (face.vertices.size < 3 || face.vertices.any { it !in vertices.indices }) return this
        val center = face.vertices.map { vertices[it] }.reduce { a,b -> a+b } * (1f/face.vertices.size)
        val t = amount.coerceIn(0.02f,0.48f)
        val inner = face.vertices.map { id -> vertices[id] * (1f-t) + center*t }
        val base = vertices.size
        val innerIds = inner.indices.map { base + it }
        val ring = face.vertices.indices.map { i ->
            val j=(i+1)%face.vertices.size
            MeshPolygon(listOf(face.vertices[i],face.vertices[j],innerIds[j],innerIds[i]))
        }
        val replacement = ring + MeshPolygon(innerIds)
        val nextFaces = faces.toMutableList().also {
            it.removeAt(faceIndex)
            it.addAll(faceIndex, replacement)
        }
        return copy(vertices = vertices + inner, faces = nextFaces)
    }
    fun subdivideFace(faceIndex: Int): EditableMesh {
        val face = faces.getOrNull(faceIndex) ?: return this
        if (face.vertices.size < 3 || face.vertices.any { it !in vertices.indices }) return this
        val center = face.vertices.map { vertices[it] }.reduce { a,b -> a+b } * (1f/face.vertices.size)
        val centerId = vertices.size
        val triangles = face.vertices.indices.map { i ->
            MeshPolygon(listOf(face.vertices[i], face.vertices[(i+1)%face.vertices.size], centerId))
        }
        val nextFaces = faces.toMutableList().also { it.removeAt(faceIndex); it.addAll(faceIndex, triangles) }
        return copy(vertices = vertices + center, faces = nextFaces)
    }
    fun flipNormals(): EditableMesh = copy(faces = faces.map { face -> MeshPolygon(face.vertices.reversed()) })
    fun mirror(axis: String): EditableMesh {
        require(axis in setOf("x", "y", "z")) { "Mirror axis must be x, y or z." }
        val mirrored = vertices.map { point ->
            when (axis) {
                "x" -> point.copy(x = -point.x)
                "y" -> point.copy(y = -point.y)
                else -> point.copy(z = -point.z)
            }
        }
        return copy(vertices = mirrored, faces = faces.map { MeshPolygon(it.vertices.reversed()) })
    }
    fun mergeByDistance(epsilon: Float = 0.0001f): EditableMesh {
        require(epsilon.isFinite() && epsilon > 0f) { "Merge tolerance must be a positive finite number." }
        val kept = mutableListOf<MeshPoint>()
        val remap = IntArray(vertices.size)
        vertices.forEachIndexed { index, point ->
            val match = kept.indexOfFirst { existing ->
                val dx = point.x - existing.x
                val dy = point.y - existing.y
                val dz = point.z - existing.z
                dx * dx + dy * dy + dz * dz <= epsilon * epsilon
            }
            if (match >= 0) remap[index] = match else {
                remap[index] = kept.size
                kept += point
            }
        }
        val cleanedFaces = faces.mapNotNull { face ->
            val mapped = face.vertices.map { id ->
                require(id in remap.indices) { "Face references an invalid vertex." }
                remap[id]
            }.distinct()
            if (mapped.size < 3) null else MeshPolygon(mapped)
        }
        return copy(vertices = kept, faces = cleanedFaces)
    }
    fun triangulateFace(faceIndex: Int): EditableMesh {
        val face = faces.getOrNull(faceIndex) ?: return this
        if (face.vertices.size <= 3 || face.vertices.any { it !in vertices.indices }) return this
        val triangles = (1 until face.vertices.lastIndex).map { corner ->
            MeshPolygon(listOf(face.vertices[0], face.vertices[corner], face.vertices[corner + 1]))
        }
        val nextFaces = faces.toMutableList().also {
            it.removeAt(faceIndex)
            it.addAll(faceIndex, triangles)
        }
        return copy(faces = nextFaces)
    }
    fun smooth(iterations: Int = 1, strength: Float = 0.25f): EditableMesh {
        var current = this
        repeat(iterations.coerceIn(1,8)) {
            val neighbours = current.vertices.indices.map { mutableSetOf<Int>() }.toMutableList()
            current.faces.forEach { f -> f.vertices.forEachIndexed { i, id ->
                val next=f.vertices[(i+1)%f.vertices.size]
                if(id in neighbours.indices && next in neighbours.indices) { neighbours[id].add(next); neighbours[next].add(id) }
            } }
            val nextVertices = current.vertices.mapIndexed { i, point ->
                val ids=neighbours[i]
                if(ids.isEmpty()) point else {
                    val average=ids.map { current.vertices[it] }.reduce { a,b -> a+b } * (1f/ids.size)
                    point*(1f-strength.coerceIn(0f,0.5f))+average*strength.coerceIn(0f,0.5f)
                }
            }
            current=current.copy(vertices=nextVertices)
        }
        return current
    }
    fun transform(translateX: Float = 0f, translateY: Float = 0f, translateZ: Float = 0f,
                   rotateXDegrees: Float = 0f, rotateYDegrees: Float = 0f, rotateZDegrees: Float = 0f,
                   uniformScale: Float = 1f): EditableMesh {
        require(listOf(translateX, translateY, translateZ, rotateXDegrees, rotateYDegrees, rotateZDegrees, uniformScale).all { it.isFinite() }) {
            "Mesh transform values must be finite."
        }
        require(uniformScale in 0.01f..100f) { "Mesh scale must be between 0.01 and 100." }
        val rx = Math.toRadians(rotateXDegrees.toDouble())
        val ry = Math.toRadians(rotateYDegrees.toDouble())
        val rz = Math.toRadians(rotateZDegrees.toDouble())
        val cx = kotlin.math.cos(rx).toFloat(); val sx = kotlin.math.sin(rx).toFloat()
        val cy = kotlin.math.cos(ry).toFloat(); val sy = kotlin.math.sin(ry).toFloat()
        val cz = kotlin.math.cos(rz).toFloat(); val sz = kotlin.math.sin(rz).toFloat()
        val center = if (vertices.isEmpty()) MeshPoint(0f, 0f, 0f) else
            vertices.reduce { a, b -> a + b } * (1f / vertices.size)
        val transformed = vertices.map { point ->
            val p = (point - center) * uniformScale
            val x1 = p.x
            val y1 = p.y * cx - p.z * sx
            val z1 = p.y * sx + p.z * cx
            val x2 = x1 * cy + z1 * sy
            val y2 = y1
            val z2 = -x1 * sy + z1 * cy
            val x3 = x2 * cz - y2 * sz
            val y3 = x2 * sz + y2 * cz
            val z3 = z2
            MeshPoint(x3 + center.x + translateX, y3 + center.y + translateY, z3 + center.z + translateZ)
        }
        return copy(vertices = transformed)
    }
    fun toObj(): String = buildString {
        append("# NOVA 3D editable polygon mesh\n")
        vertices.forEach { append("v ${it.x} ${it.y} ${it.z}\n") }
        faces.forEach { face -> append("f"); face.vertices.forEach { append(" ${it+1}") }; append("\n") }
    }
    companion object {
        fun fromObj(source: String): EditableMesh {
            val vertices = mutableListOf<MeshPoint>()
            val faces = mutableListOf<MeshPolygon>()
            source.lineSequence().forEachIndexed { lineIndex, raw ->
                val line = raw.substringBefore('#').trim()
                if (line.isEmpty()) return@forEachIndexed
                val parts = line.split(Regex("\\s+"))
                when (parts.first()) {
                    "v" -> {
                        require(parts.size >= 4) { "OBJ line ${lineIndex + 1}: vertex needs x, y and z." }
                        vertices += MeshPoint(parts[1].toFloat(), parts[2].toFloat(), parts[3].toFloat())
                    }
                    "f" -> {
                        require(parts.size >= 4) { "OBJ line ${lineIndex + 1}: face needs at least three vertices." }
                        val ids = parts.drop(1).map { token ->
                            val rawIndex = token.substringBefore('/').toIntOrNull()
                                ?: throw IllegalArgumentException("OBJ line ${lineIndex + 1}: invalid face index.")
                            val resolved = if (rawIndex > 0) rawIndex - 1 else vertices.size + rawIndex
                            require(resolved in vertices.indices) { "OBJ line ${lineIndex + 1}: face index is out of range." }
                            resolved
                        }
                        faces += MeshPolygon(ids)
                    }
                }
            }
            val mesh = EditableMesh(vertices, faces)
            val errors = mesh.validate()
            require(errors.isEmpty()) { errors.first() }
            return mesh
        }
        fun cube(): EditableMesh = EditableMesh(
            listOf(MeshPoint(-.5f,-.5f,-.5f),MeshPoint(.5f,-.5f,-.5f),MeshPoint(.5f,.5f,-.5f),MeshPoint(-.5f,.5f,-.5f),
                MeshPoint(-.5f,-.5f,.5f),MeshPoint(.5f,-.5f,.5f),MeshPoint(.5f,.5f,.5f),MeshPoint(-.5f,.5f,.5f)),
            listOf(MeshPolygon(listOf(0,3,2,1)),MeshPolygon(listOf(4,5,6,7)),MeshPolygon(listOf(0,1,5,4)),
                MeshPolygon(listOf(3,7,6,2)),MeshPolygon(listOf(0,4,7,3)),MeshPolygon(listOf(1,2,6,5)))
        )
    }
}

@Composable
fun MeshWorkbenchScreen(onOpenInStudio: (ByteArray) -> Unit = {}) {
    var mesh by remember { mutableStateOf(EditableMesh.cube()) }
    var selectedFace by remember { mutableIntStateOf(1) }
    var distance by remember { mutableFloatStateOf(0.25f) }
    var inset by remember { mutableFloatStateOf(0.18f) }
    var mirrorAxis by remember { mutableStateOf("x") }
    var message by remember { mutableStateOf("Cube mesh loaded • select a face and apply an operation.") }
    var viewYaw by remember { mutableFloatStateOf(0.72f) }
    var viewPitch by remember { mutableFloatStateOf(0.48f) }
    val context = LocalContext.current
    var pendingObj by remember { mutableStateOf("") }
    var pendingMeshProject by remember { mutableStateOf("") }
    var undo by remember { mutableStateOf<List<EditableMesh>>(emptyList()) }
    var redo by remember { mutableStateOf<List<EditableMesh>>(emptyList()) }
    val openMeshProject = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error("Unable to read NOVA mesh project.")
            parseEditableMeshProject(raw)
        }.onSuccess { imported ->
            undo = (undo + mesh).takeLast(20)
            redo = emptyList()
            mesh = imported
            selectedFace = 0
            message = "NOVA mesh project opened • ${imported.vertices.size} vertices, ${imported.faces.size} faces."
        }.onFailure { message = "Mesh project import failed: ${it.message ?: "invalid project"}" }
    }
    val saveMeshProject = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) runCatching {
            context.contentResolver.openOutputStream(uri)?.use { it.write(pendingMeshProject.toByteArray(Charsets.UTF_8)) }
                ?: error("Unable to open NOVA mesh project destination.")
        }.onSuccess { message = "NOVA mesh project saved with editable topology." }
            .onFailure { message = "Mesh project save failed: ${it.message}" }
        pendingMeshProject = ""
    }
    var pendingGlb by remember { mutableStateOf<ByteArray?>(null) }
    var moveX by remember { mutableFloatStateOf(0f) }
    var moveY by remember { mutableFloatStateOf(0f) }
    var moveZ by remember { mutableFloatStateOf(0f) }
    var rotateY by remember { mutableFloatStateOf(0f) }
    var scaleMesh by remember { mutableFloatStateOf(1f) }
    val openObj = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val result = runCatching {
                val source = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Unable to read OBJ file.")
                EditableMesh.fromObj(source)
            }
            result.onSuccess { imported ->
                undo = (undo + mesh).takeLast(20)
                redo = emptyList()
                mesh = imported
                selectedFace = 0
                message = "OBJ imported • ${imported.vertices.size} vertices, ${imported.faces.size} faces."
            }.onFailure { message = "OBJ import failed: ${it.message ?: "invalid file"}" }
        }
    }
    val saveObj = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("model/obj")) { uri: Uri? ->
        if (uri != null) {
            val result = runCatching {
                val stream = context.contentResolver.openOutputStream(uri) ?: error("Unable to open OBJ destination.")
                stream.use { it.write(pendingObj.toByteArray(Charsets.UTF_8)) }
            }
            message = if (result.isSuccess) "OBJ mesh saved successfully." else "OBJ save failed: ${result.exceptionOrNull()?.message ?: "unknown error"}"
        }
        pendingObj = ""
    }
    val saveGlb = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("model/gltf-binary")) { uri: Uri? ->
        if (uri != null) {
            val result = runCatching {
                val stream = context.contentResolver.openOutputStream(uri) ?: error("Unable to open GLB destination.")
                stream.use { it.write(pendingGlb ?: error("No GLB export is ready.")) }
            }
            message = if (result.isSuccess) "GLB exported • open Studio > Assets > Import GLB to view this edited mesh in Filament."
                else "GLB export failed: ${result.exceptionOrNull()?.message ?: "unknown error"}"
        }
        pendingGlb = null
    }
    fun apply(next: EditableMesh, label: String) {
        val errors=next.validate()
        if(errors.isNotEmpty()) { message="Operation blocked: ${errors.first()}"; return }
        undo=(undo+mesh).takeLast(20); redo=emptyList(); mesh=next
        selectedFace=(next.faces.size-1).coerceAtLeast(0)
        message="$label complete • topology validated."
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Text("NOVA MESH LAB", style=MaterialTheme.typography.labelSmall, color=MaterialTheme.colorScheme.secondary)
        Text("Polygon modelling workbench", style=MaterialTheme.typography.headlineSmall)
        Text("Offline mesh kernel • non-destructive history • topology checks", style=MaterialTheme.typography.bodySmall)
        Card {
            Column(Modifier.padding(10.dp), verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceBetween) {
                    Text("LIVE MESH VIEWPORT", style=MaterialTheme.typography.labelMedium)
                    Text("DRAG TO ORBIT • TAP A FACE", style=MaterialTheme.typography.labelSmall, color=MaterialTheme.colorScheme.secondary)
                }
                Canvas(
                    Modifier.fillMaxWidth().height(250.dp)
                        .pointerInput(mesh, viewYaw, viewPitch) {
                            detectTapGestures { tap ->
                                val scale = minOf(size.width, size.height) * 0.72f
                                fun project(point: MeshPoint): Offset {
                                    val cy = cos(viewYaw); val sy = sin(viewYaw)
                                    val cp = cos(viewPitch); val sp = sin(viewPitch)
                                    val px = point.x * cy - point.z * sy
                                    val pz = point.x * sy + point.z * cy
                                    val py = point.y * cp - pz * sp
                                    return Offset(size.width / 2f + px * scale, size.height / 2f - py * scale)
                                }
                                // Match the visible polygon under the finger, not merely its nearest centre.
                                val drawOrder = mesh.faces.indices.sortedByDescending { index ->
                                    mesh.faces[index].vertices.filter { it in mesh.vertices.indices }
                                        .map { id ->
                                            val p = mesh.vertices[id]
                                            p.x * sin(viewYaw) + p.z * cos(viewYaw)
                                        }.average()
                                }
                                val hit = drawOrder.asReversed().firstOrNull { index ->
                                    val ids = mesh.faces[index].vertices
                                    ids.size >= 3 && ids.all { it in mesh.vertices.indices } &&
                                        isPointInsidePolygon(tap, ids.map { project(mesh.vertices[it]) })
                                }
                                if (hit != null) selectedFace = hit
                            }
                        }
                        .pointerInput(Unit) {
                            detectDragGestures { change, drag ->
                                change.consume()
                                viewYaw += drag.x * 0.009f
                                viewPitch = (viewPitch - drag.y * 0.009f).coerceIn(-1.25f, 1.25f)
                            }
                        }
                ) {
                    drawRect(Color(0xFF101827))
                    val scale = minOf(size.width, size.height) * 0.72f
                    fun project(point: MeshPoint): Offset {
                        val cy = cos(viewYaw); val sy = sin(viewYaw)
                        val cp = cos(viewPitch); val sp = sin(viewPitch)
                        val px = point.x * cy - point.z * sy
                        val pz = point.x * sy + point.z * cy
                        val py = point.y * cp - pz * sp
                        return Offset(size.width / 2f + px * scale, size.height / 2f - py * scale)
                    }
                    val orderedFaces = mesh.faces.indices.sortedByDescending { index ->
                        mesh.faces[index].vertices.filter { it in mesh.vertices.indices }
                            .map { id ->
                                val p = mesh.vertices[id]
                                p.x * sin(viewYaw) + p.z * cos(viewYaw)
                            }.average()
                    }
                    orderedFaces.forEach { index ->
                        val face = mesh.faces[index]
                        if (face.vertices.size >= 3 && face.vertices.all { it in mesh.vertices.indices }) {
                            val points = face.vertices.map { project(mesh.vertices[it]) }
                            val path = Path().apply {
                                moveTo(points.first().x, points.first().y)
                                points.drop(1).forEach { lineTo(it.x, it.y) }
                                close()
                            }
                            val tint = if (index == selectedFace) Color(0xFFFFB74D) else Color(0xFF56D9E8)
                            drawPath(path, tint.copy(alpha = if (index == selectedFace) 0.78f else 0.34f))
                            drawPath(path, tint, style = Stroke(width = if (index == selectedFace) 4f else 2f))
                            val center = points.reduce { a, b -> Offset(a.x + b.x, a.y + b.y) } * (1f / points.size)
                            drawCircle(Color.White, radius = 3.5f, center = center)
                        }
                    }
                    drawLine(Color(0xFF9274FF).copy(alpha = .55f), Offset(12f, size.height - 18f), Offset(58f, size.height - 18f), 2f)
                    drawLine(Color(0xFF56D9E8).copy(alpha = .55f), Offset(12f, size.height - 18f), Offset(12f, size.height - 58f), 2f)
                }
                Text("Selected face ${selectedFace + 1} • ${mesh.faces.getOrNull(selectedFace)?.vertices?.size ?: 0} corners • Orbit with one finger", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { viewYaw = 0.72f; viewPitch = 0.48f }, modifier = Modifier.fillMaxWidth()) { Text("Reset viewport angle") }
            }
        }
        Card { Column(Modifier.padding(14.dp), verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Text("MESH STATISTICS", style=MaterialTheme.typography.labelMedium)
            Text("Vertices: ${mesh.vertices.size}    Faces: ${mesh.faces.size}")
            Text("Selected face: ${selectedFace+1} / ${mesh.faces.size}")
            Text("Topology: ${if(mesh.validate().isEmpty()) "Valid" else "Needs repair"}")
            Text(message, style=MaterialTheme.typography.bodySmall)
        } }
        Card { Column(Modifier.padding(14.dp), verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("FACE SELECTION", style=MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick={ selectedFace=(selectedFace-1).coerceAtLeast(0) }, enabled=selectedFace>0) { Text("Previous") }
                OutlinedButton(onClick={ selectedFace=(selectedFace+1).coerceAtMost(mesh.faces.lastIndex) }, enabled=selectedFace<mesh.faces.lastIndex) { Text("Next") }
            }
            Text("Corners: ${mesh.faces.getOrNull(selectedFace)?.vertices?.size ?: 0}")
            Text("Normal: ${mesh.faceNormal(selectedFace).let { "(${"%.2f".format(it.x)}, ${"%.2f".format(it.y)}, ${"%.2f".format(it.z)})" }}")
        } }
        Card { Column(Modifier.padding(14.dp), verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("EXTRUDE FACE", style=MaterialTheme.typography.titleMedium)
            Text("Distance: ${"%.2f".format(distance)}")
            Slider(value=distance,onValueChange={distance=it},valueRange=-2f..2f)
            Button(onClick={apply(mesh.extrudeFace(selectedFace,distance),"Extrude")},modifier=Modifier.fillMaxWidth()) { Text("Extrude selected face") }
        } }
        Card { Column(Modifier.padding(14.dp), verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("INSET / BEVEL RING", style=MaterialTheme.typography.titleMedium)
            Text("Inset amount: ${"%.2f".format(inset)}")
            Slider(value=inset,onValueChange={inset=it},valueRange=.02f..0.48f)
            Button(onClick={apply(mesh.insetFace(selectedFace,inset),"Inset")},modifier=Modifier.fillMaxWidth()) { Text("Inset selected face") }
            OutlinedButton(onClick={apply(mesh.subdivideFace(selectedFace),"Subdivide")},modifier=Modifier.fillMaxWidth()) { Text("Subdivide selected face") }
            OutlinedButton(onClick={apply(mesh.triangulateFace(selectedFace),"Triangulate")},modifier=Modifier.fillMaxWidth()) { Text("Triangulate selected face") }
        } }
        Card { Column(Modifier.padding(14.dp), verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("WHOLE MESH TRANSFORM", style=MaterialTheme.typography.titleMedium)
            Text("Move X: ${"%.2f".format(moveX)}")
            Slider(value=moveX, onValueChange={moveX=it}, valueRange=-2f..2f)
            Text("Move Y: ${"%.2f".format(moveY)}")
            Slider(value=moveY, onValueChange={moveY=it}, valueRange=-2f..2f)
            Text("Move Z: ${"%.2f".format(moveZ)}")
            Slider(value=moveZ, onValueChange={moveZ=it}, valueRange=-2f..2f)
            Text("Rotate Y: ${rotateY.toInt()}°")
            Slider(value=rotateY, onValueChange={rotateY=it}, valueRange=-180f..180f)
            Text("Uniform scale: ${"%.2f".format(scaleMesh)}×")
            Slider(value=scaleMesh, onValueChange={scaleMesh=it}, valueRange=.1f..3f)
            Button(onClick={apply(mesh.transform(moveX,moveY,moveZ,rotateYDegrees=rotateY,uniformScale=scaleMesh),"Transform")}, modifier=Modifier.fillMaxWidth()) { Text("Apply whole-mesh transform") }
            OutlinedButton(onClick={moveX=0f;moveY=0f;moveZ=0f;rotateY=0f;scaleMesh=1f}, modifier=Modifier.fillMaxWidth()) { Text("Reset transform controls") }
        } }
        Card { Column(Modifier.padding(14.dp), verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("MESH TRANSFORMS", style=MaterialTheme.typography.titleMedium)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("x", "y", "z").forEachIndexed { index, axis ->
                    SegmentedButton(
                        selected = mirrorAxis == axis,
                        onClick = { mirrorAxis = axis },
                        shape = SegmentedButtonDefaults.itemShape(index, 3)
                    ) { Text(axis.uppercase()) }
                }
            }
            OutlinedButton(onClick = { apply(mesh.mirror(mirrorAxis), "Mirror ${mirrorAxis.uppercase()}") }, modifier = Modifier.fillMaxWidth()) { Text("Mirror mesh across axis") }
            OutlinedButton(onClick = { runCatching { mesh.mergeByDistance() }.onSuccess { apply(it, "Merge by distance") }.onFailure { message = "Merge failed: ${it.message}" } }, modifier = Modifier.fillMaxWidth()) { Text("Merge duplicate vertices") }
            Text("MESH REFINEMENT", style=MaterialTheme.typography.titleMedium)
            Button(onClick={apply(mesh.smooth(1,.2f),"Smooth")},modifier=Modifier.fillMaxWidth()) { Text("Smooth vertices") }
            OutlinedButton(onClick={apply(mesh.flipNormals(),"Flip normals")},modifier=Modifier.fillMaxWidth()) { Text("Flip all face normals") }
            Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick={
                    if(undo.isNotEmpty()){redo=(redo+mesh).takeLast(20);mesh=undo.last();undo=undo.dropLast(1);selectedFace=selectedFace.coerceAtMost(mesh.faces.lastIndex);message="Undo restored previous mesh."}
                },enabled=undo.isNotEmpty(),modifier=Modifier.weight(1f)) { Text("Undo") }
                OutlinedButton(onClick={
                    if(redo.isNotEmpty()){undo=(undo+mesh).takeLast(20);mesh=redo.last();redo=redo.dropLast(1);selectedFace=selectedFace.coerceAtMost(mesh.faces.lastIndex);message="Redo restored next mesh state."}
                },enabled=redo.isNotEmpty(),modifier=Modifier.weight(1f)) { Text("Redo") }
            }
            OutlinedButton(onClick={mesh=EditableMesh.cube();selectedFace=1;undo=emptyList();redo=emptyList();message="Reset to clean cube mesh."},modifier=Modifier.fillMaxWidth()) { Text("Reset mesh") }
        } }
        Card { Column(Modifier.padding(14.dp), verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Text("OBJ PREVIEW", style=MaterialTheme.typography.titleMedium)
            Text("OBJ text generated: ${mesh.toObj().lineSequence().count()} lines", style=MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { openMeshProject.launch(arrayOf("application/json", "text/*")) }, modifier = Modifier.fillMaxWidth()) { Text("Open NOVA mesh project") }
            OutlinedButton(onClick = { pendingMeshProject = serializeEditableMeshProject(mesh); saveMeshProject.launch("nova_mesh_project.json") }, modifier = Modifier.fillMaxWidth()) { Text("Save editable NOVA mesh project") }
            OutlinedButton(onClick={ openObj.launch(arrayOf("text/*", "application/octet-stream", "model/obj")) },modifier=Modifier.fillMaxWidth()) { Text("Import OBJ mesh") }
            Button(onClick={ pendingObj=mesh.toObj(); saveObj.launch("nova_mesh.obj") },modifier=Modifier.fillMaxWidth()) { Text("Export mesh as OBJ") }
            Button(
                onClick = {
                    runCatching { exportEditableMeshToGlb(mesh, "NOVA Mesh Lab") }
                        .onSuccess { pendingGlb = it; saveGlb.launch("nova_mesh_lab.glb") }
                        .onFailure { message = "GLB export failed: ${it.message ?: "invalid mesh"}" }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Export editable mesh as GLB") }
            Button(
                onClick = {
                    runCatching { exportEditableMeshToGlb(mesh, "NOVA Mesh Lab") }
                        .onSuccess { bytes ->
                            runCatching { onOpenInStudio(bytes) }
                                .onSuccess { message = "Mesh sent to Studio • imported into the active project." }
                                .onFailure { message = "Send to Studio failed: ${it.message ?: "unknown error"}" }
                        }
                        .onFailure { message = "GLB export failed: ${it.message ?: "invalid mesh"}" }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Send edited mesh to Studio") }
            Text("Send to Studio stores a validated GLB in the active project's private assets and opens it in the Filament viewport. OBJ and editable Mesh Lab project export remain available.", style=MaterialTheme.typography.bodySmall, color=MaterialTheme.colorScheme.secondary)
        } }
    }
}
