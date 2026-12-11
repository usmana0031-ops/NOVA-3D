package com.nova3d.mobile.ai.world
import com.nova3d.mobile.ScenePrimitive
import java.util.UUID
import kotlin.math.cos
import kotlin.math.sin

/** Offline procedural builder. Every generated part is a normal editable NOVA primitive. */
internal class NovaCityGenerator {
 fun settingsFromPrompt(prompt:String,requestedCount:Int?=null):NovaWorldSettings {
  val t=prompt.lowercase()
  val natural=listOf("forest","jungle","mountain","desert","landscape","nature").any(t::contains) || ("park" in t && !listOf("city","shehar","shahar","town").any(t::contains))
  val size=when { listOf("huge","massive","very large","bohat bari","bara shehar").any(t::contains)->5
   listOf("large","big","bara","bari").any(t::contains)->4
   listOf("small","mini","choti","chota").any(t::contains)->2; else->3 }
  val count=requestedCount ?: Regex("(\\d{1,3})\\s*(?:buildings|towers|imarat|imarte)").find(t)?.groupValues?.getOrNull(1)?.toIntOrNull()
  val weather=when { "rain" in t||"barish" in t->NovaWeather.RAIN; "snow" in t||"baraf" in t->NovaWeather.SNOW
   "fog" in t||"mist" in t||"dhund" in t->NovaWeather.FOG; "cloud" in t||"badal" in t->NovaWeather.CLOUDY; else->NovaWeather.CLEAR }
  val time=when { "night" in t||"raat" in t->NovaTimeOfDay.NIGHT; "sunset" in t||"evening" in t||"shaam" in t->NovaTimeOfDay.SUNSET; else->NovaTimeOfDay.DAY }
  val terrain=when { "mountain" in t||"pahar" in t->NovaTerrainStyle.MOUNTAIN; "hill" in t->NovaTerrainStyle.HILLS
   "desert" in t||"sehra" in t->NovaTerrainStyle.DESERT; "forest" in t||"jungle" in t->NovaTerrainStyle.FOREST; else->NovaTerrainStyle.FLAT }
  val buildingCount=(count ?: if(natural) 8 else size*size*2).coerceIn(1,160)
  val columns=if(natural) size else kotlin.math.ceil(kotlin.math.sqrt(buildingCount.toDouble())).toInt()
  val rows=if(natural) size else kotlin.math.ceil(buildingCount.toDouble()/columns).toInt()
  return NovaWorldSettings(if(natural) NovaWorldKind.NATURAL_ENVIRONMENT else NovaWorldKind.CITY,
   columns,rows,buildingCount,
   if("no traffic" in t||"without cars" in t) 0 else size*2,if(natural) 2 else size.coerceAtMost(4),
   weather=weather,timeOfDay=time,terrain=terrain).normalized()
 }
 fun generate(prompt:String,settings:NovaWorldSettings=settingsFromPrompt(prompt)):NovaGeneratedWorld {
  val s=settings.normalized(); val out=mutableListOf<ScenePrimitive>(); val warnings=mutableListOf<String>()
  val night=s.timeOfDay==NovaTimeOfDay.NIGHT
  val ground=when(s.terrain){NovaTerrainStyle.DESERT->"#B99A62";NovaTerrainStyle.FOREST->"#397A4B"
   NovaTerrainStyle.HILLS,NovaTerrainStyle.MOUNTAIN->"#54745B";else->if(night)"#151B2B" else "#53657F"}
  fun add(n:String,type:String,x:Float,y:Float,z:Float,sx:Float=1f,sy:Float=1f,sz:Float=1f,c:String="#56D9E8",m:Float=.12f,r:Float=.48f,g:String?=null) {
   if(out.size>=s.maxObjects)return
   out+=ScenePrimitive(UUID.randomUUID().toString(),n,type,x=x,y=y,z=z,scaleX=sx,scaleY=sy,scaleZ=sz,colorHex=c,metallic=m,roughness=r,groupId=g)
  }
  if(s.kind==NovaWorldKind.CITY) city(s,ground,::add) else nature(s,ground,::add)
  addAtmosphere(s,out,warnings)
  if(out.size>=s.maxObjects)warnings+="Object limit reached ("+s.maxObjects+"); optional details skipped."
  val label=if(s.kind==NovaWorldKind.CITY)"Procedural City" else "Procedural Environment"
  return NovaGeneratedWorld(label,out.toList(),s,warnings,label+" created with "+out.size+" editable offline scene objects.")
 }
 /** Adds visible, editable atmosphere elements to the same native scene graph as the world. */
 private fun addAtmosphere(s:NovaWorldSettings,out:MutableList<ScenePrimitive>,warnings:MutableList<String>) {
  val span=maxOf(s.widthBlocks,s.depthBlocks)*7.2f
  fun particle(name:String,type:String,x:Float,y:Float,z:Float,sx:Float,sy:Float,sz:Float,color:String,rz:Float=0f) {
   if(out.size>=s.maxObjects)return
   out+=ScenePrimitive(UUID.randomUUID().toString(),name,type,x=x,y=y,z=z,rotationZ=rz,
    scaleX=sx,scaleY=sy,scaleZ=sz,colorHex=color,metallic=0f,roughness=.94f,groupId="atmosphere")
  }
  val celestial=when(s.timeOfDay) {
   NovaTimeOfDay.DAY -> Triple("Sun","sphere","#FFD66B")
   NovaTimeOfDay.SUNSET -> Triple("Sunset","sphere","#FF8A5B")
   NovaTimeOfDay.NIGHT -> Triple("Moon","sphere","#DDE7FF")
  }
  particle(celestial.first,celestial.second,span*.38f,span*.48f,-span*.42f,1.05f,1.05f,1.05f,celestial.third)
  when(s.weather) {
   NovaWeather.CLEAR -> Unit
   NovaWeather.CLOUDY -> {
    for(i in 0 until 7) {
     val x=((i%4)-1.5f)*span*.24f;val z=((i/4)-.5f)*span*.28f
     particle("Cloud bank "+(i+1),"sphere",x,span*.38f,z,1.5f,.42f,1.0f,"#9AA9BC")
    }
   }
   NovaWeather.FOG -> {
    for(i in 0 until 8) {
     val x=((i%4)-1.5f)*span*.22f;val z=((i/4)-.5f)*span*.32f
     particle("Ground fog "+(i+1),"sphere",x,-.05f,z,1.75f,.28f,1.15f,"#AEBBC8")
    }
   }
   NovaWeather.RAIN -> {
    for(i in 0 until 64) {
     val x=(((i*37)%101)/100f-.5f)*span
     val y=.35f+((i*19)%23)*.19f
     val z=(((i*53)%97)/96f-.5f)*span
     particle("Rain drop "+(i+1),"cylinder",x,y,z,.018f,.34f,.018f,"#8CC9F4",-12f)
    }
    warnings+="Rain uses editable particle geometry with looping vertical animation in the native Studio viewport; volumetric precipitation remains unsupported."
   }
   NovaWeather.SNOW -> {
    for(i in 0 until 64) {
     val x=(((i*37)%101)/100f-.5f)*span
     val y=.25f+((i*19)%25)*.18f
     val z=(((i*53)%97)/96f-.5f)*span
     particle("Snow flake "+(i+1),"sphere",x,y,z,.055f,.055f,.055f,"#F2F7FF")
    }
    warnings+="Snow uses editable particle geometry with looping vertical animation in the native Studio viewport; volumetric precipitation remains unsupported."
   }
  }
  if(s.timeOfDay!=NovaTimeOfDay.DAY) warnings+="Sunset/night palette and celestial object are applied; dynamic sky illumination and shadows remain renderer-dependent."
 }

