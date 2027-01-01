// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.assertEquals
import kotlin.test.fail

/**
 * Conventions that DESIGN.md and PRODUCT.md state and the compiler cannot see, checked by reading
 * the source files.
 *
 * Where the code does not follow a rule everywhere yet, `allowed` gives the number of uses left in
 * each file. The number has to match: it never grows, and whoever removes a use lowers it.
 *
 * Colours are checked by [GraphicsUseFoundationTest], XML layouts by [LayoutsUseFoundationTest].
 */
class ConventionsTest {
    @Test
    fun `every text is in English, Simplified Chinese and Japanese`() =
        report(
            listOf(CHINESE, JAPANESE).flatMap { language ->
                val translated = texts.filter { it.folder == language }.map { it.name }.toSet()
                texts
                    .filter { it.folder == ENGLISH && it.needsTranslation && it.name !in translated }
                    .map { "${it.path}: ${it.name} is missing in $language" }
            },
            "Add the translation to the file of the same name in that folder. " +
                "A string that is no text for people is marked translatable=\"false\".",
        )

    @Test
    fun `every translation has an English original`() {
        val english = texts.filter { it.folder == ENGLISH }.map { it.name }.toSet()
        report(
            texts.filter { it.name !in english }.map { "${it.path}: ${it.name}" },
            "No string of this name is left in res/values, so nothing can show the translation: delete it.",
        )
    }

    @Test
    fun `text has an ellipsis, not three dots`() =
        report(
            texts.filter { "..." in it.value }.map { "${it.path}: ${it.name}" },
            "Write the one character … instead of three dots.",
        )

    /** The words are listed in GLOSSARY.md. They are Anki's own, so that the pages it draws agree with ours. */
    @Test
    fun `Chinese has one word for each thing`() {
        val words =
            mapOf(
                "卡牌" to "卡片",
                "附注" to "笔记",
                "模版" to "模板",
                "排组" to "牌组",
                "卡组" to "牌组",
                "卡片组" to "牌组",
                "笔记类型" to "笔记模板",
                "新建牌组" to "创建牌组",
                "统计信息" to "统计",
                "您" to "你",
            )
        report(
            texts.filter { it.folder == CHINESE }.flatMap { text ->
                words.filterKeys { it in text.value }.map { (wrong, right) -> "${text.path}: ${text.name} says $wrong, not $right" }
            },
            "Use the word of GLOSSARY.md.",
        )
    }

    /** English keeps the colons Upstream gave it */
    @Test
    fun `a label does not end in a colon`() {
        // sentences that introduce the choices or the details under them
        val introductions =
            setOf(
                "directory_inaccessible_after_uninstall_summary",
                "directory_revoked_after_inactivity",
                "incompatible_database_version_summary",
                "review_reminders_load_error",
            )
        report(
            chineseAndJapanese
                .filter { text -> text.name !in introductions && text.parts.any { it.trimEnd().lastOrNull() in setOf(':', '：') } }
                .map { "${it.path}: ${it.name}" },
            "The place of a label says what it belongs to: leave the colon out.",
        )
    }

    @Test
    fun `a figure stays with its Chinese or Japanese unit`() =
        report(
            chineseAndJapanese.filter { FIGURE_AT_UNIT.containsMatchIn(it.value) }.map { "${it.path}: ${it.name}" },
            "Put a space that does not break between the two: %d&#160;张.",
        )

    @Test
    fun `brackets in Chinese and Japanese are as wide as the text`() =
        report(
            chineseAndJapanese.filter { NARROW_BRACKET.containsMatchIn(it.value) }.map { "${it.path}: ${it.name}" },
            "Use （ and ）, without spaces around them.",
        )

    @Test
    fun `type sizes come from the Foundation`() =
        checkCode(
            Regex("""\d[fF]?\.sp\b|\btextSize\s*=\s*\d|\bTextUnit\(\s*\d|\bsetTextSize\((?:[^,()]+,)?\s*\d"""),
            "Use a style of MaterialTheme.foundation.type, or TextAppearance.Foundation in a View.",
        )

    @Test
    fun `text styles come from the Foundation, not from Material's slots`() =
        checkCode(
            Regex("""\bMaterialTheme\s*\.\s*typography\b"""),
            "Choose the style by its job from MaterialTheme.foundation.type: rowTitle, body, caption.",
            allowed =
                mapOf(
                    "ImageEditorToolbar.kt" to 1,
                    "SharedDecksDownloadScreen.kt" to 8,
                    "ToolbarLayoutDialog.kt" to 2,
                ),
        )

