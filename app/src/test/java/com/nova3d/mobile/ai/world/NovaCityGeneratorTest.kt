package com.nova3d.mobile.ai.world
import com.nova3d.mobile.ai.commands.NovaAiCommandParser
import com.nova3d.mobile.ai.core.*
import org.junit.Assert.*
import org.junit.Test

class NovaCityGeneratorTest {
 @Test fun romanUrduCreatesEditableCityRoadsBuildingsAndParks(){
  val p="Mere liye 12 buildings wali bari city banao roads aur parks ke sath";val g=NovaCityGenerator()
  val w=g.generate(p,g.settingsFromPrompt(p,12))
  assertEquals(NovaWorldKind.CITY,w.settings.kind)
  assertTrue(w.objects.any{it.name.contains("Road")})
  assertTrue(w.objects.any{it.name.contains("Building")||it.name.contains("Shop")})
  assertTrue(w.objects.any{it.name.contains("Park")})
  assertTrue(w.objects.all{it.id.isNotBlank()&&it.name.isNotBlank()})
  assertTrue(w.objects.size<=w.settings.maxObjects)
 }
 @Test fun naturalEnvironmentCreatesTerrainTreesAndRocks(){
  val w=NovaCityGenerator().generate("Create a mountain forest environment")
  assertEquals(NovaWorldKind.NATURAL_ENVIRONMENT,w.settings.kind)
  assertTrue(w.objects.any{it.name.contains("Terrain")})
  assertTrue(w.objects.any{it.name.contains("Tree")})
  assertTrue(w.objects.any{it.name.contains("Rock")})
 }
 @Test fun requestedCountAndObjectLimitAreClamped(){
  val g=NovaCityGenerator();val s=g.settingsFromPrompt("Create a huge city",10000).copy(maxObjects=45)
  val w=g.generate("Create a huge city",s)
  assertEquals(160,w.settings.buildingCount);assertTrue(w.objects.size<=45)
  assertTrue(w.warnings.any{it.contains("Object limit")})
 }
 @Test fun weatherAndTimeAreRecognizedAndRendererLimitIsHonest(){
  val g=NovaCityGenerator();val s=g.settingsFromPrompt("Create a rainy neon city at night")
  assertEquals(NovaWeather.RAIN,s.weather);assertEquals(NovaTimeOfDay.NIGHT,s.timeOfDay)
  assertTrue(g.generate("rainy night city",s).warnings.any{it.contains("renderer integration")})
 }
 @Test fun batchOneEngineRunsCityGenerationEndToEnd(){
  val p="Create a city with roads and buildings";val prepared=NovaAiDirector().prepare(NovaCommandInput(p))
  val executor=NovaCityTaskExecutor(p);val result=NovaAiDirector().execute(prepared,true,executor)
  assertEquals(NovaJobStatus.SUCCEEDED,result.status);assertNotNull(executor.generatedWorld)
  assertTrue(executor.generatedWorld!!.objects.isNotEmpty())
 }
 @Test fun romanUrduCityCommandCountIsParsed(){
  val c=NovaAiCommandParser().parse(NovaCommandInput("Shehar banao aur 25 buildings add kro"))
  assertEquals(NovaIntent.CITY_GENERATION,c.intent);assertEquals(25,c.requestedCount)
 }
}
