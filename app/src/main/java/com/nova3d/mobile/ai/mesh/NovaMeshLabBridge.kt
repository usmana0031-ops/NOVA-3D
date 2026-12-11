package com.nova3d.mobile.ai.mesh

import com.nova3d.mobile.ScenePrimitive

internal object NovaMeshLabBridge {
    fun open(obj: ScenePrimitive): NovaMeshDocument = NovaMeshDocument.fromPrimitive(obj)
    fun validate(document: NovaMeshDocument): NovaMeshValidation =
        NovaMeshValidation(document.validate().isEmpty(), document.validate())
}

internal data class NovaMeshValidation(val isValid: Boolean, val issues: List<String>)
