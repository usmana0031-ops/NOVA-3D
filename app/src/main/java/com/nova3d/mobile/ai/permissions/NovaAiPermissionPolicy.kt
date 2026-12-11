package com.nova3d.mobile.ai.permissions
import com.nova3d.mobile.ai.core.*
data class NovaApprovalDecision(val allowedToExecute:Boolean,val requiredLevel:NovaApprovalLevel,val reason:String)
class NovaAiPermissionPolicy {
 fun evaluate(plan:NovaAiPlan,userApproved:Boolean):NovaApprovalDecision {
  if(!plan.requiresApproval) return NovaApprovalDecision(true,NovaApprovalLevel.NONE,"This plan does not modify project data.")
  if(!userApproved) return NovaApprovalDecision(false,plan.approvalLevel,"Waiting for user approval before executing project changes.")
  return NovaApprovalDecision(true,plan.approvalLevel,"User approval received for this plan.")
 }
}
