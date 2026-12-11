package com.nova3d.mobile

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import kotlin.math.*

/* UV mapping document. Coordinates are normalized to the 0..1 texture square. */
internal data class NovaUv(val u: Float, val v: Float)
internal data class NovaUvDocument(val points: List<NovaUv>, val faces: List<List<Int>>) {
    fun validate(): List<String> = buildList {
        if (points.isEmpty()) add("UV document has no coordinates.")
        if (faces.isEmpty()) add("UV document has no faces.")
        if (points.any { !it.u.isFinite() || !it.v.isFinite() || it.u !in 0f..1f || it.v !in 0f..1f }) add("UV coordinates must be finite and inside 0..1.")
        if (faces.any { face -> face.size < 3 || face.any { it !in points.indices } }) add("A UV face contains invalid coordinate indices.")
    }
    fun move(index: Int, u: Float, v: Float) = copy(points = points.toMutableList().also {
        require(index in it.indices)
        it[index] = NovaUv(u.coerceIn(0f,1f), v.coerceIn(0f,1f))
    })
    fun toJson(): String = JSONObject().put("format","nova-uv").put("version",1)
        .put("points", JSONArray().apply { points.forEach { put(JSONArray(listOf(it.u,it.v))) } })
        .put("faces", JSONArray().apply { faces.forEach { put(JSONArray(it)) } }).toString(2)
    companion object {
        fun cube(): NovaUvDocument {
            val p = mutableListOf<NovaUv>()
            val f = mutableListOf<List<Int>>()
            repeat(6) { face ->
                val x = (face % 3) / 3f
                val y = (face / 3) / 2f
                val start = p.size
                p += listOf(NovaUv(x,y),NovaUv(x+1f/3f,y),NovaUv(x+1f/3f,y+.5f),NovaUv(x,y+.5f))
                f += listOf(start,start+1,start+2,start+3)
            }
            return NovaUvDocument(p,f)
        }
    }
}

internal fun createNovaCheckerTexture(size: Int = 512, cells: Int = 8): Bitmap {
    require(size in 64..2048 && cells in 2..32)
    val bitmap = Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val cell = size.toFloat()/cells
    for (y in 0 until cells) for (x in 0 until cells) {
        paint.color = if ((x+y)%2==0) AndroidColor.rgb(55,66,91) else AndroidColor.rgb(115,91,181)
        canvas.drawRect(x*cell,y*cell,(x+1)*cell,(y+1)*cell,paint)
    }
    paint.color = AndroidColor.WHITE
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = max(1f,size/256f)
    canvas.drawRect(0f,0f,size.toFloat(),size.toFloat(),paint)
    return bitmap
}

@Composable
fun UvTextureStudioScreen() {
    var document by remember { mutableStateOf(NovaUvDocument.cube()) }
    var selected by remember { mutableIntStateOf(0) }
    var cells by remember { mutableIntStateOf(8) }
    var status by remember { mutableStateOf("Cube UV layout ready • select a UV point to edit.") }
    var texture by remember { mutableStateOf(createNovaCheckerTexture()) }
    val context = LocalContext.current
    var pendingPng by remember { mutableStateOf<ByteArray?>(null) }
    var pendingJson by remember { mutableStateOf("") }
    var importedUvGlb by remember { mutableStateOf<ByteArray?>(null) }
    var pendingUvGlb by remember { mutableStateOf<ByteArray?>(null) }
    var uvScaleU by remember { mutableFloatStateOf(1f) }
    var uvScaleV by remember { mutableFloatStateOf(1f) }
    var uvOffsetU by remember { mutableFloatStateOf(0f) }
    var uvOffsetV by remember { mutableFloatStateOf(0f) }
    val savePng = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri: Uri? ->
        if (uri != null) runCatching {
            context.contentResolver.openOutputStream(uri)?.use { it.write(pendingPng ?: error("No texture generated.")) } ?: error("Cannot open texture destination.")
        }.onSuccess { status = "Texture PNG exported." }.onFailure { status = "Texture export failed: ${it.message}" }
    }
    val saveUv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) runCatching {
            context.contentResolver.openOutputStream(uri)?.use { it.write(pendingJson.toByteArray()) } ?: error("Cannot open UV destination.")
        }.onSuccess { status = "UV layout JSON exported." }.onFailure { status = "UV export failed: ${it.message}" }
    }
    val openUvGlb = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Cannot read selected GLB.")
        }.onSuccess { importedUvGlb = it; status = "Imported GLB loaded for UV editing." }
            .onFailure { status = "GLB import failed: ${it.message}" }
    }
    val saveUvGlb = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("model/gltf-binary")) { uri: Uri? ->
        if (uri != null) runCatching {
            context.contentResolver.openOutputStream(uri)?.use { it.write(pendingUvGlb ?: error("No transformed GLB.")) } ?: error("Cannot open GLB destination.")
        }.onSuccess { status = "UV-edited GLB exported." }.onFailure { status = "GLB export failed: ${it.message}" }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("NOVA UV / TEXTURE STUDIO", style=MaterialTheme.typography.titleLarge)
        Text("Editable normalized UV coordinates • procedural offline texture • JSON/PNG export", style=MaterialTheme.typography.bodySmall)
        Card { Column(Modifier.padding(12.dp), verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("UV ATLAS", style=MaterialTheme.typography.titleMedium)
            Canvas(Modifier.fillMaxWidth().aspectRatio(1f).background(Color(0xFF101522))) {
                val cellW=size.width/3f; val cellH=size.height/2f
                for (face in 0 until 6) {
                    val x=(face%3)*cellW; val y=(face/3)*cellH
                    drawRect(Color(0xFF28334A),Offset(x,y),androidx.compose.ui.geometry.Size(cellW,cellH))
                    drawRect(Color(0xFF9274FF),Offset(x+3,y+3),androidx.compose.ui.geometry.Size(cellW-6,cellH-6),style=androidx.compose.ui.graphics.drawscope.Stroke(2f))
                }
                document.points.forEachIndexed { i,p ->
                    val x=p.u*size.width; val y=(1f-p.v)*size.height
                    drawCircle(if(i==selected) Color(0xFFFFC66D) else Color(0xFF56D9E8),radius=if(i==selected) 9f else 5f,center=Offset(x,y))
                }
                document.faces.forEach { face ->
                    for(i in face.indices) {
                        val a=document.points[face[i]]; val b=document.points[face[(i+1)%face.size]]
                        drawLine(Color.White.copy(alpha=.8f),Offset(a.u*size.width,(1-a.v)*size.height),Offset(b.u*size.width,(1-b.v)*size.height),2f)
                    }
                }
            }
            Text("Selected UV point: ${selected+1} / ${document.points.size}")
            Slider(value=document.points.getOrNull(selected)?.u ?: 0f,onValueChange={ u -> document=document.move(selected,u,document.points[selected].v) })
            Text("U: ${"%.3f".format(document.points[selected].u)}")
            Slider(value=document.points.getOrNull(selected)?.v ?: 0f,onValueChange={ v -> document=document.move(selected,document.points[selected].u,v) })
            Text("V: ${"%.3f".format(document.points[selected].v)}")
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick={selected=(selected-1).coerceAtLeast(0)},modifier=Modifier.weight(1f)) { Text("Previous") }
                OutlinedButton(onClick={selected=(selected+1).coerceAtMost(document.points.lastIndex)},modifier=Modifier.weight(1f)) { Text("Next point") }
            }
        } }
        Card { Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("PROCEDURAL CHECKER TEXTURE",style=MaterialTheme.typography.titleMedium)
            androidx.compose.foundation.Image(texture.asImageBitmap(),contentDescription="Generated checker texture",modifier=Modifier.fillMaxWidth().aspectRatio(1f))
            Text("Checker cells: $cells")
            Slider(value=cells.toFloat(),onValueChange={cells=it.roundToInt().coerceIn(2,32)},valueRange=2f..32f,steps=29)
            Button(onClick={texture=createNovaCheckerTexture(512,cells);status="Procedural texture regenerated."},modifier=Modifier.fillMaxWidth()) { Text("Generate texture") }
            OutlinedButton(onClick={
                val out=ByteArrayOutputStream(); texture.compress(Bitmap.CompressFormat.PNG,100,out); pendingPng=out.toByteArray(); savePng.launch("nova_texture.png")
            },modifier=Modifier.fillMaxWidth()) { Text("Export texture PNG") }
            OutlinedButton(onClick={pendingJson=document.toJson();saveUv.launch("nova_uv_layout.json")},modifier=Modifier.fillMaxWidth()) { Text("Export UV layout JSON") }
        } }
        Card { Column(Modifier.padding(12.dp), verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("IMPORTED GLB UV EDITOR", style=MaterialTheme.typography.titleMedium)
            Text(if(importedUvGlb==null) "Load a GLB to transform its actual TEXCOORD_0 data." else "Imported model loaded • UV edits affect supported mesh primitives.", style=MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick={openUvGlb.launch(arrayOf("model/gltf-binary","application/octet-stream"))},modifier=Modifier.fillMaxWidth()) { Text("Import GLB for UV editing") }
            Text("U scale: ${"%.2f".format(uvScaleU)}×")
            Slider(value=uvScaleU,onValueChange={uvScaleU=it},valueRange=.1f..4f)
            Text("V scale: ${"%.2f".format(uvScaleV)}×")
            Slider(value=uvScaleV,onValueChange={uvScaleV=it},valueRange=.1f..4f)
            Text("U offset: ${"%.2f".format(uvOffsetU)}")
            Slider(value=uvOffsetU,onValueChange={uvOffsetU=it},valueRange=-1f..1f)
            Text("V offset: ${"%.2f".format(uvOffsetV)}")
            Slider(value=uvOffsetV,onValueChange={uvOffsetV=it},valueRange=-1f..1f)
            Button(
                onClick={
                    runCatching { transformGlbUv0(importedUvGlb ?: error("Import a GLB first."),uvScaleU,uvScaleV,uvOffsetU,uvOffsetV) }
                        .onSuccess { pendingUvGlb=it; status="Imported mesh UV coordinates transformed. Export the edited GLB." }
                        .onFailure { status="UV edit failed: ${it.message}" }
                },
                enabled=importedUvGlb!=null,
                modifier=Modifier.fillMaxWidth()
            ) { Text("Apply UV transform to imported model") }
            OutlinedButton(
                onClick={
                    runCatching {
                        val out=ByteArrayOutputStream()
                        texture.compress(Bitmap.CompressFormat.PNG,100,out)
                        embedPngTextureInGlb(pendingUvGlb ?: importedUvGlb ?: error("Import a GLB first."),out.toByteArray())
                    }.onSuccess { pendingUvGlb=it; status="Generated checker PNG embedded as a GLB material on all mesh primitives." }
                        .onFailure { status="Texture embedding failed: ${it.message}" }
                },
                enabled=importedUvGlb!=null,
                modifier=Modifier.fillMaxWidth()
            ) { Text("Embed checker texture into imported GLB") }
            OutlinedButton(
                onClick={pendingUvGlb?.let{saveUvGlb.launch("nova_uv_textured.glb")} ?: run{status="Apply a UV transform or embed a texture before exporting."}},
                enabled=pendingUvGlb!=null,
                modifier=Modifier.fillMaxWidth()
            ) { Text("Export edited / textured GLB") }
        } }
        Text(status,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.secondary)
    }
}

