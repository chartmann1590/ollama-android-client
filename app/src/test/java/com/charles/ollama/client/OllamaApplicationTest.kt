package com.charles.ollama.client

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression coverage for the Crashlytics issue where the framework throws
 * `IllegalArgumentException("parameter must be a descendant of this view")`
 * from `ViewGroup.offsetRectBetweenParentAndChild` during
 * `ViewRootImpl.scrollToRectOrFocus`. The wrapped main looper in
 * [OllamaApplication] swallows that one specific stack and reports it as a
 * non-fatal — anything else must keep crashing.
 */
class OllamaApplicationTest {

    @Test
    fun `matches the descendant rect framework race`() {
        val ex = IllegalArgumentException("parameter must be a descendant of this view").apply {
            stackTrace = arrayOf(
                StackTraceElement("android.view.ViewGroup", "offsetRectBetweenParentAndChild", "ViewGroup.java", 6524),
                StackTraceElement("android.view.ViewGroup", "offsetDescendantRectToMyCoords", "ViewGroup.java", 6453),
                StackTraceElement("android.view.ViewRootImpl", "scrollToRectOrFocus", "ViewRootImpl.java", 5618),
            )
        }
        assertTrue(isSuppressibleFrameworkBug(ex))
    }

    @Test
    fun `does not match a different IllegalArgumentException`() {
        val ex = IllegalArgumentException("something else entirely")
        assertFalse(isSuppressibleFrameworkBug(ex))
    }

    @Test
    fun `suppresses descendant error when no app code in stack`() {
        // The real-world variant that slipped through the old exact-frame rule: the
        // same IllegalArgumentException thrown from a different framework entry point
        // (here the NestedScrollView focus path), with no ViewGroup.offsetRectBetween
        // ParentAndChild frame but also no app frames. Still the framework race.
        val ex = IllegalArgumentException("parameter must be a descendant of this view").apply {
            stackTrace = arrayOf(
                StackTraceElement("android.widget.ScrollView", "scrollToRectOrFocus", "ScrollView.java", 123),
                StackTraceElement("android.widget.NestedScrollView", "isWithinDeltaOfScreen", "NestedScrollView.java", 456),
                StackTraceElement("android.widget.FrameLayout", "requestChildFocus", "FrameLayout.java", 789),
            )
        }
        assertTrue(isSuppressibleFrameworkBug(ex))
    }

    @Test
    fun `does not suppress descendant error when app code is in stack`() {
        // If the stack touches app code, this is not the framework race - it is a
        // real app bug and must NOT be suppressed, even with the same message.
        val ex = IllegalArgumentException("parameter must be a descendant of this view").apply {
            stackTrace = arrayOf(
                StackTraceElement("com.charles.ollama.client.ui.ChatScreenKt", "someChatFunction", "ChatScreen.kt", 42),
                StackTraceElement("android.view.ViewGroup", "offsetRectBetweenParentAndChild", "ViewGroup.java", 6524),
            )
        }
        assertFalse(isSuppressibleFrameworkBug(ex))
    }

    @Test
    fun `does not match the right message but wrong stack`() {
        // "parameter must be a descendant of this view" with a stack that contains
        // neither framework offset frames nor any app frames would now be suppressed
        // (no app code = framework race); this test keeps the app-code-present path
        // asserted as not suppressed.
        val ex = IllegalArgumentException("parameter must be a descendant of this view").apply {
            stackTrace = arrayOf(
                StackTraceElement("com.charles.ollama.client.MainActivity", "onResume", "MainActivity.kt", 1),
            )
        }
        assertFalse(isSuppressibleFrameworkBug(ex))
    }

    @Test
    fun `does not match other exception types`() {
        val ex = NullPointerException("parameter must be a descendant of this view")
        assertFalse(isSuppressibleFrameworkBug(ex))
    }

    @Test
    fun `does not match a null message`() {
        val ex = IllegalArgumentException()
        assertFalse(isSuppressibleFrameworkBug(ex))
    }
}
