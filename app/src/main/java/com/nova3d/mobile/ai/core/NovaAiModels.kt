package com.nova3d.mobile.ai.core
import java.util.UUID
enum class NovaCommandSource { TEXT, IMAGE, TEXT_AND_IMAGE }
enum class NovaIntent { CITY_GENERATION, ENVIRONMENT_GENERATION, CHARACTER_CREATION, STORY_PRODUCTION, SCENE_GENERATION, OBJECT_EDIT, ANIMATION, VFX, APP_UPDATE, UNKNOWN }
enum class NovaTaskType { ANALYZE_BRIEF, BUILD_SCENE_LAYOUT, GENERATE_ROADS, GENERATE_BUILDINGS, GENERATE_ENVIRONMENT_ASSETS, APPLY_ENVIRONMENT_SETTINGS, CREATE_CHARACTER_CONCEPT, BUILD_CHARACTER_ASSET, PREPARE_RIG, BREAK_DOWN_STORY, CREATE_STORYBOARD, PLAN_SHOTS, PREPARE_ANIMATION, APPLY_VFX, EDIT_SCENE, VALIDATE_OUTPUT, PROPOSE_APP_UPDATE }
enum class NovaTaskStatus { PENDING, RUNNING, SUCCEEDED, FAILED, SKIPPED }
enum class NovaJobStatus { AWAITING_APPROVAL, READY, RUNNING, SUCCEEDED, FAILED, CANCELLED }
enum class NovaApprovalLevel { NONE, USER_CONFIRMATION, EXPLICIT_USER_APPROVAL }
data class NovaCommandInput(val text: String, val source: NovaCommandSource = NovaCommandSource.TEXT, val imageUri: String? = null, val projectId: String? = null)
data class NovaAiCommand(val id: String = UUID.randomUUID().toString(), val originalText: String, val normalizedText: String, val source: NovaCommandSource, val imageUri: String?, val projectId: String?, val intent: NovaIntent, val requestedCount: Int? = null)
data class NovaAiTask(val id: String = UUID.randomUUID().toString(), val type: NovaTaskType, val title: String, val inputs: Map<String, String> = emptyMap(), val status: NovaTaskStatus = NovaTaskStatus.PENDING, val error: String? = null)
data class NovaAiPlan(val id: String = UUID.randomUUID().toString(), val commandId: String, val intent: NovaIntent, val summary: String, val tasks: List<NovaAiTask>, val approvalLevel: NovaApprovalLevel, val warnings: List<String> = emptyList()) { val requiresApproval: Boolean get() = approvalLevel != NovaApprovalLevel.NONE }
data class NovaTaskResult(val taskId: String, val status: NovaTaskStatus, val message: String = "", val outputReferences: List<String> = emptyList())
data class NovaJobResult(val planId: String, val status: NovaJobStatus, val taskResults: List<NovaTaskResult>, val message: String)
data class NovaPreparedCommand(val command: NovaAiCommand, val plan: NovaAiPlan)