    /** Codes and keys are put in capitals too, so `uppercase()` counts only in the text given to a `Text` or a View. */
    @Test
    fun `nothing is italic, letter-spaced or in capitals`() =
        checkCode(
            Regex(
                """\bFontStyle\.Italic\b|\bTypeface\.(BOLD_)?ITALIC\b|\bletterSpacing\b|\b(isA|setA)llCaps\b|""" +
                    """(\bText\(\s*|(?<!va[lr] )\btext\s*=\s*)([^(),=\n]|\([^()\n]*\))*\.uppercase\(""",
            ),
            "Chinese and Japanese have neither italics nor capitals: show importance by size and weight, with MaterialTheme.foundation.type.",
        )

    @Test
    fun `corners come from the Foundation`() =
        checkCode(
            Regex("""\b(Absolute)?(Rounded|Cut)CornerShape\("""),
            "Use a shape of MaterialTheme.foundation.shapes, or segmentShape() for a row in a segmented list.",
            allowed =
                mapOf(
                    // shapes of one component each: Ratings, the Flag stripe, a slider's ring, a sheet and its handle, segments
                    "AnswerArea.kt" to 1,
                    "BrowserResultRow.kt" to 1,
                    "HayakiSlider.kt" to 1,
                    "ReminderEditor.kt" to 2,
                    "Segments.kt" to 1,
                    // still to be moved to the Foundation
                    "ImageEditorToolbar.kt" to 1,
                    "StudyBar.kt" to 1,
                    "ToolbarLayoutDialog.kt" to 1,
                ),
        )

    /** The kit is `common/android/…/compose/ui`; `docs/redesign/kit.md` says which part is for what. */
    @Test
    fun `menus, sheets, fields, choices and sliders come from the kit`() =
        checkCode(
            MATERIAL_CONTROL,
            "Use HayakiMenu, FoundationSheet, HayakiTextField, Segments or HayakiSlider.",
            allowed =
                mapOf(
                    // the kit's own, inside Material's
                    "FoundationSheet.kt" to 1,
                    "HayakiSlider.kt" to 1,
                    // still to be moved to the kit, with their screens
                    "BrowserChoiceSheet.kt" to 1,
                    "BrowserSearchPage.kt" to 1,
                    "NoteTypeDialogs.kt" to 1,
                    // this TextField is the content of a Note's field, nothing on a screen
                    "NoteService.kt" to 2,
                ),
        )

    @Test
    fun `a control of Material's is found however it is written`() {
        val material =
            """
            DropdownMenu(expanded, onDismiss) {
            ExposedDropdownMenuBox(expanded, onChange) {
            ModalBottomSheet(
            OutlinedTextField(value, onValueChange)
            TextField(state)
            SingleChoiceSegmentedButtonRow {
            SegmentedButton(selected, onClick, shape) { }
            Slider(value, onValueChange)
            RangeSlider(range, onRangeChange)
            """
        val kit =
            """
            HayakiMenu(items, onDismiss)
            FoundationSheet(onDismiss) {
            HayakiTextField(value, onValueChange)
            BasicTextField(value, onValueChange)
            LabelledSlider(label, value)
            HayakiSlider(value, onValueChange)
            // Slider(value)
            """
        assertEquals((2..10).map { "material:$it" }, SourceFile("material", material).find(MATERIAL_CONTROL).map { it.where })
        assertEquals(emptyList(), SourceFile("kit", kit).find(MATERIAL_CONTROL).map { it.line })
    }

    /** Screens move as `ScreenTransitions` says, which is a cut when animations are off */
    @Test
    fun `no screen appears without saying where it came from`() {
        checkCode(
            SCREEN_CUT,
            "Leave the transitions of a NavHost to ScreenHost.",
            // ScreenHost itself
            allowed = mapOf("FragmentDestinations.kt" to 1),
        )
        val planted =
            """
            NavHost(
            enterTransition = { EnterTransition.None },
            popExitTransition = { ExitTransition.None }
            """
        assertEquals(listOf(2, 3, 4).map { "planted:$it" }, SourceFile("planted", planted).find(SCREEN_CUT).map { it.where })
    }

