package com.nova3d.mobile.ai
import com.nova3d.mobile.ai.commands.NovaAiCommandParser
import com.nova3d.mobile.ai.core.*
import com.nova3d.mobile.ai.jobs.NovaAiTaskExecutor
import com.nova3d.mobile.ai.permissions.NovaAiPermissionPolicy
import com.nova3d.mobile.ai.planner.NovaAiTaskPlanner
import org.junit.Assert.*
import org.junit.Test
class NovaAiCoreTest {
 @Test fun parsesRomanUrduCityCommand() {
  val command=NovaAiCommandParser().parse(NovaCommandInput("Mere liye 20 buildings wali complete city banao"))
  assertEquals(NovaIntent.CITY_GENERATION,command.intent); assertEquals(20,command.requestedCount)
 }
 @Test fun cityPlanContainsOrderedProductionTasks() {
  val command=NovaAiCommandParser().parse(NovaCommandInput("Create a complete city with roads and buildings"))
  val plan=NovaAiTaskPlanner().createPlan(command)
  assertEquals(NovaIntent.CITY_GENERATION,plan.intent)
  assertTrue(plan.tasks.indexOfFirst { it.type==NovaTaskType.GENERATE_ROADS } < plan.tasks.indexOfFirst { it.type==NovaTaskType.GENERATE_BUILDINGS })
  assertTrue(plan.requiresApproval)
 }
 @Test fun projectChangesWaitForApproval() {
  val prepared=NovaAiDirector().prepare(NovaCommandInput("Create a city"))
  assertFalse(NovaAiPermissionPolicy().evaluate(prepared.plan,false).allowedToExecute)
 }
 @Test fun appUpdateRequiresExplicitApproval() {
  val prepared=NovaAiDirector().prepare(NovaCommandInput("Update the app and add new tools"))
  assertEquals(NovaIntent.APP_UPDATE,prepared.command.intent)
  assertEquals(NovaApprovalLevel.EXPLICIT_USER_APPROVAL,prepared.plan.approvalLevel)
 }
 @Test fun executionStopsAtFirstFailedTask() {
  val prepared=NovaAiDirector().prepare(NovaCommandInput("Create a city")); var calls=0
  val result=NovaAiDirector().execute(prepared,true,NovaAiTaskExecutor { task ->
   calls++; if(calls==2) NovaTaskResult(task.id,NovaTaskStatus.FAILED,"test failure") else NovaTaskResult(task.id,NovaTaskStatus.SUCCEEDED)
  })
  assertEquals(NovaJobStatus.FAILED,result.status); assertEquals(2,calls)
 }
 @Test fun unclearCommandsNeverExecuteTasks() {
  val prepared=NovaAiDirector().prepare(NovaCommandInput("do something unusual"))
  var calls=0
  val result=NovaAiDirector().execute(prepared,true,NovaAiTaskExecutor { task -> calls++; NovaTaskResult(task.id,NovaTaskStatus.SUCCEEDED) })
  assertEquals(NovaJobStatus.AWAITING_APPROVAL,result.status); assertEquals(0,calls)
 }
}