/* Lightweight skeletal rig data with normalized per-vertex weights and pose evaluation. */
internal data class NovaBone(val id:String,val name:String,val parentId:String?,val x:Float,val y:Float,val z:Float,val rotation:Float=0f)
internal data class NovaInfluence(val boneId:String,val weight:Float)
internal data class NovaRigPoint(val id:String,val x:Float,val y:Float)
internal fun evaluateNovaRigPose(bones:List<NovaBone>, keyframes:List<NovaRigKeyframe>, frame:Int):List<NovaRigPoint> {
    data class World(val x:Float,val y:Float,val angle:Double)
    val byId=bones.associateBy{it.id}
    val cache=mutableMapOf<String,World>()
    val visiting=mutableSetOf<String>()
    fun resolve(b:NovaBone):World {
        cache[b.id]?.let{return it}
        require(visiting.add(b.id)){"Rig hierarchy contains a cycle."}
        val parent=b.parentId?.let{byId[it]?.let(::resolve)}
        val pa=parent?.angle ?: 0.0
        val c=kotlin.math.cos(pa).toFloat();val s=kotlin.math.sin(pa).toFloat()
        val result=World(
            (parent?.x ?: 0f)+c*b.x-s*b.y,
            (parent?.y ?: 0f)+s*b.x+c*b.y,
            pa+Math.toRadians((evaluateNovaRigRotation(b.id,keyframes,frame) ?: b.rotation).toDouble())
        )
        visiting.remove(b.id)
        cache[b.id]=result
        return result
    }
    bones.forEach(::resolve)
    return bones.map{b->cache.getValue(b.id).let{NovaRigPoint(b.id,it.x,it.y)}}
}

internal data class NovaRigKeyframe(val boneId:String,val frame:Int,val rotation:Float)

