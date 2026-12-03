package com.exmore.app.v11.ui

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.test.platform.app.InstrumentationRegistry
import org.robolectric.Shadows
import org.robolectric.util.ReflectionHelpers

/**
 * Direct semantics driver for actual Activity windows, including Compose dialogs. Avoids Espresso's
 * Robolectric modal-window idling loop; no production replacement/content stub.
 */
class ActivitySemantics(
    private val host: (() -> android.app.Activity)? = null,
    private val frame: () -> Unit,
) {
    private fun nodes(actions: Boolean = false): List<SemanticsNode> {
        val expectedHost = host?.invoke()
        fun visit(n: SemanticsNode, all: MutableList<SemanticsNode>) {
            all.add(n)
            n.children.forEach { visit(it, all) }
        }
        val resumed =
            androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)
                .toSet()
        fun activity(context: android.content.Context): android.app.Activity? =
            when (context) {
                is android.app.Activity -> context
                is android.content.ContextWrapper -> activity(context.baseContext)
                else -> null
            }
        fun view(v: View, all: MutableList<SemanticsNode>) {
            val host = activity(v.context)
            if (expectedHost != null && host != null && host != expectedHost) return
            if (resumed.isNotEmpty() && host != null && host !in resumed) return
            if (v.javaClass.simpleName == "AndroidComposeView") {
                val owner = v.javaClass.getMethod("getSemanticsOwner").invoke(v) as SemanticsOwner
                visit(owner.rootSemanticsNode, all)
            } else if (v is ViewGroup) for (i in 0 until v.childCount) view(v.getChildAt(i), all)
        }
        val global =
            ReflectionHelpers.callStaticMethod<Any>(
                Class.forName("android.view.WindowManagerGlobal"),
                "getInstance",
            )
        val roots = ReflectionHelpers.getField<List<View>>(global, "mViews").toList()
        // Take one snapshot per live window, in WindowManager stacking order.
        // ShadowDialog is process-scoped and records native as well as Compose
        // dialogs; on CI it can select an empty non-Compose root and hide every
        // real action. A Compose dialog marks its own tree with IsDialog.
        val windowTrees = roots.filter { it.isAttachedToWindow && it.visibility == View.VISIBLE }
            .map { root -> mutableListOf<SemanticsNode>().apply { view(root, this) } }
            .filter { it.isNotEmpty() }
        if (!actions) return windowTrees.flatten()
        val dialogIndex = windowTrees.indexOfLast { tree ->
            tree.any { it.config.contains(SemanticsProperties.IsDialog) }
        }
        // A real modal must still block the editor below it. Keep potential
        // Compose popup roots above the modal (e.g. an open overflow menu).
        return windowTrees.drop(dialogIndex.coerceAtLeast(0)).flatten()
    }

    private fun matches(n: SemanticsNode, text: String) =
        n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } ||
            n.config.getOrNull(SemanticsProperties.EditableText)?.text == text ||
            text in n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()

    fun has(text: String): Boolean {
        var found = false
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            found = nodes().any { matches(it, text) }
        }
        return found
    }

    fun selected(text: String): Boolean {
        var result = false
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            result =
                nodes().any {
                    matches(it, text) && it.config.getOrNull(SemanticsProperties.Selected) == true
                }
        }
        return result
    }

    fun await(text: String) = until { has(text) }

    fun until(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 15_000_000_000L
        while (!condition()) {
            if (System.nanoTime() >= deadline) {
                var dump = ""
                InstrumentationRegistry.getInstrumentation().runOnMainSync {
                    dump =
                        nodes().joinToString(" | ") {
                            it.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString {
                                it.text
                            } + ":selected=" + it.config.getOrNull(SemanticsProperties.Selected)
                        }
                }
                var actionable = ""
                InstrumentationRegistry.getInstrumentation().runOnMainSync {
                    actionable = nodes(actions = true).filter {
                        it.config.getOrNull(SemanticsActions.OnClick)?.action != null &&
                            !it.config.contains(SemanticsProperties.Disabled)
                    }.joinToString(" | ") {
                        it.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString { label -> label.text } +
                            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()
                    }
                }
                error("Activity condition timed out: $dump; actionable: $actionable")
            }
            frame()
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(32))
            Thread.sleep(10)
        }
    }

    fun click(text: String) {
        // Resolve and invoke against the same main-thread semantic snapshot:
        // startup and modal transitions can update the tree between callbacks.
        until {
            var clicked = false
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val node = nodes(actions = true).lastOrNull {
                    matches(it, text) &&
                        it.config.getOrNull(SemanticsActions.OnClick)?.action != null &&
                        !it.config.contains(SemanticsProperties.Disabled)
                }
                if (node != null) {
                    check(node.config[SemanticsActions.OnClick].action!!.invoke())
                    clicked = true
                }
            }
            clicked
        }
        frame()
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(64))
        frame()
    }

    fun clickDay(date: String) {
        until {
            var action: (() -> Boolean)? = null
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                action =
                    nodes(actions = true)
                        .lastOrNull {
                            it.config
                                .getOrNull(SemanticsProperties.ContentDescription)
                                .orEmpty()
                                .any { it.startsWith(date) }
                        }
                        ?.config
                        ?.getOrNull(SemanticsActions.OnClick)
                        ?.action
                if (action != null) check(action!!.invoke())
            }
            action != null
        }
        frame()
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(64))
        frame()
    }

    fun longClickDay(date: String) {
        var performed = false
        until {
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val n =
                    nodes(actions = true).lastOrNull {
                        it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any {
                            it.startsWith(date)
                        } && it.config.getOrNull(SemanticsActions.OnLongClick)?.action != null
                    }
                if (n != null) performed = n.config[SemanticsActions.OnLongClick].action!!.invoke()
            }
            performed
        }
        frame()
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(64))
        frame()
    }

    fun input(label: String, raw: String) {
        // A label can appear before the actual editable semantics node in a Compose dialog.
        // Wait for and invoke the real SetText action in the same main-thread snapshot.
        until {
            var performed = false
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val action = nodes(actions = true).lastOrNull {
                    matches(it, label) &&
                        it.config.getOrNull(SemanticsActions.SetText)?.action != null &&
                        !it.config.contains(SemanticsProperties.Disabled)
                }?.config?.getOrNull(SemanticsActions.SetText)?.action
                if (action != null) {
                    check(action.invoke(AnnotatedString(raw)))
                    performed = true
                }
            }
            performed
        }
        frame()
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(64))
        frame()
    }
}
