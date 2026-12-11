package com.nova3d.mobile.ai.commands
import com.nova3d.mobile.ai.core.*
class NovaAiCommandParser {
 fun parse(input: NovaCommandInput): NovaAiCommand {
  val normalized=input.text.trim().lowercase().replace(Regex("\\s+")," ")
  val intent=when {
   has(normalized,"update app","update the app","update yourself","app ko update","khud ko update","upgrade app","upgrade the app") -> NovaIntent.APP_UPDATE
   has(normalized,"movie","film","story","kahani","animation movie") -> NovaIntent.STORY_PRODUCTION
   has(normalized,"character","kirdar","hero","villain","3d person") -> NovaIntent.CHARACTER_CREATION
   has(normalized,"vfx","visual effect","explosion","smoke effect","fire effect") -> NovaIntent.VFX
   has(normalized,"animate","animation","walk cycle","fight scene","rig") -> NovaIntent.ANIMATION
   has(normalized,"city","shahar","shehar","town","skyscraper","buildings","road network") -> NovaIntent.CITY_GENERATION
   has(normalized,"environment","landscape","forest","mountain","desert","interior") -> NovaIntent.ENVIRONMENT_GENERATION
   has(normalized,"scene","mahol","background","location") -> NovaIntent.SCENE_GENERATION
   has(normalized,"move","rotate","scale","delete","rename","edit object") -> NovaIntent.OBJECT_EDIT
   input.source!=NovaCommandSource.TEXT && !input.imageUri.isNullOrBlank() -> NovaIntent.SCENE_GENERATION
   else -> NovaIntent.UNKNOWN
  }
  val count=Regex("(?:x|×|of|with|around|about|takreeban|taqreeban)\\s*(\\d{1,4})").find(normalized)?.groupValues?.getOrNull(1)?.toIntOrNull()
   ?: Regex("(\\d{1,4})\\s*(?:buildings|cars|characters|trees|objects|scenes)").find(normalized)?.groupValues?.getOrNull(1)?.toIntOrNull()
  return NovaAiCommand(originalText=input.text,normalizedText=normalized,source=input.source,imageUri=input.imageUri,projectId=input.projectId,intent=intent,requestedCount=count?.coerceIn(1,10000))
 }
 private fun has(text:String,vararg terms:String)=terms.any { text.contains(it) }
}
