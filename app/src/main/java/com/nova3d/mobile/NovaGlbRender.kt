package com.nova3d.mobile

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

internal data class NovaRenderTriangle(
    val a: Triple<Float,Float,Float>,
    val b: Triple<Float,Float,Float>,
    val c: Triple<Float,Float,Float>,
    val colorHex: String = "#56D9E8",
    val metallic: Float = 0.08f,
    val roughness: Float = 0.62f,
    val uvA: Pair<Float,Float>? = null,
    val uvB: Pair<Float,Float>? = null,
    val uvC: Pair<Float,Float>? = null,
    val texture: Bitmap? = null
)

private data class RenderGlb(val json: JSONObject, val binary: ByteArray)

private fun parseRenderGlb(bytes: ByteArray): RenderGlb {
    require(bytes.size >= 20) { "GLB file is too small." }
    val input=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    require(input.int==0x46546C67 && input.int==2) { "Only binary GLB 2.0 is supported by the offline renderer." }
    require(input.int==bytes.size) { "GLB length header does not match the file size." }
    var json:JSONObject?=null
    var binary=ByteArray(0)
    while(input.remaining()>=8) {
        val length=input.int
        val type=input.int
        require(length>=0 && length<=input.remaining()) { "GLB chunk length is invalid." }
        val chunk=ByteArray(length);input.get(chunk)
        when(type) {
            0x4E4F534A -> json=JSONObject(String(chunk,Charsets.UTF_8).trimEnd(' ','\u0000'))
            0x004E4942 -> binary=chunk
        }
    }
    return RenderGlb(json ?: error("GLB JSON chunk is missing."),binary)
}

