package com.nova3d.mobile.ai.core
import com.nova3d.mobile.ai.commands.NovaAiCommandParser
import com.nova3d.mobile.ai.jobs.*
import com.nova3d.mobile.ai.permissions.NovaAiPermissionPolicy
import com.nova3d.mobile.ai.planner.NovaAiTaskPlanner
class NovaAiDirector(
 private val parser:NovaAiCommandParser=NovaAiCommandParser(),
 private val planner:NovaAiTaskPlanner=NovaAiTaskPlanner(),
 private val permissionPolicy:NovaAiPermissionPolicy=NovaAiPermissionPolicy(),
 private val jobEngine:NovaAiJobEngine=NovaAiJobEngine(permissionPolicy)
) {
 fun prepare(input:NovaCommandInput):NovaPreparedCommand { val command=parser.parse(input); return NovaPreparedCommand(command,planner.createPlan(command)) }
 fun canExecute(prepared:NovaPreparedCommand,userApproved:Boolean)=permissionPolicy.evaluate(prepared.plan,userApproved)
 fun execute(prepared:NovaPreparedCommand,userApproved:Boolean,executor:NovaAiTaskExecutor):NovaJobResult =
  jobEngine.execute(prepared.plan,userApproved,executor)
}
