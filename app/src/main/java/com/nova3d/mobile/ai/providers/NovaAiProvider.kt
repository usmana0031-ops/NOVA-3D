package com.nova3d.mobile.ai.providers
enum class NovaProviderCapability { COMMAND_PLANNING,TEXT_GENERATION,IMAGE_UNDERSTANDING,IMAGE_TO_3D,TEXT_TO_3D,CHARACTER_GENERATION,ANIMATION_GENERATION,VFX_GENERATION }
data class NovaProviderRequest(val prompt:String,val referenceImageUri:String?=null,val projectId:String?=null)
sealed class NovaProviderResult {
 data class Success(val assetReferences:List<String>,val description:String):NovaProviderResult()
 data class Unavailable(val reason:String):NovaProviderResult()
 data class Failure(val reason:String,val retryable:Boolean=false):NovaProviderResult()
}
/** Provider boundary for future local and remote model adapters. Unsupported capabilities must not return placeholder assets. */
interface NovaAiProvider {
 val id:String
 val isAvailable:Boolean
 val capabilities:Set<NovaProviderCapability>
 fun generate(request:NovaProviderRequest,capability:NovaProviderCapability):NovaProviderResult
}
class NovaUnavailableProvider(override val id:String="unconfigured"):NovaAiProvider {
 override val isAvailable=false
 override val capabilities:Set<NovaProviderCapability> = emptySet()
 override fun generate(request:NovaProviderRequest,capability:NovaProviderCapability):NovaProviderResult =
  NovaProviderResult.Unavailable("No AI provider is configured for "+capability+". The command can be planned, but no generated asset is claimed.")
}