internal data class NovaRigProjectBundle(val rig:NovaRigDocument,val keyframes:List<NovaRigKeyframe>)
internal fun serializeNovaRigProject(rig:NovaRigDocument,keyframes:List<NovaRigKeyframe>):String {
    require(rig.validate().isEmpty()) { rig.validate().joinToString() }
    require(keyframes.all { key -> key.boneId in rig.bones.map { it.id } && key.frame in 0..120 && key.rotation.isFinite() }) { "Animation keys contain an invalid bone, frame or rotation." }
    return JSONObject().put("format","nova-rig-project").put("version",1)
        .put("rig",JSONObject(rig.toJson()))
        .put("keyframes",JSONArray().apply { keyframes.sortedWith(compareBy<NovaRigKeyframe>{it.frame}.thenBy{it.boneId}).forEach { put(JSONObject().put("bone",it.boneId).put("frame",it.frame).put("rotation",it.rotation)) } })
        .toString(2)
}
internal fun parseNovaRigProject(raw:String):NovaRigProjectBundle {
    val root=JSONObject(raw)
    if(root.optString("format")=="nova-rig") return NovaRigProjectBundle(NovaRigDocument.fromJson(raw),emptyList())
    require(root.optString("format")=="nova-rig-project" && root.optInt("version") == 1) { "File is not a supported NOVA rig project." }
    val rig=NovaRigDocument.fromJson(root.getJSONObject("rig").toString())
    val keys=root.optJSONArray("keyframes") ?: JSONArray()
    val keyframes=(0 until keys.length()).map { i ->
        val key=keys.getJSONObject(i)
        NovaRigKeyframe(key.getString("bone"),key.getInt("frame"),key.getDouble("rotation").toFloat())
    }
    require(keyframes.all { it.boneId in rig.bones.map { bone -> bone.id } && it.frame in 0..120 && it.rotation.isFinite() }) { "Rig project contains invalid animation keys." }
    return NovaRigProjectBundle(rig,keyframes)
}
internal fun evaluateNovaRigRotation(boneId:String,keyframes:List<NovaRigKeyframe>,frame:Int):Float? {
    val keys=keyframes.filter{it.boneId==boneId}.sortedBy{it.frame}
    if(keys.isEmpty()) return null
    val before=keys.lastOrNull{it.frame<=frame}
    val after=keys.firstOrNull{it.frame>=frame}
    if(before==null) return after?.rotation
    if(after==null || before.frame==after.frame) return before.rotation
    val delta=((after.rotation-before.rotation+540f)%360f)-180f
    val t=(frame-before.frame).toFloat()/(after.frame-before.frame)
    return before.rotation+delta*t
}
internal data class NovaRigDocument(val bones:List<NovaBone>,val weights:Map<Int,List<NovaInfluence>>) {
    fun validate():List<String> = buildList {
        if(bones.isEmpty()) add("Rig has no bones.")
        if(bones.map{it.id}.distinct().size!=bones.size) add("Bone IDs must be unique.")
        if(bones.any{it.parentId!=null && bones.none{p->p.id==it.parentId}}) add("A bone references a missing parent.")
        if(bones.count{it.parentId==null}!=1) add("Rig hierarchy must have exactly one root bone.")
        if(bones.any{bone ->
            val visited=mutableSetOf<String>()
            var cursor:NovaBone?=bone
            var cycle=false
            while(cursor!=null) {
                if(!visited.add(cursor.id)){cycle=true;break}
                cursor=cursor.parentId?.let{id->bones.firstOrNull{it.id==id}}
            }
            cycle
        }) add("Rig hierarchy contains a parent cycle.")
        if(bones.any{!it.x.isFinite()||!it.y.isFinite()||!it.z.isFinite()||!it.rotation.isFinite()}) add("Bone transforms must be finite.")
        if(weights.keys.any{it<0} || weights.values.flatten().any{it.boneId !in bones.map{b->b.id} || !it.weight.isFinite() || it.weight<0f}) add("Skin weights contain invalid influences.")
    }
    fun normalizedWeights(vertex:Int):List<NovaInfluence> {
        val valid=weights[vertex].orEmpty().filter{it.boneId in bones.map{b->b.id} && it.weight>0f}
        val sum=valid.sumOf{it.weight.toDouble()}.toFloat()
        return if(sum<=1e-8f) emptyList() else valid.map{it.copy(weight=it.weight/sum)}
    }
    fun setWeight(vertex:Int,boneId:String,weight:Float):NovaRigDocument {
        require(vertex in 0..100000 && bones.any{it.id==boneId} && weight.isFinite())
        val current=weights[vertex].orEmpty().filterNot{it.boneId==boneId}
        return copy(weights=weights+(vertex to (current+NovaInfluence(boneId,weight.coerceIn(0f,1f)))))
    }
    fun toJson():String=JSONObject().put("format","nova-rig").put("version",1)
        .put("bones",JSONArray().apply{bones.forEach{put(JSONObject().put("id",it.id).put("name",it.name).put("parent",it.parentId).put("x",it.x).put("y",it.y).put("z",it.z).put("rotation",it.rotation))}})
        .put("weights",JSONObject().apply{weights.keys.sorted().forEach{vertex->put(vertex.toString(),JSONArray().apply{normalizedWeights(vertex).forEach{put(JSONObject().put("bone",it.boneId).put("weight",it.weight))}})}}).toString(2)
    companion object {
        fun fromJson(raw:String):NovaRigDocument {
            val root=JSONObject(raw)
            require(root.optString("format")=="nova-rig") { "File is not a NOVA rig document." }
            val boneArray=root.optJSONArray("bones") ?: error("Rig has no bone list.")
            val bones=(0 until boneArray.length()).map { i ->
                val b=boneArray.getJSONObject(i)
                NovaBone(b.getString("id"),b.getString("name"),b.optString("parent").takeIf{it!="null"&&it.isNotBlank()},b.optDouble("x").toFloat(),b.optDouble("y").toFloat(),b.optDouble("z").toFloat(),b.optDouble("rotation",0.0).toFloat())
            }
            val weightObject=root.optJSONObject("weights") ?: JSONObject()
            val weights=mutableMapOf<Int,List<NovaInfluence>>()
            val keys=weightObject.keys()
            while(keys.hasNext()) {
                val key=keys.next()
                val vertex=key.toIntOrNull() ?: continue
                val values=weightObject.optJSONArray(key) ?: continue
                weights[vertex]=(0 until values.length()).mapNotNull { index ->
                    values.optJSONObject(index)?.let { NovaInfluence(it.getString("bone"),it.getDouble("weight").toFloat()) }
                }
            }
            return NovaRigDocument(bones,weights).also { require(it.validate().isEmpty()) { it.validate().joinToString() } }
        }
        fun humanoid():NovaRigDocument {
            val ids=listOf("root","spine","head","arm_l","arm_r","leg_l","leg_r")
            val bones=listOf(
                NovaBone("root","Root",null,0f,0f,0f),
                NovaBone("spine","Spine","root",0f,.35f,0f),
                NovaBone("head","Head","spine",0f,.75f,0f),
                NovaBone("arm_l","Left Arm","spine",-.35f,.48f,0f),
                NovaBone("arm_r","Right Arm","spine",.35f,.48f,0f),
                NovaBone("leg_l","Left Leg","root",-.16f,-.35f,0f),
                NovaBone("leg_r","Right Leg","root",.16f,-.35f,0f))
            val weights=(0..23).associateWith{v->listOf(NovaInfluence(ids[(v%ids.size)],1f))}
            return NovaRigDocument(bones,weights)
        }
    }
}

internal data class NovaIkSolution(val rootDegrees:Float,val jointDegrees:Float)
internal fun solveNovaTwoBoneIk(targetX:Float,targetY:Float,upperLength:Float,lowerLength:Float):NovaIkSolution {
    require(listOf(targetX,targetY,upperLength,lowerLength).all{it.isFinite()})
    require(upperLength>0f && lowerLength>0f)
    val distance=sqrt(targetX*targetX+targetY*targetY).coerceIn(abs(upperLength-lowerLength)+1e-4f,upperLength+lowerLength-1e-4f)
    val targetAngle=atan2(targetY,targetX)
    val rootCos=((upperLength*upperLength+distance*distance-lowerLength*lowerLength)/(2f*upperLength*distance)).coerceIn(-1f,1f)
    val jointCos=((upperLength*upperLength+lowerLength*lowerLength-distance*distance)/(2f*upperLength*lowerLength)).coerceIn(-1f,1f)
    return NovaIkSolution(Math.toDegrees((targetAngle-acos(rootCos)).toDouble()).toFloat(),Math.toDegrees((PI-acos(jointCos)).toDouble()).toFloat())
}

