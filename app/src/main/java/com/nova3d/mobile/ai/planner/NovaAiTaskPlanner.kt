package com.nova3d.mobile.ai.planner
import com.nova3d.mobile.ai.core.*
class NovaAiTaskPlanner {
 fun createPlan(command:NovaAiCommand):NovaAiPlan {
  val brief=command.originalText.trim()
  val shared=mapOf("brief" to brief)+(command.requestedCount?.let { mapOf("requestedCount" to it.toString()) } ?: emptyMap())
  fun t(type:NovaTaskType,title:String)=NovaAiTask(type=type,title=title,inputs=shared)
  val tasks=when(command.intent) {
   NovaIntent.CITY_GENERATION -> listOf(t(NovaTaskType.ANALYZE_BRIEF,"Analyze city brief"),t(NovaTaskType.BUILD_SCENE_LAYOUT,"Create city block and terrain layout"),t(NovaTaskType.GENERATE_ROADS,"Generate road and street network"),t(NovaTaskType.GENERATE_BUILDINGS,"Generate editable buildings"),t(NovaTaskType.GENERATE_ENVIRONMENT_ASSETS,"Populate city props and environment"),t(NovaTaskType.APPLY_ENVIRONMENT_SETTINGS,"Set lighting, weather and camera"),t(NovaTaskType.VALIDATE_OUTPUT,"Validate scene structure and limits"))
   NovaIntent.ENVIRONMENT_GENERATION -> listOf(t(NovaTaskType.ANALYZE_BRIEF,"Analyze environment brief"),t(NovaTaskType.BUILD_SCENE_LAYOUT,"Build terrain and environment layout"),t(NovaTaskType.GENERATE_ENVIRONMENT_ASSETS,"Generate environment assets"),t(NovaTaskType.APPLY_ENVIRONMENT_SETTINGS,"Apply atmosphere and lighting"),t(NovaTaskType.VALIDATE_OUTPUT,"Validate generated environment"))
   NovaIntent.CHARACTER_CREATION -> listOf(t(NovaTaskType.ANALYZE_BRIEF,"Analyze character description and reference"),t(NovaTaskType.CREATE_CHARACTER_CONCEPT,"Prepare character identity and design"),t(NovaTaskType.BUILD_CHARACTER_ASSET,"Generate editable character asset"),t(NovaTaskType.PREPARE_RIG,"Prepare rigging requirements"),t(NovaTaskType.VALIDATE_OUTPUT,"Validate character asset"))
   NovaIntent.STORY_PRODUCTION -> listOf(t(NovaTaskType.BREAK_DOWN_STORY,"Break story into sequences"),t(NovaTaskType.CREATE_STORYBOARD,"Create storyboard and scene briefs"),t(NovaTaskType.PLAN_SHOTS,"Plan shots, camera and continuity"),t(NovaTaskType.PREPARE_ANIMATION,"Prepare character and scene animation"),t(NovaTaskType.VALIDATE_OUTPUT,"Validate production plan"))
   NovaIntent.ANIMATION -> listOf(t(NovaTaskType.ANALYZE_BRIEF,"Analyze animation direction"),t(NovaTaskType.PREPARE_ANIMATION,"Prepare animation sequence"),t(NovaTaskType.VALIDATE_OUTPUT,"Validate animation requirements"))
   NovaIntent.VFX -> listOf(t(NovaTaskType.ANALYZE_BRIEF,"Analyze visual effect brief"),t(NovaTaskType.APPLY_VFX,"Prepare VFX stack and parameters"),t(NovaTaskType.VALIDATE_OUTPUT,"Validate VFX requirements"))
   NovaIntent.OBJECT_EDIT -> listOf(t(NovaTaskType.ANALYZE_BRIEF,"Resolve target objects and edit intent"),t(NovaTaskType.EDIT_SCENE,"Prepare scene edit operation"),t(NovaTaskType.VALIDATE_OUTPUT,"Validate proposed scene changes"))
   NovaIntent.APP_UPDATE -> listOf(t(NovaTaskType.ANALYZE_BRIEF,"Analyze requested application change"),t(NovaTaskType.PROPOSE_APP_UPDATE,"Prepare a reviewable update proposal"),t(NovaTaskType.VALIDATE_OUTPUT,"Validate update proposal and rollback plan"))
   else -> listOf(t(NovaTaskType.ANALYZE_BRIEF,"Analyze scene brief and reference inputs"),t(NovaTaskType.BUILD_SCENE_LAYOUT,"Prepare editable scene layout"),t(NovaTaskType.VALIDATE_OUTPUT,"Validate scene generation plan"))
  }
  val approval=when(command.intent){ NovaIntent.APP_UPDATE->NovaApprovalLevel.EXPLICIT_USER_APPROVAL; NovaIntent.UNKNOWN->NovaApprovalLevel.NONE; else->NovaApprovalLevel.USER_CONFIRMATION }
  val warnings=buildList {
   if(command.source!=NovaCommandSource.TEXT && command.imageUri.isNullOrBlank()) add("Image input was selected but no readable image URI was supplied.")
   if(command.intent==NovaIntent.UNKNOWN) add("Command intent is unclear; no scene or project changes will be executed.")
   if(command.intent==NovaIntent.APP_UPDATE) add("Application updates must be reviewed, tested and explicitly approved before installation.")
  }
  return NovaAiPlan(commandId=command.id,intent=command.intent,summary=brief.ifBlank { "Prepare an editable scene from the supplied reference." },tasks=tasks,approvalLevel=approval,warnings=warnings)
 }
}
