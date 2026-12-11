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
 @Test fun weatherAndTimeCreateVisibleEditableSceneElements(){
  val g=NovaCityGenerator();val settings=g.settingsFromPrompt("Create a rainy neon city at night")
  assertEquals(NovaWeather.RAIN,settings.weather);assertEquals(NovaTimeOfDay.NIGHT,settings.timeOfDay)
  val world=g.generate("rainy night city",settings)
  assertTrue(world.objects.any{it.name=="Moon"})
  assertTrue(world.objects.count{it.name.startsWith("Rain drop")} > 20)
  assertTrue(world.objects.any{it.name.startsWith("Street Light")})
  assertTrue(world.warnings.none{it.contains("renderer integration")})
  assertTrue(world.warnings.any{it.contains("static particle geometry")})
 }
 @Test fun cloudyAndFogWeatherAreRepresentedByEditableObjects(){
  val g=NovaCityGenerator()
  val clouds=g.generate("Create a cloudy city")
  val fog=g.generate("Create a foggy city")
  assertTrue(clouds.objects.any{it.name.startsWith("Cloud bank")})
  assertTrue(fog.objects.any{it.name.startsWith("Ground fog")})
 }
 @Test fun snowWeatherCreatesEditableSnowParticles(){
  val g=NovaCityGenerator();val world=g.generate("Create a snowy mountain environment")
  assertTrue(world.objects.count{it.name.startsWith("Snow flake")} > 20)
 }
 @Test fun atmosphereRespectsSceneObjectBudget(){
  val g=NovaCityGenerator()
  val settings=g.settingsFromPrompt("Create a huge rainy city at night").copy(maxObjects=80)
  val world=g.generate("Create a huge rainy city at night",settings)
  assertTrue(world.objects.size<=80)
  assertTrue(world.objects.all{it.id.isNotBlank()})
  assertTrue(world.warnings.any{it.contains("Object limit")})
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
