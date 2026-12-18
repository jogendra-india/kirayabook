package com.kirayabook.app.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.text.TextLayoutResult
import kotlin.math.min

private fun SemanticsNode.describe(): String {
    val text = config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }
    val desc = config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")
    val tag = config.getOrNull(SemanticsProperties.TestTag)
    return listOfNotNull(text, desc, tag?.let { "#$it" }).joinToString(" / ").ifBlank { "unlabelled at $boundsInRoot" }
}

/**
 * AC-UX-3: every tappable thing is at least 48dp each way and says what it is (text or a
 * content description). Nodes cut by the edge of a scrolling list are skipped, since their
 * visible part is smaller by design.
 */
fun touchProblems(compose: ComposeTestRule): List<String> {
    val nodes = compose.onAllNodes(SemanticsMatcher("clickable") { it.config.getOrNull(SemanticsActions.OnClick) != null })
        .fetchSemanticsNodes()
    val out = mutableListOf<String>()
    for (n in nodes) {
        if (n.config.getOrNull(SemanticsProperties.Disabled) != null) continue
        val density = n.layoutInfo.density.density
        val clipped = n.boundsInRoot
        if (clipped.width < n.size.width - 1 || clipped.height < n.size.height - 1) continue
        val touch = n.touchBoundsInRoot
        val smallest = min(touch.width, touch.height) / density
        if (smallest < 47.5f) out += "too small (${smallest.toInt()}dp): ${n.describe()}"
        val labelled = n.config.getOrNull(SemanticsProperties.Text)?.any { it.isNotBlank() } == true ||
            n.config.getOrNull(SemanticsProperties.EditableText) != null ||
            n.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.isNotBlank() } == true
        if (!labelled) out += "no label: ${n.describe()}"
    }
    return out
}

/**
 * AC-UX-4: text that runs past its box without an ellipsis is cut off. Text trimmed with "…"
 * on purpose (long names in one line) is returned separately so it can be printed, not failed.
 */
fun clippedTexts(compose: ComposeTestRule): Pair<List<String>, List<String>> {
    val nodes = compose.onAllNodes(SemanticsMatcher("has text") { it.config.getOrNull(SemanticsProperties.Text) != null }, useUnmergedTree = true)
        .fetchSemanticsNodes()
    val cut = mutableListOf<String>()
    val trimmed = mutableListOf<String>()
    compose.runOnIdle {
        for (n in nodes) {
            val action = n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action ?: continue
            val results = mutableListOf<TextLayoutResult>()
            if (action(results) != true) continue
            for (r in results) {
                // Cut off means: a line drawn past the right edge of its box, or text left over
                // after the last allowed line. (The layout's own overflow flags are set for
                // nearly every text under Robolectric, so they are not used.)
                val text = r.layoutInput.text.text
                if (text.isBlank() || r.lineCount == 0) continue
                val tooWide = (0 until r.lineCount).any { r.getLineRight(it) > r.size.width + 2f }
                val left = r.getLineEnd(r.lineCount - 1, visibleEnd = true) < text.trimEnd().length
                if (!tooWide && !left) continue
                if ((0 until r.lineCount).any { r.isLineEllipsized(it) }) trimmed += text else cut += "\"$text\""
            }
        }
    }
    return cut to trimmed
}