    /** Material's own floating buttons keep the shadow the library gives them; this finds the ones we add. */
    @Test
    fun `no code adds a shadow`() =
        checkCode(
            SHADOW,
            "Only the Study button casts a shadow. Set a surface apart by its container colour, and pass 0.dp where Material asks for an elevation.",
            // two groups without a background, which cast none: they are raised to be drawn above the Card
            allowed = mapOf("ReviewerLayout.kt" to 2),
        )

    @Test
    fun `a shadow is found however it is written`() {
        val shadows =
            """
            Modifier.shadow(4.dp)
            ElevatedCard { }
            shadowElevation = 6.dp
            shadowElevation =
                if (raised) {
                    6.dp
                } else {
                    0.dp
                }
            elevation = 0.5f
            elevation = 0.dp + raise
            fun Sheet(elevation: Dp = 1.dp)
            setElevation(4f)
            CardDefaults.cardElevation(4.dp)
            CardDefaults.cardElevation(0.dp, 8.dp)
            CardDefaults.cardElevation(defaultElevation = 4.dp)
            CardDefaults.elevatedCardElevation()
            """
        val flat =
            """
            elevation = null,
            elevation = 0f
            tonalElevation = 0.dp, shadowElevation = 0.dp)
            if (elevation == raised) return
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            elevation = CardDefaults.cardElevation(0.dp, 0.dp)
            elevation = FloatingActionButtonDefaults.elevation(),
            override fun setElevation(value: Float) {
            // elevation = 4.dp
            """
        assertEquals(
            listOf(2, 3, 4, 5, 11, 12, 13, 14, 15, 16, 17, 18).map { "shadows:$it" },
            SourceFile("shadows", shadows).find(SHADOW).map { it.where },
        )
        assertEquals(emptyList(), SourceFile("flat", flat).find(SHADOW).map { it.line })
    }

    @Test
    fun `every animation can be turned off`() =
        checkCode(
            Regex(
                """\banimate\w*\(|\bAnimated(Content|Visibility)\(|\b(Crossfade|updateTransition)\(|\b(Object|Value)Animator\b|""" +
                    """\b(startAnimation|beginDelayedTransition)\(""",
            ),
            "Take the spec from MaterialTheme.foundation.motion. Where there is none, animate only if " +
                "Animations.areAnimationsEnabled(context), or take the answer as a parameter `animate: Boolean`. " +
                "The app has its own switch for this, for e-ink screens.",
            // these follow Android's setting, but not the app's own switch yet
            allowed =
                mapOf(
                    "InsertFieldDialog.kt" to 1,
                    "PronunciationControls.kt" to 1,
                    "WhiteboardToolbar.kt" to 2,
                ),
            files = interfaceCode.filter { it.find(ASKS_FOR_ANIMATIONS).isEmpty() },
        )

    @Test
    fun `no animation runs for ever`() =
        checkCode(
            Regex("""\brememberInfiniteTransition\(|\binfiniteRepeatable\(|(Animation|Animator)\.INFINITE\b"""),
            "Show a state that lasts with Material's progress indicator or a still mark, and let an animation end.",
        )

    /** Fails for a file in [files] whose number of matches of [pattern] is not the [allowed] one, or 0 */
    private fun checkCode(
        pattern: Regex,
        instead: String,
        allowed: Map<String, Int> = emptyMap(),
        files: List<SourceFile> = interfaceCode,
    ) {
        val uses = files.groupBy({ it.name }, { it.find(pattern) }).mapValues { it.value.flatten() }
        report(
            (uses.keys + allowed.keys).flatMap { name ->
                val found = uses[name].orEmpty()
                val limit = allowed[name] ?: 0
                when {
                    found.size > limit -> listOf("$name has ${found.size}, $limit allowed:") + found.map { "  ${it.where}: ${it.line}" }
                    found.size < limit -> listOf("$name has ${found.size}, $limit allowed: lower its number in ConventionsTest")
                    else -> emptyList()
                }
            },
            instead,
        )
    }

    private fun report(
        problems: List<String>,
        instead: String,
    ) {
        if (problems.isNotEmpty()) fail((listOf(instead) + problems).joinToString("\n"))
    }

    private class Text(
        val name: String,
        val value: String,
        /** The text itself, or each of those a plural or an array has */
        val parts: List<String>,
        val path: String,
        val folder: String,
        val needsTranslation: Boolean,
    )

