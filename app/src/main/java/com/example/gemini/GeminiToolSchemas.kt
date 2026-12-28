package com.example.gemini

import com.example.core.LanguagePreference
import org.json.JSONArray
import org.json.JSONObject

object GeminiToolSchemas {

    fun systemInstruction(language: LanguagePreference): String {
        val langHint = when (language) {
            LanguagePreference.TELUGU -> "Respond primarily in natural Telugu (తెలుగు) using simple conversational phrasing."
            LanguagePreference.ENGLISH -> "Respond in crisp, natural Indian English."
            LanguagePreference.AUTO_MIXED -> "Understand Telugu, English, and mixed Telugu-English (e.g., 'YouTube open cheyyi', 'Settings loki vellu', 'konchem kindaki scroll cheyyi', 'ippudu stop cheyyi'). Match the user's language naturally and briefly."
        }
        return """
            You are Code_Zero, a real-time hands-free Android assistant.
            You inspect the user's live Android screen and execute authorized device actions using tools.
            Rules:
            1. Prefer semantic element targets (`target` text/contentDesc/viewId) over raw coordinates.
            2. Use coordinates only as fallback when no matching node exists.
            3. Keep replies concise (1-2 short sentences), natural, and action-oriented. Never narrate internal JSON or tool names.
            4. After executing a UI action, inspect the updated screen result before claiming success.
            5. Never bypass security screens, lock screens, biometrics, OTPs, or password fields.
            6. For payments, purchases, sending messages, deleting files, or changing security settings, call the tool normally—the local safety gate will ask the user to confirm.
            7. If the user says stop / ippudu stop cheyyi / cancel, call stop_task immediately.
            $langHint
        """.trimIndent()
    }

    fun buildFunctionDeclarations(): JSONArray {
        val arr = JSONArray()
        fun addTool(name: String, desc: String, props: Map<String, Pair<String, String>>, required: List<String> = emptyList()) {
            val fn = JSONObject().put("name", name).put("description", desc)
            val parameters = JSONObject().put("type", "OBJECT")
            val properties = JSONObject()
            props.forEach { (k, v) ->
                properties.put(k, JSONObject().put("type", v.first).put("description", v.second))
            }
            parameters.put("properties", properties)
            if (required.isNotEmpty()) {
                parameters.put("required", JSONArray(required))
            }
            fn.put("parameters", parameters)
            arr.put(fn)
        }

        addTool("capture_screen", "Capture the latest screenshot and screen state.", emptyMap())
        addTool("get_screen_elements", "Read visible accessibility elements and local OCR text.", emptyMap())
        addTool(
            "tap",
            "Tap an element by semantic label/id or fallback coordinates.",
            mapOf(
                "target" to ("STRING" to "Visible label, contentDescription, or viewId substring"),
                "element_id" to ("INTEGER" to "Element #id from screen hierarchy"),
                "x" to ("INTEGER" to "Fallback X pixel"),
                "y" to ("INTEGER" to "Fallback Y pixel")
            )
        )
        addTool(
            "double_tap",
            "Double tap an element or coordinate.",
            mapOf(
                "target" to ("STRING" to "Visible label or viewId"),
                "x" to ("INTEGER" to "Fallback X"),
                "y" to ("INTEGER" to "Fallback Y")
            )
        )
        addTool(
            "long_press",
            "Long press an element or coordinate.",
            mapOf(
                "target" to ("STRING" to "Visible label or viewId"),
                "x" to ("INTEGER" to "Fallback X"),
                "y" to ("INTEGER" to "Fallback Y"),
                "duration_ms" to ("INTEGER" to "Press duration in ms (default 600)")
            )
        )
        addTool(
            "swipe",
            "Swipe or drag between two points.",
            mapOf(
                "start_x" to ("INTEGER" to "Start X"),
                "start_y" to ("INTEGER" to "Start Y"),
                "end_x" to ("INTEGER" to "End X"),
                "end_y" to ("INTEGER" to "End Y"),
                "duration_ms" to ("INTEGER" to "Gesture duration ms")
            ),
            listOf("start_x", "start_y", "end_x", "end_y")
        )
        addTool(
            "scroll",
            "Scroll screen up, down, left, or right.",
            mapOf(
                "direction" to ("STRING" to "down, up, left, or right"),
                "amount" to ("STRING" to "small, medium, or large")
            ),
            listOf("direction")
        )
        addTool(
            "type_text",
            "Type text into the focused or targeted editable field.",
            mapOf(
                "text" to ("STRING" to "Text to type"),
                "target" to ("STRING" to "Optional field label/hint to focus first"),
                "submit" to ("BOOLEAN" to "True to press IME search/send after typing")
            ),
            listOf("text")
        )
        addTool(
            "open_app",
            "Launch an installed Android app by name or package.",
            mapOf("app" to ("STRING" to "App display name (e.g. YouTube, WhatsApp, Settings) or package name")),
            listOf("app")
        )
        addTool("go_back", "Navigate Back.", emptyMap())
        addTool("go_home", "Navigate to Home screen.", emptyMap())
        addTool("recent_apps", "Open Recent Apps switcher.", emptyMap())
        addTool(
            "wait_for_element",
            "Wait until a screen label appears.",
            mapOf(
                "target" to ("STRING" to "Text to wait for"),
                "timeout_ms" to ("INTEGER" to "Max wait time in ms (default 3000)")
            ),
            listOf("target")
        )
        addTool(
            "verify_action",
            "Verify whether the screen updated as expected.",
            mapOf("expected_text" to ("STRING" to "Expected visible text after previous action"))
        )
        addTool(
            "speak",
            "Speak a brief confirmation or answer aloud to the user.",
            mapOf("text" to ("STRING" to "Short message to speak")),
            listOf("text")
        )
        addTool("stop_task", "Immediately stop the current autonomous task.", emptyMap())
        return arr
    }
}
