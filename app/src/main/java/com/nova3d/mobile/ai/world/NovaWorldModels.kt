package com.nova3d.mobile.ai.world
import com.nova3d.mobile.ScenePrimitive
internal enum class NovaWorldKind { CITY, NATURAL_ENVIRONMENT }
internal enum class NovaWeather { CLEAR, CLOUDY, RAIN, FOG, SNOW }
internal enum class NovaTimeOfDay { DAY, SUNSET, NIGHT }
internal enum class NovaTerrainStyle { FLAT, HILLS, MOUNTAIN, DESERT, FOREST }
internal data class NovaWorldSettings(
 val kind:NovaWorldKind=NovaWorldKind.CITY,
 val widthBlocks:Int=3,val depthBlocks:Int=3,val buildingCount:Int=18,
 val trafficCount:Int=6,val parkCount:Int=2,val maxObjects:Int=750,
 val weather:NovaWeather=NovaWeather.CLEAR,val timeOfDay:NovaTimeOfDay=NovaTimeOfDay.DAY,
 val terrain:NovaTerrainStyle=NovaTerrainStyle.FLAT
) {
 fun normalized()=copy(widthBlocks=widthBlocks.coerceIn(1,16),depthBlocks=depthBlocks.coerceIn(1,16),
  buildingCount=buildingCount.coerceIn(1,160),trafficCount=trafficCount.coerceIn(0,40),
  parkCount=parkCount.coerceIn(0,12),maxObjects=maxObjects.coerceIn(40,1200))
}
internal data class NovaGeneratedWorld(val name:String,val objects:List<ScenePrimitive>,val settings:NovaWorldSettings,val warnings:List<String>,val summary:String)