@Composable
fun AdvancedRiggingScreen(onPreviewInFilament: (ByteArray) -> Unit = {}) {
    var rig by remember { mutableStateOf(NovaRigDocument.humanoid()) }
    var selected by remember { mutableStateOf("spine") }
    var selectedVertex by remember { mutableIntStateOf(0) }
    var ikTargetX by remember { mutableFloatStateOf(.35f) }
    var ikTargetY by remember { mutableFloatStateOf(.55f) }
    var status by remember { mutableStateOf("Starter humanoid skeleton • edit bone poses, skin weights and two-bone IK.") }
    var pending by remember { mutableStateOf("") }
    var importedRigGlb by remember { mutableStateOf<ByteArray?>(null) }
    var importedJointNodeByBoneId by remember { mutableStateOf<Map<String, Int>?>(null) }
    var pendingRigGlb by remember { mutableStateOf<ByteArray?>(null) }
    var pendingPoseGlb by remember { mutableStateOf<ByteArray?>(null) }
    var pendingPoseFrame by remember { mutableIntStateOf(-1) }
    var rigFrame by remember { mutableIntStateOf(0) }
    var rigKeyframes by remember { mutableStateOf(emptyList<NovaRigKeyframe>()) }
    var playing by remember { mutableStateOf(false) }
    LaunchedEffect(playing) {
        while(playing && rigFrame < 120) {
            kotlinx.coroutines.delay(33)
            rigFrame=(rigFrame+1).coerceAtMost(120)
        }
        if(rigFrame>=120) playing=false
    }
    val context= LocalContext.current
    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")){uri:Uri? ->
        if(uri!=null) runCatching{context.contentResolver.openOutputStream(uri)?.use{it.write(pending.toByteArray())}?:error("Cannot open rig destination.")}.onSuccess{status="Rig JSON exported."}.onFailure{status="Rig export failed: ${it.message}"}
    }
    val openRig=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri:Uri? ->
        if(uri!=null) runCatching{context.contentResolver.openInputStream(uri)?.use{parseNovaRigProject(String(it.readBytes(),Charsets.UTF_8))}?:error("Cannot read rig project.")}.onSuccess{bundle->rig=bundle.rig;rigKeyframes=bundle.keyframes;rigFrame=0;pendingRigGlb=null;pendingPoseGlb=null;pendingPoseFrame=-1;playing=false;selected=bundle.rig.bones.first().id;status="Rig project imported • ${bundle.rig.bones.size} bones • ${bundle.keyframes.size} animation keys."}.onFailure{status="Rig project import failed: ${it.message}"}
    }
    val openRigGlb=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri:Uri? ->
        if(uri!=null) runCatching {
            val bytes=context.contentResolver.openInputStream(uri)?.use{it.readBytes()} ?: error("Cannot read imported GLB.")
            if (glbHasSkin(bytes)) {
                val skeleton = extractNovaImportedSkeleton(bytes)
                Triple(bytes, skeleton, emptyMap<Int, List<NovaInfluence>>())
            } else {
                val count=glbSharedMeshVertexCount(bytes)
                val rootId=rig.bones.firstOrNull{it.parentId==null}?.id ?: error("Rig needs a root bone.")
                Triple(bytes, null, (0 until count).associateWith{listOf(NovaInfluence(rootId,1f))})
            }
        }.onSuccess { (bytes,skeleton,weights) ->
            importedRigGlb=bytes
            importedJointNodeByBoneId=skeleton?.jointNodeByBoneId
            pendingRigGlb=null;pendingPoseGlb=null;pendingPoseFrame=-1
            if (skeleton != null) {
                rig=skeleton.rig
                rigKeyframes=emptyList()
                rigFrame=0
                playing=false
                selected=skeleton.rig.bones.first { it.parentId == null }.id
                status="Original GLB skeleton imported • ${skeleton.rig.bones.size} joints • edit Z-axis rotations and export animation tracks."
            } else {
                rig=rig.copy(weights=weights)
                status="GLB mesh loaded • ${weights.size} vertices initialized to root bone weights. Add a NOVA rig before binding."
            }
            selectedVertex=0
        }.onFailure { status="Rig model import failed: ${it.message}" }
    }
    val saveRigGlb=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("model/gltf-binary")){uri:Uri? ->
        if(uri!=null) runCatching {
            context.contentResolver.openOutputStream(uri)?.use{it.write(pendingRigGlb ?: error("No skinned GLB generated."))} ?: error("Cannot open skinned GLB destination.")
        }.onSuccess{status="Rig-bound GLB exported."}.onFailure{status="Skinned GLB export failed: ${it.message}"}
    }
    val savePoseGlb=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("model/gltf-binary")){uri:Uri? ->
        if(uri!=null) runCatching {
            context.contentResolver.openOutputStream(uri)?.use{it.write(pendingPoseGlb ?: error("No posed GLB generated."))} ?: error("Cannot open posed GLB destination.")
        }.onSuccess{status="Current rig timeline pose exported as GLB."}.onFailure{status="Pose export failed: ${it.message}"}
    }
    val bone=rig.bones.firstOrNull{it.id==selected}
    val maxVertexIndex=(rig.weights.keys.maxOrNull() ?: 23).coerceAtLeast(0)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Text("NOVA ADVANCED RIGGING",style=MaterialTheme.typography.titleLarge)
        Text("Bone hierarchy • pose transforms • normalized vertex influence data • offline rig import/export",style=MaterialTheme.typography.bodySmall)
        Card { Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Text("LIVE SKELETON POSE PREVIEW",style=MaterialTheme.typography.titleMedium)
            Canvas(Modifier.fillMaxWidth().height(230.dp).background(MaterialTheme.colorScheme.surfaceVariant)) {
                val points=evaluateNovaRigPose(rig.bones,rigKeyframes,rigFrame).associateBy{it.id}
                val scale=size.minDimension*.42f
                fun screen(id:String):Offset { val p=points[id] ?: NovaRigPoint(id,0f,0f);return Offset(size.width/2+p.x*scale,size.height*.78f-p.y*scale) }
                rig.bones.forEach { b ->
                    val p=screen(b.id)
                    b.parentId?.let { parent -> drawLine(Color(0xFF56D9E8),screen(parent),p,strokeWidth=7f) }
                    drawCircle(if(b.id==selected) Color(0xFFFFC66D) else Color(0xFFB6C4D8),radius=9f,center=p)
                }
            }
            Text("Pose preview • frame $rigFrame / 120",style=MaterialTheme.typography.bodySmall)
        } }
        OutlinedButton(onClick={openRig.launch(arrayOf("application/json","text/*"))},modifier=Modifier.fillMaxWidth()) { Text("Import existing rig JSON") }
        Card { Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("IMPORTED GLB SKIN BINDING",style=MaterialTheme.typography.titleMedium)
            Text(if(importedRigGlb==null) "Import a binary GLB to bind this skeleton and its vertex weights." else "Model loaded • ${rig.weights.size} vertices • ready for skin binding.",style=MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick={openRigGlb.launch(arrayOf("model/gltf-binary","application/octet-stream"))},modifier=Modifier.fillMaxWidth()) { Text("Import GLB for rigging") }
            Button(
                onClick={
                    runCatching {
                        val source = importedRigGlb ?: error("Import a GLB first.")
                        val importedMap = importedJointNodeByBoneId
                        if (importedMap != null) appendNovaImportedSkeletonAnimationToGlb(source, rig, importedMap, rigKeyframes)
                        else attachNovaRigToGlb(source,rig,rigKeyframes)
                    }
                        .onSuccess { pendingRigGlb=it; status=if(importedJointNodeByBoneId != null) "Animation tracks for ${rigKeyframes.size} imported-skeleton keyframes appended to a new GLB copy." else "NOVA skeleton, skin weights, inverse bind matrices and ${rigKeyframes.size} animation key(s) attached to imported GLB." }
                        .onFailure { status="GLB skin binding failed: ${it.message}" }
                },
                enabled=importedRigGlb!=null,
                modifier=Modifier.fillMaxWidth()
            ) { Text(if(importedJointNodeByBoneId != null) "Export imported skeleton animation" else "Bind rig + animation to imported GLB") }
            OutlinedButton(onClick={pendingRigGlb?.let{saveRigGlb.launch("nova_rigged_model.glb")} ?: run{status="Bind a rig before exporting."}},enabled=pendingRigGlb!=null,modifier=Modifier.fillMaxWidth()) { Text("Export rigged GLB") }
            OutlinedButton(
                onClick={runCatching {
                    val source=importedRigGlb ?: error("Import a GLB first.")
                    val importedMap=importedJointNodeByBoneId
                    if(importedMap != null) applyNovaImportedSkeletonFrame(source,rig,importedMap,rigKeyframes,rigFrame)
                    else {
                        val bound=attachNovaRigToGlb(source,rig,emptyList())
                        applyNovaRigAnimationFrameToGlb(bound,rig,rigKeyframes,rigFrame)
                    }
                }.onSuccess { pendingPoseGlb=it; pendingPoseFrame=rigFrame; status="Timeline pose at frame $rigFrame baked into a separate GLB. Original rig and imported model are unchanged." }
                    .onFailure { status="Pose export failed: ${it.message}" }},
                enabled=importedRigGlb!=null,
                modifier=Modifier.fillMaxWidth()
            ) { Text("Bake current timeline frame to GLB") }
            OutlinedButton(onClick={pendingPoseGlb?.let{savePoseGlb.launch("nova_rig_pose_frame_$pendingPoseFrame.glb")} ?: run{status="Bake a timeline frame before exporting."}},enabled=pendingPoseGlb!=null && pendingPoseFrame==rigFrame,modifier=Modifier.fillMaxWidth()) { Text("Export posed GLB frame") }
            OutlinedButton(onClick={pendingRigGlb?.let(onPreviewInFilament) ?: run{status="Bind rig + animation before previewing it in Filament."}},enabled=pendingRigGlb!=null,modifier=Modifier.fillMaxWidth()) { Text("Preview rig animation in Filament") }
            OutlinedButton(onClick={pendingPoseGlb?.takeIf{pendingPoseFrame==rigFrame}?.let(onPreviewInFilament) ?: run{status="Bake the current timeline frame before previewing it."}},enabled=pendingPoseGlb!=null && pendingPoseFrame==rigFrame,modifier=Modifier.fillMaxWidth()) { Text("Preview baked frame in Filament") }
            Text(if(importedJointNodeByBoneId != null) "Imported skeleton mode: existing GLB joints are edited in place; the current editor supports planar Z-axis joint rotations and translation. Each export bakes the selected timeline frame." else "New-rig mode: embedded GLB, FLOAT POSITION accessors and mesh primitives sharing one vertex count are supported.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.secondary)
        } }
        Card { Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("SKELETON HIERARCHY",style=MaterialTheme.typography.titleMedium)
            rig.bones.forEach { b ->
                TextButton(onClick={selected=b.id},modifier=Modifier.fillMaxWidth()) {
                    Text((if(b.parentId==null) "● " else "   └ ") + b.name + if(b.id==selected) "  • SELECTED" else "")
                }
            }
        } }
        if(bone!=null) Card { Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("POSE: ${bone.name}",style=MaterialTheme.typography.titleMedium)
            Text("Parent: ${bone.parentId ?: "None / Root"}")
            Text("Local rotation: ${bone.rotation.toInt()}°")
            Slider(value=bone.rotation,onValueChange={v->pendingRigGlb=null;pendingPoseGlb=null;pendingPoseFrame=-1;rig=rig.copy(bones=rig.bones.map{if(it.id==selected)it.copy(rotation=v)else it})},valueRange=-180f..180f)
            Text("Local X: ${"%.2f".format(bone.x)}")
            Slider(value=bone.x,onValueChange={v->pendingRigGlb=null;pendingPoseGlb=null;pendingPoseFrame=-1;rig=rig.copy(bones=rig.bones.map{if(it.id==selected)it.copy(x=v)else it})},valueRange=-2f..2f)
            Text("Local Y: ${"%.2f".format(bone.y)}")
            Slider(value=bone.y,onValueChange={v->pendingRigGlb=null;pendingPoseGlb=null;pendingPoseFrame=-1;rig=rig.copy(bones=rig.bones.map{if(it.id==selected)it.copy(y=v)else it})},valueRange=-2f..2f)
        } }
        Card { Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("BONE ANIMATION TIMELINE",style=MaterialTheme.typography.titleMedium)
            Text("Frame: $rigFrame • 30 FPS export")
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Button(onClick={if(rigFrame>=120)rigFrame=0;playing=!playing},modifier=Modifier.weight(1f)){Text(if(playing) "Pause" else "Play")}
                OutlinedButton(onClick={playing=false;rigFrame=0},modifier=Modifier.weight(1f)){Text("Stop")}
            }
            Slider(value=rigFrame.toFloat(),onValueChange={playing=false;pendingPoseGlb=null;pendingPoseFrame=-1;rigFrame=it.roundToInt().coerceIn(0,120)},valueRange=0f..120f,steps=119)
            Text("Selected bone: ${bone?.name ?: selected} • rotation: ${bone?.rotation?.toInt() ?: 0}°",style=MaterialTheme.typography.bodySmall)
            val previewRotation=evaluateNovaRigRotation(selected,rigKeyframes,rigFrame)
            OutlinedButton(
                onClick={previewRotation?.let{angle->pendingRigGlb=null;pendingPoseGlb=null;pendingPoseFrame=-1;rig=rig.copy(bones=rig.bones.map{if(it.id==selected)it.copy(rotation=angle)else it});status="Applied animation pose at frame $rigFrame."}},
                enabled=previewRotation!=null && bone!=null,
                modifier=Modifier.fillMaxWidth()
            ) { Text("Apply animation pose at current frame") }
            Button(
                onClick={
                    val current=bone ?: return@Button
                    pendingRigGlb=null;pendingPoseGlb=null;pendingPoseFrame=-1
                    rigKeyframes=rigKeyframes.filterNot{it.boneId==current.id && it.frame==rigFrame} + NovaRigKeyframe(current.id,rigFrame,evaluateNovaRigRotation(current.id,rigKeyframes,rigFrame) ?: current.rotation)
                    status="Recorded ${current.name} rotation at frame $rigFrame."
                },
                enabled=bone!=null,
                modifier=Modifier.fillMaxWidth()
            ) { Text("Record selected bone keyframe") }
            OutlinedButton(
                onClick={pendingRigGlb=null;pendingPoseGlb=null;pendingPoseFrame=-1;rigKeyframes=rigKeyframes.filterNot{it.boneId==selected && it.frame==rigFrame};status="Removed selected bone key at frame $rigFrame."},
                enabled=rigKeyframes.any{it.boneId==selected && it.frame==rigFrame},
                modifier=Modifier.fillMaxWidth()
            ) { Text("Delete key at current frame") }
            Text("Animation keys: ${rigKeyframes.size} • glTF LINEAR rotation tracks",style=MaterialTheme.typography.bodySmall)
        } }
        Card { Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Text("SKIN WEIGHTS",style=MaterialTheme.typography.titleMedium)
            Text("Vertex 0 normalized influences: ${rig.normalizedWeights(0).joinToString { "${it.boneId}: ${"%.2f".format(it.weight)}" }}")
            Text("Total weighted vertices: ${rig.weights.size}")
            Text("Selected vertex: $selectedVertex")
            Slider(value=selectedVertex.toFloat(),onValueChange={selectedVertex=it.roundToInt().coerceIn(0,maxVertexIndex)},valueRange=0f..maxVertexIndex.toFloat(),steps=(maxVertexIndex-1).coerceAtLeast(0))
            rig.bones.forEach { influenceBone ->
                val weight=rig.weights[selectedVertex].orEmpty().firstOrNull{it.boneId==influenceBone.id}?.weight ?: 0f
                Text("${influenceBone.name} weight: ${"%.2f".format(weight)}")
                Slider(value=weight,onValueChange={v->pendingRigGlb=null;pendingPoseGlb=null;pendingPoseFrame=-1;rig=rig.setWeight(selectedVertex,influenceBone.id,v)})
            }
            Text("TWO-BONE IK SOLVER",style=MaterialTheme.typography.titleSmall)
            Text("Target X: ${"%.2f".format(ikTargetX)}")
            Slider(value=ikTargetX,onValueChange={ikTargetX=it},valueRange=-1.5f..1.5f)
            Text("Target Y: ${"%.2f".format(ikTargetY)}")
            Slider(value=ikTargetY,onValueChange={ikTargetY=it},valueRange=-1.5f..1.5f)
            val ik=solveNovaTwoBoneIk(ikTargetX,ikTargetY,.65f,.65f)
            Text("IK solution • shoulder ${ik.rootDegrees.toInt()}° • elbow ${ik.jointDegrees.toInt()}°")
            OutlinedButton(onClick={pendingRigGlb=null;pendingPoseGlb=null;pendingPoseFrame=-1;rig=rig.copy(bones=rig.bones.map{when(it.id){"arm_l"->it.copy(rotation=ik.rootDegrees);"arm_r"->it.copy(rotation=ik.jointDegrees);else->it}});status="Two-bone IK pose applied to arm controls."},modifier=Modifier.fillMaxWidth()){Text("Apply IK to arm bones")}
            Text("Rig pose preview and 30 FPS keyframe playback are available here; exported GLB carries JOINTS_0 / WEIGHTS_0 and rotation animation.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.secondary)
            Button(onClick={val errors=rig.validate();status=if(errors.isEmpty()) "Rig validation passed • ${rig.bones.size} bones • ${rig.weights.size} weighted vertices." else errors.first()},modifier=Modifier.fillMaxWidth()){Text("Validate rig")}
            OutlinedButton(onClick={pending=serializeNovaRigProject(rig,rigKeyframes);save.launch("nova_rig_project.json")},modifier=Modifier.fillMaxWidth()){Text("Export rig + animation project JSON")}
        } }
        Text(status,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.secondary)
    }
}