/** Extracts triangle primitives from embedded FLOAT POSITION accessors for offline still rendering. */
internal fun extractGlbRenderTriangles(glbBytes: ByteArray): List<NovaRenderTriangle> {
    val parsed=parseRenderGlb(glbBytes)
    val json=parsed.json
    val binary=parsed.binary
    val accessors=json.optJSONArray("accessors") ?: error("GLB has no accessors.")
    val views=json.optJSONArray("bufferViews") ?: error("GLB has no buffer views.")
    val meshes=json.optJSONArray("meshes") ?: error("GLB has no meshes.")
    val nodes=json.optJSONArray("nodes") ?: JSONArray()
    val materials=json.optJSONArray("materials") ?: JSONArray()
    fun viewData(accessorIndex:Int, expectedType:String):Pair<JSONObject,JSONObject> {
        require(accessorIndex in 0 until accessors.length()) { "Mesh accessor index is invalid." }
        val accessor=accessors.getJSONObject(accessorIndex)
        require(accessor.optString("type")==expectedType && accessor.optInt("componentType")==5126) {
            "Offline rendering currently supports FLOAT $expectedType accessors only."
        }
        val viewIndex=accessor.optInt("bufferView",-1)
        require(viewIndex in 0 until views.length()) { "Mesh accessor has no valid buffer view." }
        val view=views.getJSONObject(viewIndex)
        require(view.optInt("buffer",0)==0) { "Only the embedded GLB buffer is supported." }
        return accessor to view
    }
    fun readPositions(index:Int):List<Triple<Float,Float,Float>> {
        val (accessor,view)=viewData(index,"VEC3")
        require(!accessor.has("sparse")) { "Sparse position accessors are not supported." }
        val count=accessor.optInt("count",0)
        val stride=view.optInt("byteStride",12)
        val start=view.optInt("byteOffset",0)+accessor.optInt("byteOffset",0)
        val end=start.toLong()+(count-1L)*stride+12L
        require(count>0 && stride>=12 && start>=0 && end<=view.optInt("byteOffset",0).toLong()+view.optInt("byteLength",0) && end<=binary.size) {
            "Position accessor data exceeds its GLB buffer view."
        }
        val data=ByteBuffer.wrap(binary).order(ByteOrder.LITTLE_ENDIAN)
        return (0 until count).map { i ->
            val at=start+i*stride
            Triple(data.getFloat(at),data.getFloat(at+4),data.getFloat(at+8))
        }
    }
    fun readIndices(index:Int, vertexCount:Int):List<Int> {
        require(index in 0 until accessors.length()) { "Index accessor is invalid." }
        val accessor=accessors.getJSONObject(index)
        require(accessor.optString("type")=="SCALAR" && !accessor.has("sparse")) { "Index accessor must be a non-sparse SCALAR." }
        val viewIndex=accessor.optInt("bufferView",-1)
        require(viewIndex in 0 until views.length()) { "Index accessor has no valid buffer view." }
        val view=views.getJSONObject(viewIndex)
        require(view.optInt("buffer",0)==0) { "Only the embedded GLB index buffer is supported." }
        val component=accessor.optInt("componentType")
        val bytesPer=when(component){5121->1;5123->2;5125->4;else->error("Unsupported mesh index component type.")}
        val count=accessor.optInt("count",0)
        val start=view.optInt("byteOffset",0)+accessor.optInt("byteOffset",0)
        require(count>0 && start>=0 && start.toLong()+count.toLong()*bytesPer<=view.optInt("byteOffset",0).toLong()+view.optInt("byteLength",0) && start.toLong()+count.toLong()*bytesPer<=binary.size) {
            "Index accessor data exceeds its GLB buffer view."
        }
        val data=ByteBuffer.wrap(binary).order(ByteOrder.LITTLE_ENDIAN)
        return (0 until count).map { i ->
            val at=start+i*bytesPer
            when(component){5121->data.get(at).toInt() and 0xff;5123->data.getShort(at).toInt() and 0xffff;else->data.getInt(at)}
        }.also { require(it.all { id -> id in 0 until vertexCount }) { "Mesh index is outside the POSITION accessor." } }
    }
    val decodedTextures=mutableMapOf<Int,Bitmap?>()
    fun textureFor(primitive:JSONObject):Bitmap? {
        val materialIndex=primitive.optInt("material",-1)
        val material=materials.optJSONObject(materialIndex) ?: return null
        val textureIndex=material.optJSONObject("pbrMetallicRoughness")?.optJSONObject("baseColorTexture")?.optInt("index",-1) ?: -1
        if(textureIndex<0) return null
        return decodedTextures.getOrPut(textureIndex) {
            val textures=json.optJSONArray("textures") ?: return@getOrPut null
            val images=json.optJSONArray("images") ?: return@getOrPut null
            val texture=textures.optJSONObject(textureIndex) ?: return@getOrPut null
            val imageIndex=texture.optInt("source",-1)
            val image=images.optJSONObject(imageIndex) ?: return@getOrPut null
            val viewIndex=image.optInt("bufferView",-1)
            if(viewIndex !in 0 until views.length()) return@getOrPut null
            val view=views.getJSONObject(viewIndex)
            if(view.optInt("buffer",0)!=0) return@getOrPut null
            val offset=view.optInt("byteOffset",0);val length=view.optInt("byteLength",0)
            if(offset<0 || length<=0 || offset.toLong()+length>binary.size) return@getOrPut null
            BitmapFactory.decodeByteArray(binary,offset,length)
        }
    }
    fun colorFor(primitive:JSONObject):Triple<String,Float,Float> {
        val material=materials.optJSONObject(primitive.optInt("material",-1)) ?: return Triple("#56D9E8",.08f,.62f)
        val pbr=material.optJSONObject("pbrMetallicRoughness") ?: JSONObject()
        val factor=pbr.optJSONArray("baseColorFactor") ?: JSONArray().put(.34).put(.85).put(.91).put(1.0)
        fun channel(i:Int)=((factor.optDouble(i,1.0)*255.0).roundToInt().coerceIn(0,255)).toString(16).padStart(2,'0')
        val hex="#"+channel(0)+channel(1)+channel(2)
        return Triple(hex,pbr.optDouble("metallicFactor",.08).toFloat(),pbr.optDouble("roughnessFactor",.62).toFloat())
    }
    fun transformLocal(p:Triple<Float,Float,Float>,node:JSONObject):Triple<Float,Float,Float> {
        val matrix=node.optJSONArray("matrix")
        if(matrix!=null && matrix.length()==16) {
            val x=p.first;val y=p.second;val z=p.third
            return Triple(
                matrix.getDouble(0).toFloat()*x+matrix.getDouble(4).toFloat()*y+matrix.getDouble(8).toFloat()*z+matrix.getDouble(12).toFloat(),
                matrix.getDouble(1).toFloat()*x+matrix.getDouble(5).toFloat()*y+matrix.getDouble(9).toFloat()*z+matrix.getDouble(13).toFloat(),
                matrix.getDouble(2).toFloat()*x+matrix.getDouble(6).toFloat()*y+matrix.getDouble(10).toFloat()*z+matrix.getDouble(14).toFloat()
            )
        }
        val t=node.optJSONArray("translation") ?: JSONArray().put(0).put(0).put(0)
        val s=node.optJSONArray("scale") ?: JSONArray().put(1).put(1).put(1)
        val q=node.optJSONArray("rotation") ?: JSONArray().put(0).put(0).put(0).put(1)
        val x=p.first*s.optDouble(0,1.0).toFloat()
        val y=p.second*s.optDouble(1,1.0).toFloat()
        val z=p.third*s.optDouble(2,1.0).toFloat()
        val qx=q.optDouble(0).toFloat();val qy=q.optDouble(1).toFloat();val qz=q.optDouble(2).toFloat();val qw=q.optDouble(3,1.0).toFloat()
        val tx=2f*(qy*z-qz*y);val ty=2f*(qz*x-qx*z);val tz=2f*(qx*y-qy*x)
        val rx=x+qw*tx+(qy*tz-qz*ty)
        val ry=y+qw*ty+(qz*tx-qx*tz)
        val rz=z+qw*tz+(qx*ty-qy*tx)
        return Triple(rx+t.optDouble(0).toFloat(),ry+t.optDouble(1).toFloat(),rz+t.optDouble(2).toFloat())
    }
    // Column-major 4x4 matrix helpers used by glTF node transforms and linear blend skinning.
    fun multiply4(a:FloatArray,b:FloatArray):FloatArray {
        val out=FloatArray(16)
        for(c in 0..3) for(r in 0..3) for(k in 0..3) out[c*4+r]+=a[k*4+r]*b[c*4+k]
        return out
    }
    fun inverse4(m:FloatArray):FloatArray {
        val a=Array(4){r->DoubleArray(8){c->when { c<4 -> m[c*4+r].toDouble(); c-4==r -> 1.0; else -> 0.0 }}}
        for(col in 0..3) {
            var pivot=col
            for(r in col+1..3) if(kotlin.math.abs(a[r][col])>kotlin.math.abs(a[pivot][col])) pivot=r
            require(kotlin.math.abs(a[pivot][col])>1e-12) { "Skinned mesh node transform is singular." }
            val tmp=a[col];a[col]=a[pivot];a[pivot]=tmp
            val divisor=a[col][col];for(c in 0..7)a[col][c]/=divisor
            for(r in 0..3) if(r!=col){val factor=a[r][col];for(c in 0..7)a[r][c]-=factor*a[col][c]}
        }
        return FloatArray(16){i->a[i%4][4+i/4].toFloat()}
    }
    fun nodeLocalMatrix(node:JSONObject):FloatArray {
        val matrix=node.optJSONArray("matrix")
        if(matrix!=null && matrix.length()==16) return FloatArray(16){matrix.getDouble(it).toFloat()}
        val t=node.optJSONArray("translation") ?: JSONArray().put(0).put(0).put(0)
        val s=node.optJSONArray("scale") ?: JSONArray().put(1).put(1).put(1)
        val q=node.optJSONArray("rotation") ?: JSONArray().put(0).put(0).put(0).put(1)
        val x=q.optDouble(0).toFloat();val y=q.optDouble(1).toFloat();val z=q.optDouble(2).toFloat();val w=q.optDouble(3,1.0).toFloat()
        val xx=x*x;val yy=y*y;val zz=z*z;val xy=x*y;val xz=x*z;val yz=y*z;val wx=w*x;val wy=w*y;val wz=w*z
        return floatArrayOf(
            (1-2*(yy+zz))*s.optDouble(0,1.0).toFloat(),(2*(xy+wz))*s.optDouble(0,1.0).toFloat(),(2*(xz-wy))*s.optDouble(0,1.0).toFloat(),0f,
            (2*(xy-wz))*s.optDouble(1,1.0).toFloat(),(1-2*(xx+zz))*s.optDouble(1,1.0).toFloat(),(2*(yz+wx))*s.optDouble(1,1.0).toFloat(),0f,
            (2*(xz+wy))*s.optDouble(2,1.0).toFloat(),(2*(yz-wx))*s.optDouble(2,1.0).toFloat(),(1-2*(xx+yy))*s.optDouble(2,1.0).toFloat(),0f,
            t.optDouble(0).toFloat(),t.optDouble(1).toFloat(),t.optDouble(2).toFloat(),1f
        )
    }
    fun transformPoint(m:FloatArray,p:Triple<Float,Float,Float>):Triple<Float,Float,Float> {
        val x=p.first;val y=p.second;val z=p.third
        return Triple(m[0]*x+m[4]*y+m[8]*z+m[12],m[1]*x+m[5]*y+m[9]*z+m[13],m[2]*x+m[6]*y+m[10]*z+m[14])
    }
    val parentByNode=mutableMapOf<Int,Int>()
    for(parentIndex in 0 until nodes.length()) {
        val children=nodes.getJSONObject(parentIndex).optJSONArray("children") ?: continue
        for(childIndex in 0 until children.length()) parentByNode[children.getInt(childIndex)]=parentIndex
    }
    val worldCache=mutableMapOf<Int,FloatArray>()
    val worldVisiting=mutableSetOf<Int>()
    fun nodeWorld(index:Int):FloatArray {
        worldCache[index]?.let{return it}
        require(index in 0 until nodes.length() && worldVisiting.add(index)) { "GLB node hierarchy contains an invalid reference or cycle." }
        val local=nodeLocalMatrix(nodes.getJSONObject(index))
        val parent=parentByNode[index]
        val world=if(parent==null)local else multiply4(nodeWorld(parent),local)
        worldVisiting.remove(index);worldCache[index]=world
        return world
    }
    fun readVectorAccessor(index:Int, type:String, components:Int, allowed:Set<Int>):Pair<JSONObject,List<FloatArray>> {
        require(index in 0 until accessors.length()) { "Skin attribute accessor index is invalid." }
        val accessor=accessors.getJSONObject(index)
        val component=accessor.optInt("componentType")
        require(accessor.optString("type")==type && component in allowed && !accessor.has("sparse")) { "Skin attribute accessor has an unsupported type or sparse data." }
        val viewIndex=accessor.optInt("bufferView",-1)
        require(viewIndex in 0 until views.length()) { "Skin attribute accessor has no buffer view." }
        val view=views.getJSONObject(viewIndex)
        require(view.optInt("buffer",0)==0) { "Only the embedded GLB skin buffer is supported." }
        val bytesPer=when(component){5121->1;5123->2;5126->4;else->error("Unsupported skin attribute component type.")}
        val packed=components*bytesPer
        val stride=view.optInt("byteStride",packed)
        val start=view.optInt("byteOffset",0)+accessor.optInt("byteOffset",0)
        val count=accessor.optInt("count",0)
        require(count>0 && stride>=packed && start>=0 && start.toLong()+(count-1L)*stride+packed<=view.optInt("byteOffset",0).toLong()+view.optInt("byteLength",0) && start.toLong()+(count-1L)*stride+packed<=binary.size) { "Skin attribute data exceeds its GLB buffer view." }
        val data=ByteBuffer.wrap(binary).order(ByteOrder.LITTLE_ENDIAN)
        val normalized=accessor.optBoolean("normalized",false)
        val values=(0 until count).map { row ->
            FloatArray(components){c->
                val at=start+row*stride+c*bytesPer
                when(component){
                    5126->data.getFloat(at)
                    5121->(data.get(at).toInt() and 255).toFloat() / if(normalized)255f else 1f
                    5123->(data.getShort(at).toInt() and 65535).toFloat() / if(normalized)65535f else 1f
                    else->0f
                }
            }
        }
        return accessor to values
    }
    fun skinPositions(positions:List<Triple<Float,Float,Float>>,primitive:JSONObject,meshNodeIndex:Int):List<Triple<Float,Float,Float>> {
        val meshNode=nodes.getJSONObject(meshNodeIndex)
        val skinIndex=meshNode.optInt("skin",-1)
        if(skinIndex<0) return positions.map{transformPoint(nodeWorld(meshNodeIndex),it)}
        val skins=json.optJSONArray("skins") ?: error("Mesh node references a skin but GLB has no skins.")
        require(skinIndex in 0 until skins.length()) { "Mesh node references an invalid skin." }
        val skin=skins.getJSONObject(skinIndex)
        val joints=skin.optJSONArray("joints") ?: error("Skin has no joint list.")
        require(joints.length()>0) { "Skin has no joints." }
        val attrs=primitive.optJSONObject("attributes") ?: error("Skinned primitive has no attributes.")
        require(attrs.has("JOINTS_0") && attrs.has("WEIGHTS_0")) { "Skinned primitive is missing JOINTS_0 or WEIGHTS_0." }
        val (_,jointRows)=readVectorAccessor(attrs.getInt("JOINTS_0"),"VEC4",4,setOf(5121,5123))
        val (weightAccessor,weightRows)=readVectorAccessor(attrs.getInt("WEIGHTS_0"),"VEC4",4,setOf(5126,5121,5123))
        require(jointRows.size==positions.size && weightRows.size==positions.size) { "Skin attribute vertex counts do not match POSITION." }
        val inverseAccessorIndex=skin.optInt("inverseBindMatrices",-1)
        val inverseBinds=if(inverseAccessorIndex<0) List(joints.length()){FloatArray(16).also{it[0]=1f;it[5]=1f;it[10]=1f;it[15]=1f}} else {
            val (_,rows)=readVectorAccessor(inverseAccessorIndex,"MAT4",16,setOf(5126));rows.map{it}
        }
        require(inverseBinds.size==joints.length()) { "Inverse bind matrix count does not match skin joints." }
        val inverseMesh=inverse4(nodeWorld(meshNodeIndex))
        val jointMatrices=(0 until joints.length()).map { j->
            val nodeIndex=joints.getInt(j)
            require(nodeIndex in 0 until nodes.length()) { "Skin references an invalid joint node." }
            multiply4(multiply4(inverseMesh,nodeWorld(nodeIndex)),inverseBinds[j])
        }
        return positions.indices.map { vertex->
            var x=0f;var y=0f;var z=0f;var total=0f
            for(slot in 0..3) {
                val joint=jointRows[vertex][slot].toInt()
                val weight=weightRows[vertex][slot]
                if(weight<=0f) continue
                require(joint in jointMatrices.indices) { "Vertex joint index is outside the skin joint list." }
                val p=transformPoint(jointMatrices[joint],positions[vertex])
                x+=p.first*weight;y+=p.second*weight;z+=p.third*weight;total+=weight
            }
            val meshWorld=nodeWorld(meshNodeIndex)
            if(total<=1e-8f) transformPoint(meshWorld,positions[vertex])
            else transformPoint(meshWorld,Triple(x/total,y/total,z/total))
        }
    }

    val nodeInstances=mutableMapOf<Int,MutableList<Int>>()
    for(i in 0 until nodes.length()) {
        val meshIndex=nodes.getJSONObject(i).optInt("mesh",-1)
        if(meshIndex>=0) nodeInstances.getOrPut(meshIndex){mutableListOf()} += i
    }
    val triangles=mutableListOf<NovaRenderTriangle>()
    for(meshIndex in 0 until meshes.length()) {
        val mesh=meshes.getJSONObject(meshIndex)
        val instances=nodeInstances[meshIndex].orEmpty().ifEmpty { listOf(-1) }
        val primitives=mesh.optJSONArray("primitives") ?: continue
        for(primitiveIndex in 0 until primitives.length()) {
            val primitive=primitives.getJSONObject(primitiveIndex)
            if(primitive.optInt("mode",4)!=4) continue
            val attributes=primitive.optJSONObject("attributes") ?: continue
            val positionIndex=attributes.optInt("POSITION",-1)
            if(positionIndex<0) continue
            val positions=readPositions(positionIndex)
            val ids=if(primitive.has("indices")) readIndices(primitive.getInt("indices"),positions.size) else positions.indices.toList()
            require(ids.size%3==0) { "Triangle primitive index count must be divisible by three." }
            val (color,metal,rough)=colorFor(primitive)
            val texture=textureFor(primitive)
            val uvIndex=attributes.optInt("TEXCOORD_0",-1)
            val uvRows=if(texture!=null && uvIndex>=0) readVectorAccessor(uvIndex,"VEC2",2,setOf(5126)).second else null
            if(uvRows!=null) require(uvRows.size==positions.size) { "Texture coordinate count does not match POSITION." }
            instances.forEach { nodeIndex ->
                val renderedPositions=if(nodeIndex>=0) skinPositions(positions,primitive,nodeIndex) else positions
                for(i in ids.indices step 3) {
                    val ia=ids[i];val ib=ids[i+1];val ic=ids[i+2]
                    fun uv(id:Int):Pair<Float,Float>?=uvRows?.get(id)?.let{it[0] to it[1]}
                    triangles += NovaRenderTriangle(renderedPositions[ia],renderedPositions[ib],renderedPositions[ic],color,metal,rough,uv(ia),uv(ib),uv(ic),texture)
                }
            }
        }
    }
    return triangles
}
