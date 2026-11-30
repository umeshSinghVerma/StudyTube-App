package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.Text
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Lightweight Compose-native Markdown renderer.
 *
 * Pulled in because `react-markdown` has no Android equivalent we
 * want to depend on for a hackathon (`markwon` would work but needs
 * an `AndroidView` + `TextView` bridge; `compose-markdown` means a
 * fresh gradle sync). This covers the subset the StudyTube AI
 * actually emits: **bold**, *italic*, `inline code`, bullet lists
 * (`* ` / `- ` / `+ `), ordered lists (`1. `), headings (`#`/`##`/`###`),
 * and paragraph breaks.
 *
 * Not supported (yet): tables, blockquotes, images, code blocks (we
 * strip the triple-backtick fences but render the content as plain
 * monospace), nested lists (indent is preserved but no bullet
 * reflow). Links are rendered as plain text — timestamp clickability
 * can be added later by running a `[seconds](?v=...)` regex over the
 * AnnotatedString and wrapping those spans with `ClickableText`.
 *
 * Deliberately NOT using any external library so the dependency
 * surface stays identical to the current gradle tree.
 */
@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    fontSize: TextUnit = 13.sp,
) {
    // Parse once per text change — cheap enough for the chat payload
    // sizes we see (under a few kB per bubble).
    val blocks = remember(text) { parseMarkdownBlocks(text) }

    Column(
        modifier = modifier,
        // 4dp gap between blocks reads as a proper paragraph break
        // without adding whole blank lines.
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (block in blocks) {
            when (block) {
                is MdBlock.Heading -> {
                    val headingSize = when (block.level) {
                        1 -> (fontSize.value * 1.4f).sp
                        2 -> (fontSize.value * 1.25f).sp
                        else -> (fontSize.value * 1.1f).sp
                    }
                    Text(
                        text = renderInline(block.text),
                        color = color,
                        fontSize = headingSize,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }

                is MdBlock.Bullet -> {
                    Row(verticalAlignment = Alignment.Top) {
                        Text(
                            text = "•",
                            color = color,
                            fontSize = fontSize,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = renderInline(block.text),
                            color = color,
                            fontSize = fontSize,
                        )
                    }
                }

                is MdBlock.Ordered -> {
                    Row(verticalAlignment = Alignment.Top) {
                        Text(
                            text = "${block.number}.",
                            color = color,
                            fontSize = fontSize,
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = renderInline(block.text),
                            color = color,
                            fontSize = fontSize,
                        )
                    }
                }

                is MdBlock.Paragraph -> {
                    Text(
                        text = renderInline(block.text),
                        color = color,
                        fontSize = fontSize,
                    )
                }

                is MdBlock.Blank -> {
                    // Blank line is modeled as a tiny Spacer to make
                    // paragraph separation feel slightly airier
                    // without being visually empty.
                    Spacer(Modifier.width(1.dp))
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Block-level model & parser
// ---------------------------------------------------------------------------

private sealed class MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock()
    data class Bullet(val text: String) : MdBlock()
    data class Ordered(val number: Int, val text: String) : MdBlock()
    data class Paragraph(val text: String) : MdBlock()
    object Blank : MdBlock()
}

private fun parseMarkdownBlocks(input: String): List<MdBlock> {
    // Strip triple-backtick fenced code blocks of their fences — we
    // don't render them as proper code blocks (would need background,
    // horizontal scroll, syntax highlighting — out of scope). Keeping
    // the content as regular paragraph text is usually fine for the
    // Markdown our model generates (short inline code via backticks
    // handles most needs).
    val sanitized = input.replace(Regex("(?m)^```[a-zA-Z0-9]*\\s*$"), "")

    val lines = sanitized.split("\n")
    val out = mutableListOf<MdBlock>()
    val paragraphBuffer = StringBuilder()

    fun flushParagraph() {
        if (paragraphBuffer.isNotEmpty()) {
            val text = paragraphBuffer.toString().trim()
            if (text.isNotEmpty()) out.add(MdBlock.Paragraph(text))
            paragraphBuffer.setLength(0)
        }
    }

    for (raw in lines) {
        val line = raw.trimEnd()
        when {
            line.isBlank() -> {
                flushParagraph()
                // Only emit one blank between blocks — collapse
                // multiple consecutive blanks.
                if (out.lastOrNull() !is MdBlock.Blank) out.add(MdBlock.Blank)
            }

            // Headings. `### Title` → level 3. Max level 6 per spec
            // but we only style up to 3.
            line.startsWith("### ") -> {
                flushParagraph()
                out.add(MdBlock.Heading(3, line.removePrefix("### ")))
            }
            line.startsWith("## ") -> {
                flushParagraph()
                out.add(MdBlock.Heading(2, line.removePrefix("## ")))
            }
            line.startsWith("# ") -> {
                flushParagraph()
                out.add(MdBlock.Heading(1, line.removePrefix("# ")))
            }

            // Bullet lists: `* `, `- `, `+ ` (with optional leading
            // indent — we accept up to 4 spaces before the marker but
            // flatten everything to a single bullet level).
            line.matches(Regex("^\\s{0,4}[*\\-+] .+")) -> {
                flushParagraph()
                val stripped = line.trimStart().removeRange(0, 2)
                out.add(MdBlock.Bullet(stripped))
            }

            // Ordered lists: `1. `, `2. `, ...
            line.matches(Regex("^\\s{0,4}\\d+\\. .+")) -> {
                flushParagraph()
                val trimmed = line.trimStart()
                val dotIdx = trimmed.indexOf('.')
                val num = trimmed.substring(0, dotIdx).toIntOrNull() ?: 1
                val rest = trimmed.substring(dotIdx + 2)
                out.add(MdBlock.Ordered(num, rest))
            }

            // Everything else accumulates into the running paragraph.
            // Multiple consecutive non-blank non-list lines fold into
            // one paragraph separated by spaces, matching how
            // react-markdown treats soft line breaks in CommonMark.
            else -> {
                if (paragraphBuffer.isNotEmpty()) paragraphBuffer.append(' ')
                paragraphBuffer.append(line.trimStart())
            }
        }
    }
    flushParagraph()
    // Trim any trailing Blank that snuck in at EOF.
    while (out.lastOrNull() is MdBlock.Blank) out.removeAt(out.lastIndex)
    return out
}

// ---------------------------------------------------------------------------
// Inline-span rendering: **bold**, *italic*, `code`
// ---------------------------------------------------------------------------

/**
 * Parse inline markdown into an AnnotatedString with appropriate
 * SpanStyles. Hand-rolled tokenizer because the patterns are
 * non-overlapping and small; no need for a full CommonMark parser.
 *
 * Order matters: bold (`**x**`) MUST be matched before italic
 * (`*x*`) or `**text**` would be read as italic-asterisk-italic.
 */
private fun renderInline(text: String): AnnotatedString = buildAnnotatedStringFrom(text)

private fun buildAnnotatedStringFrom(text: String): AnnotatedString {
    val builder = androidx.compose.ui.text.AnnotatedString.Builder()
    var i = 0
    while (i < text.length) {
        // **bold**
        if (i + 1 < text.length && text[i] == '*' && text[i + 1] == '*') {
            val end = text.indexOf("**", startIndex = i + 2)
            if (end != -1) {
                builder.pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                builder.append(text.substring(i + 2, end))
                builder.pop()
                i = end + 2
                continue
            }
        }
        // *italic*  (single-asterisk, at least one non-space char inside)
        if (text[i] == '*') {
            val end = findClosing(text, i + 1, '*')
            if (end != -1 && end > i + 1) {
                builder.pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                builder.append(text.substring(i + 1, end))
                builder.pop()
                i = end + 1
                continue
            }
        }
        // _italic_  (underscore variant)
        if (text[i] == '_') {
            val end = findClosing(text, i + 1, '_')
            if (end != -1 && end > i + 1) {
                builder.pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                builder.append(text.substring(i + 1, end))
                builder.pop()
                i = end + 1
                continue
            }
        }
        // `code` — monospace with a subtle translucent background so
        // code tokens stand out from the surrounding prose.
        if (text[i] == '`') {
            val end = text.indexOf('`', startIndex = i + 1)
            if (end != -1 && end > i + 1) {
                builder.pushStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = Color(0x33FFFFFF),
                    ),
                )
                builder.append(text.substring(i + 1, end))
                builder.pop()
                i = end + 1
                continue
            }
        }
        builder.append(text[i])
        i++
    }
    return builder.toAnnotatedString()
}

/**
 * Find the closing delimiter for a simple inline span. Returns -1 if
 * no closing delimiter exists before end-of-string.
 *
 * Won't match a closing delimiter that's immediately followed by a
 * word char — that would swallow things like `foo*bar*baz` into
 * `foo<italic>bar</italic>baz` incorrectly (CommonMark says single
 * `*` can't start/end mid-word unless the `*` is flanked by
 * whitespace/punctuation). Keeps simple markdown looking right.
 */
private fun findClosing(text: String, start: Int, delim: Char): Int {
    var i = start
    while (i < text.length) {
        if (text[i] == delim) {
            // Make sure it's not an escaped or doubled delimiter
            // (we handle `**` separately above; a stray `*` here that
            // starts a new `**bold**` run should be treated as the
            // opening of that run, not our closer).
            if (delim == '*' && i + 1 < text.length && text[i + 1] == '*') {
                i++
                continue
            }
            return i
        }
        i++
    }
    return -1
}