/* Offline CPU still renderer for NOVA primitive scenes. */
internal data class NovaRenderSettings(
    val width:Int=1024,val height:Int=1024,val exposure:Float=1f,val ambient:Float=.28f,val samples:Int=1,
    val fogDensity:Float=0f,val shadowsEnabled:Boolean=true,val fogColor:Int=AndroidColor.rgb(150,165,185)
)

internal fun novaDepthFogAmount(density: Float, cameraDepth: Float): Float {
    require(density.isFinite() && density in 0f..0.35f && cameraDepth.isFinite())
    return (1.0 - kotlin.math.exp((-density * (cameraDepth - 5f).coerceAtLeast(0f)).toDouble()))
        .toFloat().coerceIn(0f, 0.9f)
}

internal data class NovaShadowFootprint(
    val center: Triple<Float, Float, Float>,
    val ring: List<Triple<Float, Float, Float>>
)

internal fun novaProjectedShadowFootprint(
    obj: ScenePrimitive, lx: Float, ly: Float, lz: Float, groundY: Float = -0.62f, segments: Int = 16
): NovaShadowFootprint {
    require(listOf(lx, ly, lz, groundY).all { it.isFinite() } && ly > 0f && segments in 6..64)
    val objectHeight = (obj.y + obj.scale * obj.scaleY * 0.5f - groundY).coerceAtLeast(0.05f)
    val shadowCenterX = obj.x - lx * (objectHeight / ly)
    val shadowCenterZ = obj.z - lz * (objectHeight / ly)
    val radiusX = (obj.scale * obj.scaleX * 0.62f).coerceIn(0.08f, 2.5f)
    val radiusZ = (obj.scale * obj.scaleZ * 0.62f).coerceIn(0.08f, 2.5f)
    val center = Triple(shadowCenterX, groundY, shadowCenterZ)
    val ring = (0..segments).map { i ->
        val angle = 2.0 * PI * i / segments
        Triple(shadowCenterX + radiusX * cos(angle).toFloat(), groundY,
            shadowCenterZ + radiusZ * sin(angle).toFloat())
    }
    return NovaShadowFootprint(center, ring)
}
internal fun renderNovaStill(objects:List<ScenePrimitive>,settings:NovaRenderSettings,glbTriangles:List<NovaRenderTriangle> = emptyList()):Bitmap {
    require(settings.width in 128..2048 && settings.height in 128..2048)
    require(settings.exposure.isFinite() && settings.exposure in .1f..4f)
    require(settings.fogDensity.isFinite() && settings.fogDensity in 0f..0.35f)
    val w=settings.width;val h=settings.height
    val bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
    val pixels=IntArray(w*h){AndroidColor.rgb(12,16,28)}
    val depth=FloatArray(w*h){Float.POSITIVE_INFINITY}
    val lightX=-.4f;val lightY=.8f;val lightZ=.5f
    val lightLen=sqrt(lightX*lightX+lightY*lightY+lightZ*lightZ)
    val lx=lightX/lightLen;val ly=lightY/lightLen;val lz=lightZ/lightLen
    fun vertex(obj:ScenePrimitive,p:Triple<Float,Float,Float>):Triple<Float,Float,Float>{
        var x=p.first*obj.scale*obj.scaleX;var y=p.second*obj.scale*obj.scaleY;var z=p.third*obj.scale*obj.scaleZ
        val rx=Math.toRadians(obj.rotationX.toDouble());val ry=Math.toRadians(obj.rotation.toDouble());val rz=Math.toRadians(obj.rotationZ.toDouble())
        val y1=y*cos(rx).toFloat()-z*sin(rx).toFloat();val z1=y*sin(rx).toFloat()+z*cos(rx).toFloat();y=y1;z=z1
        val x2=x*cos(ry).toFloat()+z*sin(ry).toFloat();val z2=-x*sin(ry).toFloat()+z*cos(ry).toFloat();x=x2;z=z2
        val x3=x*cos(rz).toFloat()-y*sin(rz).toFloat();val y3=x*sin(rz).toFloat()+y*cos(rz).toFloat()
        return Triple(obj.x+x3,obj.y+y3,obj.z+z)
    }
    val visible=objects.filter{it.visible}
    val primitiveExtent=visible.maxOfOrNull{max(max(abs(it.x)+it.scale*it.scaleX,abs(it.y)+it.scale*it.scaleY),abs(it.z)+it.scale*it.scaleZ)} ?: 0f
    val importedExtent=glbTriangles.flatMap{listOf(it.a,it.b,it.c)}.maxOfOrNull{max(max(abs(it.first),abs(it.second)),abs(it.third))} ?: 0f
    val extent=max(max(primitiveExtent,importedExtent),1f)
    val focal=min(w,h)*.78f/extent
    fun project(p:Triple<Float,Float,Float>):Triple<Float,Float,Float>{
        val cameraZ=p.third+5f
        val perspective=5f/(cameraZ.coerceAtLeast(.25f))
        return Triple(w*.5f+p.first*focal*perspective,h*.5f-p.second*focal*perspective,cameraZ)
    }
    fun shadeColor(c:Int,nx:Float,ny:Float,nz:Float,metal:Float,rough:Float):Int{
        val diffuse=max(0f,nx*lx+ny*ly+nz*lz)
        val spec=(max(0f,nx*(-lx)+ny*(-ly)+nz*(-lz)).toDouble().pow((2f+(1f-rough)*62f).toDouble())).toFloat()*metal*.22f
        val intensity=((settings.ambient+diffuse*.72f+spec)*settings.exposure).coerceIn(0f,2f)
        fun ch(v:Int)= (v*intensity).roundToInt().coerceIn(0,255)
        return AndroidColor.rgb(ch(AndroidColor.red(c)),ch(AndroidColor.green(c)),ch(AndroidColor.blue(c)))
    }
    fun shade(hex:String,nx:Float,ny:Float,nz:Float,metal:Float,rough:Float):Int{
        val c=runCatching{AndroidColor.parseColor(hex)}.getOrDefault(AndroidColor.CYAN)
        return shadeColor(c,nx,ny,nz,metal,rough)
    }
    fun drawTriangle(va:Triple<Float,Float,Float>,vb:Triple<Float,Float,Float>,vc:Triple<Float,Float,Float>,hex:String,metal:Float,rough:Float,texture:Bitmap?=null,uvA:Pair<Float,Float>?=null,uvB:Pair<Float,Float>?=null,uvC:Pair<Float,Float>?=null,shadowOnly:Boolean=false,alpha:Float=1f) {
        val a=project(va);val b=project(vb);val c=project(vc)
        val abx=b.first-a.first;val aby=b.second-a.second;val abz=b.third-a.third
        val acx=c.first-a.first;val acy=c.second-a.second;val acz=c.third-a.third
        var nx=aby*acz-abz*acy;var ny=abz*acx-abx*acz;var nz=abx*acy-aby*acx
        val nl=sqrt(nx*nx+ny*ny+nz*nz).coerceAtLeast(1e-6f);nx/=nl;ny/=nl;nz/=nl
        val color=shade(hex,nx,ny,nz,metal,rough)
        val minX=floor(min(a.first,min(b.first,c.first))).toInt().coerceIn(0,w-1);val maxX=ceil(max(a.first,max(b.first,c.first))).toInt().coerceIn(0,w-1)
        val minY=floor(min(a.second,min(b.second,c.second))).toInt().coerceIn(0,h-1);val maxY=ceil(max(a.second,max(b.second,c.second))).toInt().coerceIn(0,h-1)
        val denom=(b.second-c.second)*(a.first-c.first)+(c.first-b.first)*(a.second-c.second)
        if(abs(denom)<1e-6f)return
        for(py in minY..maxY) for(px in minX..maxX) {
            val u=((b.second-c.second)*(px-a.first)+(c.first-b.first)*(py-a.second))/denom
            val v=((c.second-a.second)*(px-a.first)+(a.first-c.first)*(py-a.second))/denom
            val t=1f-u-v
            if(u>=0f&&v>=0f&&t>=0f) {
                val z=u*a.third+v*b.third+t*c.third
                val idx=py*w+px
                val passesDepth = if(shadowOnly) depth[idx].isInfinite() || z >= depth[idx] - 0.001f else z < depth[idx]
                if(passesDepth) {
                    if(!shadowOnly) depth[idx]=z
                    val sampled=if(shadowOnly) AndroidColor.rgb(5,7,12) else if(texture!=null && uvA!=null && uvB!=null && uvC!=null) {
                        val tu=uvA.first*u+uvB.first*v+uvC.first*t
                        val tv=uvA.second*u+uvB.second*v+uvC.second*t
                        val tx=(tu*texture.width).toInt().coerceIn(0,texture.width-1)
                        val ty=(tv*texture.height).toInt().coerceIn(0,texture.height-1)
                        shadeColor(texture.getPixel(tx,ty),nx,ny,nz,metal,rough)
                    } else color
                    if(shadowOnly) {
                        val aMix=alpha.coerceIn(0f,1f)
                        val dst=pixels[idx]
                        fun mixChannel(src:Int,dstValue:Int)= (src*aMix+dstValue*(1f-aMix)).roundToInt().coerceIn(0,255)
                        pixels[idx]=AndroidColor.rgb(mixChannel(AndroidColor.red(sampled),AndroidColor.red(dst)),
                            mixChannel(AndroidColor.green(sampled),AndroidColor.green(dst)),
                            mixChannel(AndroidColor.blue(sampled),AndroidColor.blue(dst)))
                    } else {
                        val fogAmount=novaDepthFogAmount(settings.fogDensity,z)
                        fun fogChannel(src:Int,fog:Int)=(src*(1f-fogAmount)+fog*fogAmount).roundToInt().coerceIn(0,255)
                        pixels[idx]=AndroidColor.rgb(fogChannel(AndroidColor.red(sampled),AndroidColor.red(settings.fogColor)),
                            fogChannel(AndroidColor.green(sampled),AndroidColor.green(settings.fogColor)),
                            fogChannel(AndroidColor.blue(sampled),AndroidColor.blue(settings.fogColor)))
                    }
                }
            }
        }
    }
    if(settings.shadowsEnabled) {
        visible.forEach { obj ->
            val footprint = novaProjectedShadowFootprint(obj, lx, ly, lz)
            for(i in 0 until footprint.ring.lastIndex) drawTriangle(footprint.center, footprint.ring[i], footprint.ring[i+1], "#05070C", 0f, 1f, shadowOnly=true, alpha=0.22f)
        }
    }
    visible.forEach{obj->
        val mesh=when(obj.type){
            "sphere"->{val v=mutableListOf<Triple<Float,Float,Float>>();val f=mutableListOf<List<Int>>();val rings=10;val seg=16
                for(r in 0..rings)for(s in 0..seg){val ph=PI*r/rings;val th=2*PI*s/seg;v+=Triple((.5*sin(ph)*cos(th)).toFloat(),(.5*cos(ph)).toFloat(),(.5*sin(ph)*sin(th)).toFloat())}
                for(r in 0 until rings)for(s in 0 until seg){val a=r*(seg+1)+s;val b=a+seg+1;f+=listOf(a,b,b+1);f+=listOf(a,b+1,a+1)}
                v to f}
            else->{val v=listOf(Triple(-.5f,-.5f,-.5f),Triple(.5f,-.5f,-.5f),Triple(.5f,.5f,-.5f),Triple(-.5f,.5f,-.5f),Triple(-.5f,-.5f,.5f),Triple(.5f,-.5f,.5f),Triple(.5f,.5f,.5f),Triple(-.5f,.5f,.5f))
                val f=listOf(listOf(0,3,2,1),listOf(4,5,6,7),listOf(0,1,5,4),listOf(3,7,6,2),listOf(0,4,7,3),listOf(1,2,6,5));v to f}
        }
        val transformed=mesh.first.map{vertex(obj,it)}
        mesh.second.forEach{face->for(i in 1 until face.lastIndex){
            drawTriangle(transformed[face[0]],transformed[face[i]],transformed[face[i+1]],obj.colorHex,obj.metallic,obj.roughness)
        }}
    }
    glbTriangles.forEach { drawTriangle(it.a,it.b,it.c,it.colorHex,it.metallic,it.roughness,it.texture,it.uvA,it.uvB,it.uvC) }
    bitmap.setPixels(pixels,0,w,0,0,w,h)
    return bitmap
}