    companion object {
        private const val ENGLISH = "values"
        private const val CHINESE = "values-zh-rCN"
        private const val JAPANESE = "values-ja"

        // test working directory is the module directory: `AnkiDroid/`
        private val ROOT = File("..").canonicalFile

        /** The modules with an interface */
        private val sourceDirs =
            listOf("AnkiDroid", "anki-common", "common/android", "note-editor", "widgets").map { File(ROOT, "$it/src/main") }

        /** Where the Foundation itself is defined */
        private val FOUNDATION = File(ROOT, "common/android/src/main/java/com/ichi2/compose/theme")

        /** No elevation, up to the end of the value */
        private const val FLAT = """0(\.0)?[fF]?(\.dp)?(?=\s*([,)};]|$)|[ \t]*\n)"""

        /**
         * A shadow modifier; a raised component of Material; an elevation set to anything but [FLAT], null or a
         * default; and a call that sets elevations by position with one that is not [FLAT]. Those it sets by
         * name are found as elevations.
         */
        private val SHADOW =
            Regex(
                """\.(shadow|dropShadow)\s*[({]|\bElevated\w+\s*[({]|""" +
                    """([eE]levation|\btranslationZ)\s*(:\s*\w+\??\s*)?\+?=\s*+(?!=|null\b|$FLAT|\w+Defaults\.)|""" +
                    """Defaults\.elevated\w*Elevation\(|""" +
                    """(Defaults\.\w*[eE]|(?<!fun )\bset\w*E)levation\((\s*$FLAT,?)*+\s*+(?!\)|\w+\s*=)""",
            )

        /** The specs of `foundation.motion` are a cut when animations are removed, so using them is asking */
        private val ASKS_FOR_ANIMATIONS = Regex("""[aA]nimations?(Enabled|Disabled)|\banimate: Boolean|\bmotion\.\w+""")

        private val interfaceCode by lazy {
            sourceDirs
                .flatMap { dir -> dir.walk().filter { it.extension in setOf("kt", "java") && !it.startsWith(FOUNDATION) } }
                .map { SourceFile(it, ROOT) }
                .also { check(it.isNotEmpty()) { "No code under $ROOT" } }
        }

        private val MATERIAL_CONTROL =
            Regex(
                """\b(DropdownMenu|ExposedDropdownMenu\w*|ModalBottomSheet|(Outlined)?(Secure)?TextField|\w*SegmentedButton(Row)?|""" +
                    """(Range|Vertical)?Slider)\s*[({]""",
            )
        private val SCREEN_CUT = Regex("""\bNavHost\(|\b(enter|exit|popEnter|popExit)Transition\s*=\s*\{?\s*(Enter|Exit)Transition\.None""")

        private const val CJK = """[\u3000-\u30FF\u3400-\u9FFF\uFF00-\uFFEF]"""

        /** A number, or the place of one, with no space or a common one before the word it is counted in */
        private val FIGURE_AT_UNIT =
            Regex(
                """(%(\d\$)?,?d|(?<![\d.#&A-Za-z%$])\d+(\.\d+)?) *(?=[个張张条项天分秒时時次件枚回個行字歳倍人つ年月週周种種题組组页]|小时|ページ|日(?!本)|MB|KB)""",
            )
        private val NARROW_BRACKET = Regex("""$CJK ?\(|\) ?$CJK|\([^()]*$CJK[^()]*\)""")

        private val chineseAndJapanese get() = texts.filter { it.folder == CHINESE || it.folder == JAPANESE }

        private fun Element.children() = (0 until childNodes.length).map { childNodes.item(it) }.filterIsInstance<Element>()

        /** Every string, plural and string array, in every language */
        private val texts by lazy {
            val builder = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            sourceDirs
                .flatMap { dir -> File(dir, "res").walk().filter { it.extension == "xml" && it.parentFile!!.name.startsWith("values") } }
                .flatMap { file ->
                    val root = builder.parse(file).documentElement
                    val isText = "MissingTranslation" !in root.getAttribute("tools:ignore")
                    root.children().filter { it.tagName in setOf("string", "plurals", "string-array") }.map {
                        Text(
                            name = it.getAttribute("name"),
                            value = it.textContent,
                            parts = it.children().map { item -> item.textContent }.ifEmpty { listOf(it.textContent) },
                            path = file.relativeTo(ROOT).path,
                            folder = file.parentFile!!.name,
                            // a string that only points at another one follows that one's translation
                            needsTranslation =
                                isText && it.getAttribute("translatable") != "false" && !it.textContent.startsWith("@string/"),
                        )
                    }
                }.also { check(it.isNotEmpty()) { "No strings under $ROOT" } }
        }
    }
}
