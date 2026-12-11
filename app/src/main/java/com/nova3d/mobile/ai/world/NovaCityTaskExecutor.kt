package com.nova3d.mobile.ai.world
import com.nova3d.mobile.ai.core.*
import com.nova3d.mobile.ai.jobs.NovaAiTaskExecutor

/** Adapter from Batch 1's approved task engine to the offline world generator. */
internal class NovaCityTaskExecutor(private val prompt:String,private val requestedCount:Int?=null,
 private val generator:NovaCityGenerator=NovaCityGenerator()):NovaAiTaskExecutor {
 var generatedWorld:NovaGeneratedWorld?=null;private set
 override fun execute(task:NovaAiTask):NovaTaskResult=when(task.type){
  NovaTaskType.ANALYZE_BRIEF->{val s=generator.settingsFromPrompt(prompt,requestedCount);ok(task,"Brief analyzed: "+s.kind+"; structures="+s.buildingCount)}
  NovaTaskType.BUILD_SCENE_LAYOUT->{generatedWorld=generator.generate(prompt,generator.settingsFromPrompt(prompt,requestedCount));val w=generatedWorld
   if(w==null)fail(task,"No scene returned.") else ok(task,w.summary,w.objects.take(20).map{it.id})}
  NovaTaskType.GENERATE_ROADS->{val w=generatedWorld
   if(w==null)fail(task,"Create layout first.") else {val a=w.objects.filter{it.name.contains("Road",true)||it.name.contains("Street",true)}
    if(a.isEmpty())fail(task,"Road geometry missing.") else ok(task,"Editable road objects: "+a.size,a.map{it.id})}}
  NovaTaskType.GENERATE_BUILDINGS->{val w=generatedWorld
   if(w==null)fail(task,"Create layout first.") else {val a=w.objects.filter{it.name.contains("Building",true)||it.name.contains("Shop",true)}
    if(a.isEmpty())fail(task,"Building geometry missing.") else ok(task,"Editable building components: "+a.size,a.map{it.id})}}
  NovaTaskType.GENERATE_ENVIRONMENT_ASSETS->{val w=generatedWorld
   if(w==null)fail(task,"Create layout first.") else ok(task,"Editable environment objects: "+w.objects.size,w.objects.map{it.id})}
  NovaTaskType.APPLY_ENVIRONMENT_SETTINGS->{val w=generatedWorld
   if(w==null)fail(task,"Generate world first.") else ok(task,"Environment metadata stored: "+w.settings.weather+", "+w.settings.timeOfDay+", "+w.settings.terrain)}
  NovaTaskType.VALIDATE_OUTPUT->{val w=generatedWorld
   if(w==null)fail(task,"No world to validate.") else if(w.objects.isNotEmpty()&&w.objects.size<=w.settings.maxObjects&&w.objects.all{it.id.isNotBlank()&&it.name.isNotBlank()})
    ok(task,"World validation passed: "+w.objects.size+" objects.") else fail(task,"World validation failed.")}
  else->fail(task,"Unsupported city/environment task: "+task.type)
 }
 private fun ok(t:NovaAiTask,m:String,refs:List<String> = emptyList())=NovaTaskResult(t.id,NovaTaskStatus.SUCCEEDED,m,refs)
 private fun fail(t:NovaAiTask,m:String)=NovaTaskResult(t.id,NovaTaskStatus.FAILED,m)
}