@Composable
internal fun NovaRenderStudioScreen(objects:List<ScenePrimitive>) {
    var width by remember{mutableIntStateOf(1024)}
    var exposure by remember{mutableFloatStateOf(1f)}
    var ambient by remember{mutableFloatStateOf(.28f)}
    var fogDensity by remember{mutableFloatStateOf(0f)}
    var shadowsEnabled by remember{mutableStateOf(true)}
    var bitmap by remember{mutableStateOf<Bitmap?>(null)}
    var status by remember{mutableStateOf("Offline CPU renderer ready • render NOVA primitives or imported GLB triangle meshes.")}
    val context=LocalContext.current
    var pending by remember{mutableStateOf<ByteArray?>(null)}
    var importedTriangles by remember{mutableStateOf<List<NovaRenderTriangle>>(emptyList())}
    val openRenderGlb=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri:Uri? ->
        if(uri!=null) runCatching {
            context.contentResolver.openInputStream(uri)?.use{extractGlbRenderTriangles(it.readBytes())} ?: error("Cannot read GLB.")
        }.onSuccess { importedTriangles=it;status="Imported GLB render mesh loaded • ${it.size} triangles." }
            .onFailure { status="GLB render import failed: ${it.message}" }
    }
    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")){uri:Uri?->if(uri!=null)runCatching{context.contentResolver.openOutputStream(uri)?.use{it.write(pending?:error("No render data."))}?:error("Cannot open render destination.")}.onSuccess{status="PNG render exported."}.onFailure{status="Render export failed: ${it.message}"}}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
        Text("NOVA ADVANCED RENDER",style=MaterialTheme.typography.titleLarge)
        Text("Offline CPU still renderer • depth-tested triangles • directional lighting • contact-shadow approximation • depth fog",style=MaterialTheme.typography.bodySmall)
        Card{Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("IMPORTED GLB RENDER INPUT")
            OutlinedButton(onClick={openRenderGlb.launch(arrayOf("model/gltf-binary","application/octet-stream"))},modifier=Modifier.fillMaxWidth()) { Text("Import GLB mesh for rendering") }
            Text("Imported mesh triangles: ${importedTriangles.size}",style=MaterialTheme.typography.bodySmall)
            Text("OUTPUT RESOLUTION")
            listOf(512,1024,1536,2048).forEach{v->FilterChip(selected=width==v,onClick={width=v},label={Text("${v}×${v}")})}
            Text("Exposure: ${"%.2f".format(exposure)}")
            Slider(value=exposure,onValueChange={exposure=it},valueRange=.1f..2.5f)
            Text("Ambient light: ${"%.2f".format(ambient)}")
            Slider(value=ambient,onValueChange={ambient=it},valueRange=.05f..1f)
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Text("Projected contact shadows",modifier=Modifier.weight(1f))
                Switch(checked=shadowsEnabled,onCheckedChange={shadowsEnabled=it})
            }
            Text("Depth fog: ${"%.2f".format(fogDensity)}")
            Slider(value=fogDensity,onValueChange={fogDensity=it},valueRange=0f..0.35f)
            Button(
                onClick = {
                    runCatching { renderNovaStill(objects, NovaRenderSettings(width, width, exposure, ambient, fogDensity=fogDensity, shadowsEnabled=shadowsEnabled), importedTriangles) }
                        .onSuccess { rendered ->
                            bitmap = rendered
                            status = "Rendered ${objects.count { it.visible }} visible NOVA objects and ${importedTriangles.size} imported GLB triangles at ${width}×${width} with depth fog ${fogDensity} and shadows ${if(shadowsEnabled) "on" else "off"}."
                        }
                        .onFailure { error -> status = "Render failed: ${error.message}" }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Render still image") }
        }}
        bitmap?.let{Card{Column(Modifier.padding(8.dp)){androidx.compose.foundation.Image(it.asImageBitmap(),contentDescription="NOVA offline render",modifier=Modifier.fillMaxWidth().aspectRatio(1f));OutlinedButton(onClick={val out=ByteArrayOutputStream();it.compress(Bitmap.CompressFormat.PNG,100,out);pending=out.toByteArray();save.launch("nova_render.png")},modifier=Modifier.fillMaxWidth()){Text("Export PNG")}}}}
        Text(status,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.secondary)
    }
}

@Composable
internal fun AdvancedToolsScreen(objects: List<ScenePrimitive>, onPreviewInFilament: (ByteArray) -> Unit = {}, onGenerateScene: (String) -> Unit = {}) {
    var active by remember { mutableStateOf("UV / Texture") }
    Column(Modifier.fillMaxSize()) {
        val tabs = listOf("UV / Texture","Rigging","Render","AI Provider")
        ScrollableTabRow(selectedTabIndex=tabs.indexOf(active).coerceAtLeast(0)) {
            tabs.forEach { tab ->
                Tab(selected=active==tab,onClick={active=tab},text={Text(tab,fontSize=12.sp)})
            }
        }
        when(active) {
            "UV / Texture" -> UvTextureStudioScreen()
            "Rigging" -> AdvancedRiggingScreen(onPreviewInFilament)
            "AI Provider" -> NovaAiProviderSettingsScreen(onGenerateScene)
            else -> NovaRenderStudioScreen(objects)
        }
    }
}
