package com.nova3d.mobile.ai.jobs
import com.nova3d.mobile.ai.core.*
import com.nova3d.mobile.ai.permissions.NovaAiPermissionPolicy
fun interface NovaAiTaskExecutor { fun execute(task:NovaAiTask):NovaTaskResult }
class NovaAiJobEngine(private val permissionPolicy:NovaAiPermissionPolicy=NovaAiPermissionPolicy()) {
 fun execute(plan:NovaAiPlan,userApproved:Boolean,executor:NovaAiTaskExecutor):NovaJobResult {
  val decision=permissionPolicy.evaluate(plan,userApproved)
  if(!decision.allowedToExecute) return NovaJobResult(plan.id,NovaJobStatus.AWAITING_APPROVAL,emptyList(),decision.reason)
  val results=mutableListOf<NovaTaskResult>()
  for(task in plan.tasks) {
   val result=runCatching { executor.execute(task) }.getOrElse { NovaTaskResult(task.id,NovaTaskStatus.FAILED,it.message ?: "Task execution failed.") }
   results += result
   if(result.status==NovaTaskStatus.FAILED) return NovaJobResult(plan.id,NovaJobStatus.FAILED,results,"Stopped after task failure: "+task.title)
  }
  return NovaJobResult(plan.id,NovaJobStatus.SUCCEEDED,results,"All "+results.size+" planned tasks completed.")
 }
}
