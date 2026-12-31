package org.noelo.kuna.ui.components

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import org.noelo.kuna.ui.theme.KunaColors

enum class TokenKind { KEYWORD, TYPE, IDENT, FUNCTION, STRING, CHAR, NUMBER, COMMENT, PUNCT, LABEL, PLAIN }

@Immutable
data class Token(val text: String, val kind: TokenKind) {
    val isIdentifier: Boolean
        get() = kind == TokenKind.IDENT || kind == TokenKind.FUNCTION
}

/**
 * A small C tokenizer for the source pane. It runs on the rendered text instead of on the
 * IR, so renames and option changes need no extra bookkeeping.
 */
object Highlight {

    private val keywords = setOf(
        "if", "else", "while", "do", "for", "switch", "case", "default", "break", "continue",
        "return", "goto", "sizeof", "typedef", "struct", "union", "enum", "static", "extern",
        "const", "volatile", "register", "inline", "signed", "unsigned", "void", "switch",
    )

    private val types = setOf(
        "int", "char", "short", "long", "float", "double", "uint", "uchar", "ushort", "ulong",
        "bool", "size_t", "undefined1", "undefined2", "undefined4", "undefined8", "byte", "word",
    )

    fun line(text: String): List<Token> {
        val tokens = ArrayList<Token>()
        var i = 0
        val n = text.length
        while (i < n) {
            val c = text[i]
            when {
                c.isWhitespace() -> {
                    val start = i
                    while (i < n && text[i].isWhitespace()) i++
                    tokens.add(Token(text.substring(start, i), TokenKind.PLAIN))
                }
                c == '/' && i + 1 < n && text[i + 1] == '/' -> {
                    tokens.add(Token(text.substring(i), TokenKind.COMMENT))
                    i = n
                }
                c == '/' && i + 1 < n && text[i + 1] == '*' -> {
                    val end = text.indexOf("*/", i + 2)
                    val stop = if (end < 0) n else end + 2
                    tokens.add(Token(text.substring(i, stop), TokenKind.COMMENT))
                    i = stop
                }
                c == '"' -> {
                    val start = i
                    i++
                    while (i < n) {
                        if (text[i] == '\\') {
                            i += 2
                            continue
                        }
                        if (text[i] == '"') {
                            i++
                            break
                        }
                        i++
                    }
                    tokens.add(Token(text.substring(start, minOf(i, n)), TokenKind.STRING))
                }
                c == '\'' -> {
                    val start = i
                    i++
                    while (i < n) {
                        if (text[i] == '\\') {
                            i += 2
                            continue
                        }
                        if (text[i] == '\'') {
                            i++
                            break
                        }
                        i++
                    }
                    tokens.add(Token(text.substring(start, minOf(i, n)), TokenKind.CHAR))
                }
                c.isDigit() -> {
                    val start = i
                    if (c == '0' && i + 1 < n && (text[i + 1] == 'x' || text[i + 1] == 'X')) {
                        i += 2
                        while (i < n && (text[i].isLetterOrDigit())) i++
                    } else {
                        while (i < n && (text[i].isDigit() || text[i] == '.')) i++
                    }
                    tokens.add(Token(text.substring(start, i), TokenKind.NUMBER))
                }
                c.isLetter() || c == '_' -> {
                    val start = i
                    while (i < n && (text[i].isLetterOrDigit() || text[i] == '_' || text[i] == ':')) i++
                    val word = text.substring(start, i)
                    val next = nextNonSpace(text, i)
                    val kind = when {
                        word in keywords -> TokenKind.KEYWORD
                        word in types -> TokenKind.TYPE
                        next == '(' -> TokenKind.FUNCTION
                        word.endsWith(":") -> TokenKind.LABEL
                        word.startsWith("LAB_") -> TokenKind.LABEL
                        else -> TokenKind.IDENT
                    }
                    tokens.add(Token(word, kind))
                }
                else -> {
                    val start = i
                    i++
                    // keep multi-character operators together for readability
                    while (i < n && !text[i].isLetterOrDigit() && !text[i].isWhitespace() &&
                        text[i] != '"' && text[i] != '\'' && text[i] != '_' && i - start < 3
                    ) {
                        i++
                    }
                    tokens.add(Token(text.substring(start, i), TokenKind.PUNCT))
                }
            }
        }
        return tokens
    }

    private fun nextNonSpace(text: String, from: Int): Char? {
        var i = from
        while (i < text.length && text[i] == ' ') i++
        return if (i < text.length) text[i] else null
    }

    fun colorOf(kind: TokenKind, colors: KunaColors): Color = when (kind) {
        TokenKind.KEYWORD -> colors.keyword
        TokenKind.TYPE -> colors.type
        TokenKind.FUNCTION -> colors.function
        TokenKind.STRING, TokenKind.CHAR -> colors.string
        TokenKind.NUMBER -> colors.number
        TokenKind.COMMENT -> colors.comment
        TokenKind.LABEL -> colors.label
        TokenKind.PUNCT -> colors.textDim
        TokenKind.IDENT -> colors.text
        TokenKind.PLAIN -> colors.text
    }
}
