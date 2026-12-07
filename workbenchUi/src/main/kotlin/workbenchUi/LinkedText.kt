package org.splashform.workbenchUi

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle

/**
 * A part of a text shown by [linkedText]: [text], a link calling [onClick] if it is set, else
 * shown in [color] if set, else in a subdued colour if [isSubdued] (e.g. the name of an argument).
 */
data class TextPart(val text: String, val onClick: (() -> Unit)? = null, val isSubdued: Boolean = false, val color: Color? = null)

/** The text of [parts], with those that have an action shown and acting as links. */
@Composable
fun linkedText(parts: List<TextPart>): AnnotatedString {
    val styles = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline))
    val subdued = SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)
    return buildAnnotatedString {
        parts.forEach { part ->
            when (val onClick = part.onClick) {
                null -> when {
                    part.color != null -> withStyle(SpanStyle(color = part.color)) { append(part.text) }
                    part.isSubdued -> withStyle(subdued) { append(part.text) }
                    else -> append(part.text)
                }
                else -> withLink(LinkAnnotation.Clickable(part.text, styles) { _ -> onClick() }) { append(part.text) }
            }
        }
    }
}
