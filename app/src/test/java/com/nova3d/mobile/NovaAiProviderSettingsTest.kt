package com.nova3d.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class NovaAiProviderSettingsTest {
    @Test fun fullChatCompletionsUrlIsPreserved() {
        assertEquals(
            "https://api.example.com/v1/chat/completions",
            novaChatCompletionsUrl("https://api.example.com/v1/chat/completions")
        )
    }

    @Test fun versionOneBaseGetsOnlyChatCompletionsSuffix() {
        assertEquals(
            "https://api.example.com/v1/chat/completions",
            novaChatCompletionsUrl("https://api.example.com/v1/")
        )
    }

    @Test fun rootBaseGetsVersionAndChatCompletionsPath() {
        assertEquals(
            "https://api.example.com/v1/chat/completions",
            novaChatCompletionsUrl("https://api.example.com/")
        )
    }

    @Test fun insecureHttpEndpointIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            novaChatCompletionsUrl("http://api.example.com")
        }
    }
}
