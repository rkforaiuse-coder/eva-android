package com.rushikesh.eva.assistant

import android.app.assist.AssistStructure
import android.text.InputType
import android.view.View

object ScreenParser {
    fun parse(structure: AssistStructure): String {
        val seen = LinkedHashSet<String>()

        fun walk(node: AssistStructure.ViewNode) {
            if (node.visibility != View.VISIBLE) return
            val variation = node.inputType and InputType.TYPE_MASK_VARIATION
            val isPassword = variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD

            if (!isPassword) {
                val raw = (node.text ?: node.contentDescription)?.toString()?.trim()
                if (!raw.isNullOrEmpty() && raw.length <= 500) {
                    seen.add(raw)
                }
            }
            for (i in 0 until node.childCount) {
                walk(node.getChildAt(i))
            }
        }

        for (i in 0 until structure.windowNodeCount) {
            structure.getWindowNodeAt(i).rootViewNode?.let { walk(it) }
        }
        return seen.joinToString("\n").take(4000)
    }
}
