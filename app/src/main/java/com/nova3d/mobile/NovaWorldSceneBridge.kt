package com.nova3d.mobile

import com.nova3d.mobile.ai.core.NovaAiDirector
import com.nova3d.mobile.ai.core.NovaCommandInput
import com.nova3d.mobile.ai.core.NovaIntent
import com.nova3d.mobile.ai.core.NovaJobStatus
import com.nova3d.mobile.ai.world.NovaCityTaskExecutor

/**
 * Routes city/environment requests through the approved AI task engine.
 * Other existing scene presets keep using the original generator unchanged.
 */
internal fun generateNovaDirectorScene(prompt: String): List<ScenePrimitive> {
    val director = NovaAiDirector()
    val prepared = director.prepare(NovaCommandInput(prompt))
    if (prepared.command.intent != NovaIntent.CITY_GENERATION &&
        prepared.command.intent != NovaIntent.ENVIRONMENT_GENERATION) {
        return generateDirectorScene(prompt)
    }
    val executor = NovaCityTaskExecutor(prompt, prepared.command.requestedCount)
    val result = director.execute(prepared, userApproved = true, executor = executor)
    return if (result.status == NovaJobStatus.SUCCEEDED) {
        executor.generatedWorld?.objects ?: emptyList()
    } else {
        generateDirectorScene(prompt)
    }
}
