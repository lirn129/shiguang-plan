package cc.limy.plan.ui

import android.text.Html
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.fromHtml

private val whitespace = Regex("\\s+")

fun noteHtmlPlainText(html: String): String =
    runCatching {
        Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString().replace(whitespace, " ").trim()
    }.getOrDefault(html.replace(Regex("<[^>]+>"), " ").replace(whitespace, " ").trim())

fun notePreviewText(html: String): String =
    noteHtmlPlainText(html).ifEmpty {
        if (Regex("<img\\b", RegexOption.IGNORE_CASE).containsMatchIn(html)) "图片记事" else "暂无内容"
    }

fun noteHtmlAnnotatedString(html: String): AnnotatedString =
    runCatching { AnnotatedString.fromHtml(html) }
        .getOrElse { AnnotatedString(noteHtmlPlainText(html)) }