 private fun city(s:NovaWorldSettings,ground:String,add:(String,String,Float,Float,Float,Float,Float,Float,String,Float,Float,String?)->Unit) {
  val night=s.timeOfDay==NovaTimeOfDay.NIGHT
  val step=7.2f;val w=s.widthBlocks*step;val d=s.depthBlocks*step
  add("City Ground","cube",0f,-.72f,0f,w+5f,.16f,d+5f,ground,.04f,.9f,"ground")
  for(row in 0..s.depthBlocks){val z=(row-s.depthBlocks/2f)*step-step/2f
   add("Road "+(row+1),"cube",0f,-.61f,z,w+step,.045f,1.45f,"#202735",.02f,.94f,"roads")
   var x=-w/2;var k=0;while(x<w/2){add("Road Marking "+row+"-"+k,"cube",x,-.579f,z,.62f,.012f,.055f,"#E9DFAE",0f,.8f,"markings");x+=1.45f;k++}}
  for(col in 0..s.widthBlocks){val x=(col-s.widthBlocks/2f)*step-step/2f
   add("Cross Street "+col,"cube",x,-.605f,0f,1.45f,.045f,d+step,"#202735",.02f,.94f,"roads")}
  val colors=if(night)listOf("#27334C","#343A62","#2B5265","#493B68") else listOf("#53657F","#9274FF","#56D9E8","#657C92")
  for(i in 0 until s.buildingCount){
   val row=i/s.widthBlocks;val col=i%s.widthBlocks
   val x=(col-(s.widthBlocks-1)/2f)*step;val z=(row-(s.depthBlocks-1)/2f)*step
   val h=1.5f+(i*7%6)*.62f;val bw=1.25f+(i%3)*.18f;val shop=i%4==0
   val label=(if(shop)"Shop " else "Building ")+(i+1);val group="building-"+i
   add(label+" Structure","cube",x,-.52f+h/2,z,bw,h,1.15f,colors[i%colors.size],.28f,.5f,group)
   add(label+" Roof","cube",x,-.52f+h+.055f,z,bw+.08f,.11f,1.22f,"#252B3B",.3f,.42f,group)
   for(f in 0 until (h/.48f).toInt().coerceIn(2,8))for(side in -1..1)
    add(label+" Window "+f+"-"+side,"cube",x+side*bw*.28f,-.27f+f*.48f,z+.584f,.16f,.22f,.035f,if(night)"#FFC66D" else "#56D9E8",.18f,.16f,group)
   if(shop){add(label+" Storefront","cube",x,-.12f,z+.59f,bw*.68f,.42f,.045f,"#56D9E8",.16f,.18f,group)
    add(label+" Sign","cube",x,.2f,z+.64f,bw*.55f,.12f,.035f,"#FFC66D",.22f,.24f,group)}
  }
  for(p in 0 until s.parkCount){val x=-w/2+2.5f+(p%s.widthBlocks)*step;val z=d/2-2.5f-(p/s.widthBlocks)*step;val g="park-"+p
   add("Park "+p+" Lawn","cube",x,-.59f,z,2.5f,.08f,2.1f,"#397A4B",0f,.95f,g)
   for(t in 0..2){val tx=x+(t-1)*.72f;add("Park Tree Trunk","cylinder",tx,-.05f,z,.13f,.95f,.13f,"#76513B",.02f,.92f,g);add("Park Tree Crown","sphere",tx,.65f,z,.62f,.72f,.62f,"#65D68A",0f,.9f,g)}
   add("Park Bench","cube",x,-.25f,z+.72f,.85f,.12f,.22f,"#B88A55",.12f,.65f,g)}
  for(car in 0 until s.trafficCount){val x=-w/2+1.8f+(car%(s.widthBlocks*2+1))*1.45f;val z=if(car%2==0)-.42f else .42f;val g="car-"+car
   val paint=listOf("#FF6677","#56D9E8","#E8EDF7","#FFC66D")[car%4]
   add("Traffic Car Body","cube",x,-.39f,z,.82f,.24f,.38f,paint,.55f,.25f,g)
   add("Traffic Car Cabin","cube",x-.06f,-.19f,z,.4f,.2f,.3f,"#53657F",.3f,.18f,g)
   for(side in listOf(-1,1))add("Traffic Car Wheel","cylinder",x+side*.25f,-.51f,z+.2f,.12f,.1f,.12f,"#090B13",.05f,.9f,g)}
  for(i in 0 until (s.widthBlocks+s.depthBlocks).coerceAtMost(12)){val x=-w/2+i*2.2f;val g="lamp-"+i
   add("Street Light Pole","cylinder",x,-.03f,-d/2-.8f,.045f,1.15f,.045f,"#929AAF",.62f,.32f,g)
   add("Street Light Head","sphere",x,.58f,-d/2-.8f,.15f,.09f,.15f,"#FFC66D",.4f,.16f,g)}
  add("City Direction Sign","cube",0f,.18f,-d/2-1f,1.2f,.32f,.06f,"#397A4B",.04f,.8f,"sign")
 }
 private fun nature(s:NovaWorldSettings,ground:String,add:(String,String,Float,Float,Float,Float,Float,Float,String,Float,Float,String?)->Unit) {
  val span=maxOf(s.widthBlocks,s.depthBlocks)*7.2f
  add("Landscape Terrain","cube",0f,-.72f,0f,span,.18f,span,ground,0f,.95f,"terrain")
  if(s.terrain==NovaTerrainStyle.MOUNTAIN||s.terrain==NovaTerrainStyle.HILLS){val count=if(s.terrain==NovaTerrainStyle.MOUNTAIN)7 else 4
   for(i in 0 until count){val h=if(s.terrain==NovaTerrainStyle.MOUNTAIN)3.4f+(i%3)*.65f else 1.8f+(i%2)*.5f
    add("Terrain Peak "+i,"cone",(i-(count-1)/2f)*2.4f,-.62f+h/2,-span*.22f,2.4f,h,2.4f,"#71818C",.02f,.94f,"mountains")}}
  for(i in 0 until (s.buildingCount*2).coerceIn(4,80)){val x=((i%9)-4)*1.45f;val z=((i/9)-3)*1.55f;val g="tree-"+i
   add("Tree Trunk","cylinder",x,-.12f,z,.12f,.9f,.12f,"#76513B",.02f,.92f,g)
   add("Tree Canopy","sphere",x,.58f,z,.62f,.78f,.62f,"#65D68A",0f,.94f,g)}
  for(i in 0 until 12){val a=i*(Math.PI/6)
   add("Landscape Rock "+i,"sphere",(span*.35f*cos(a)).toFloat(),-.35f,(span*.35f*sin(a)).toFloat(),.42f,.28f,.38f,"#929AAF",.02f,.96f,"rocks")}
 }
}
