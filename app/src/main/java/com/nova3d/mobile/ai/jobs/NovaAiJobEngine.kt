package com.nova3d.mobile.ai.jobs
import com.nova3d.mobile.ai.core.*
import com.nova3d.mobile.ai.permissions.NovaAiPermissionPolicy
fun interface NovaAiTaskExecutor { fun execute(task:NovaAiTask):NovaTaskResult }
class NovaAiJobEngine(private val permissionPolicy:NovaAiPermissionPolicy=NovaAiPermissionPolicy()) {
 fun execute(plan:NovaAiPlan,userApproved:Boolean,executor:NovaAiTaskExecutor):NovaJobResult {
  if(plan.intent==NovaIntent.UNKNOWN) return NovaJobResult(plan.id,NovaJobStatus.AWAITING_APPROVAL,emptyList(),"Command intent is unclear. Ask the user to clarify before preparing project changes.")
  val decision=permissionPolicy.evaluate(plan,userApproved)
  if(!decision.allowedToExecute) return NovaJobResult(plan.id,NovaJobStatus.AWAITING_APPROVAL,emptyList(),decision.reason)
  val results=mutableListOf<NovaTaskResult>()
  for(task in plan.tasks) {
   val result=runCatching { executor.execute(task) }.getOrElse { NovaTaskResult(task.id,NovaTaskStatus.FAILED,it.message ?: "Task execution failed.") }
   results += result
   if(result.status!=NovaTaskStatus.SUCCEEDED) return NovaJobResult(plan.id,NovaJobStatus.FAILED,results,"Stopped because task did not complete successfully: "+task.title)
  }
  return NovaJobResult(plan.id,NovaJobStatus.SUCCEEDED,results,"All "+results.size+" planned tasks completed.")
 }
}
