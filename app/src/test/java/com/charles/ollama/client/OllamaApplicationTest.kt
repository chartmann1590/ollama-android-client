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
        // app code must not be suppressed. This test keeps the app-code-present path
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

    @Test
    fun `suppresses descendant error with realistic filter frame in unminified build`() {
        // Regression test for the unminified-build case: when the filter catches a
        // framework exception, the stack includes the filter runnable's frame
        // (OllamaApplication$installMainLoopExceptionFilter$1.run) because that
        // runnable invokes Looper.loop(), and the exception propagates up through it.
        // This frame should be excluded from the app-code check, allowing pure
        // framework exceptions to be suppressed even when the filter's own frame is present.
        //
        // Realistic full stack shape: framework throw frames, then Handler/Looper for the
        // nested loop, then the filter frame, then outer Handler/Looper/ActivityThread frames.
        val filterFrameClass = "com.charles.ollama.client.OllamaApplication" + "\$installMainLoopExceptionFilter" + "\$1"
        val ex = IllegalArgumentException("parameter must be a descendant of this view").apply {
            stackTrace = arrayOf(
                StackTraceElement("android.view.ViewGroup", "offsetRectBetweenParentAndChild", "ViewGroup.java", 6524),
                StackTraceElement("android.view.ViewGroup", "offsetDescendantRectToMyCoords", "ViewGroup.java", 6453),
                StackTraceElement("android.view.View", "requestFitSystemWindows", "View.java", 2345),
                StackTraceElement("android.view.ViewRootImpl", "scrollToRectOrFocus", "ViewRootImpl.java", 5618),
                StackTraceElement("android.os.Handler", "handleCallback", "Handler.java", 885),
                StackTraceElement("android.os.Looper", "loopOnce", "Looper.java", 2251),
                StackTraceElement("android.os.Looper", "loop", "Looper.java", 2176),
                // This is the filter runnable's frame - the real shape in unminified builds
                StackTraceElement(filterFrameClass, "run", "OllamaApplication.kt", 132),
                StackTraceElement("android.os.Handler", "handleCallback", "Handler.java", 885),
                StackTraceElement("android.os.Looper", "loopOnce", "Looper.java", 2251),
                StackTraceElement("android.os.Looper", "loop", "Looper.java", 2176),
                StackTraceElement("android.app.ActivityThread", "main", "ActivityThread.java", 9876),
                StackTraceElement("java.lang.reflect.Method", "invoke", "Method.java", -2),
                StackTraceElement("com.android.internal.os.RuntimeInit" + "\$MethodAndArgsCaller", "run", "RuntimeInit.java", 544),
                StackTraceElement("com.android.internal.os.ZygoteInit", "main", "ZygoteInit.java", 1069),
            )
        }
        assertTrue(isSuppressibleFrameworkBug(ex))
    }

    @Test
    fun `does not suppress descendant error with realistic stack plus one app frame`() {
        // If the stack contains app code in addition to the filter's own frame,
        // this is not the framework race - it's a real app bug and must NOT be suppressed.
        val filterFrameClass = "com.charles.ollama.client.OllamaApplication" + "\$installMainLoopExceptionFilter" + "\$1"
        val ex = IllegalArgumentException("parameter must be a descendant of this view").apply {
            stackTrace = arrayOf(
                StackTraceElement("android.view.ViewGroup", "offsetRectBetweenParentAndChild", "ViewGroup.java", 6524),
                StackTraceElement("android.view.ViewGroup", "offsetDescendantRectToMyCoords", "ViewGroup.java", 6453),
                StackTraceElement("android.view.View", "requestFitSystemWindows", "View.java", 2345),
                StackTraceElement("android.view.ViewRootImpl", "scrollToRectOrFocus", "ViewRootImpl.java", 5618),
                StackTraceElement("android.os.Handler", "handleCallback", "Handler.java", 885),
                StackTraceElement("android.os.Looper", "loopOnce", "Looper.java", 2251),
                StackTraceElement("android.os.Looper", "loop", "Looper.java", 2176),
                StackTraceElement(filterFrameClass, "run", "OllamaApplication.kt", 132),
                StackTraceElement("android.os.Handler", "handleCallback", "Handler.java", 885),
                StackTraceElement("android.os.Looper", "loopOnce", "Looper.java", 2251),
                StackTraceElement("android.os.Looper", "loop", "Looper.java", 2176),
                // This app frame must prevent suppression
                StackTraceElement("com.charles.ollama.client.ui.ChatScreenKt", "ChatContent", "ChatScreen.kt", 142),
                StackTraceElement("androidx.compose.runtime.internal", "lambda", "Functions.kt", 55),
            )
        }
        assertFalse(isSuppressibleFrameworkBug(ex))
    }

    @Test
    fun `suppresses NPE with realistic filter frame in unminified build`() {
        // The NPE rule uses the same shared predicate, so it must also exclude the
        // filter runnable frame when the entire stack is framework code.
        val filterFrameClass = "com.charles.ollama.client.OllamaApplication" + "\$installMainLoopExceptionFilter" + "\$1"
        val ex = NullPointerException().apply {
            stackTrace = arrayOf(
                StackTraceElement("android.view.ViewGroup", "dispatchHoverEvent", "ViewGroup.java", 4567),
                StackTraceElement("android.view.ViewRootImpl", "handleHoverEvent", "ViewRootImpl.java", 3456),
                StackTraceElement("android.os.Handler", "handleCallback", "Handler.java", 885),
                StackTraceElement("android.os.Looper", "loopOnce", "Looper.java", 2251),
                StackTraceElement("android.os.Looper", "loop", "Looper.java", 2176),
                // Filter runnable frame - must be excluded from app-code check
                StackTraceElement(filterFrameClass, "run", "OllamaApplication.kt", 132),
                StackTraceElement("android.os.Handler", "handleCallback", "Handler.java", 885),
                StackTraceElement("android.os.Looper", "loopOnce", "Looper.java", 2251),
                StackTraceElement("android.os.Looper", "loop", "Looper.java", 2176),
                StackTraceElement("android.app.ActivityThread", "main", "ActivityThread.java", 9876),
            )
        }
        assertTrue(isSuppressibleFrameworkBug(ex))
    }

    @Test
    fun `does not suppress NPE with realistic stack plus one app frame`() {
        // If the stack contains app code, the NPE might be an app bug and must NOT be suppressed.
        val filterFrameClass = "com.charles.ollama.client.OllamaApplication" + "\$installMainLoopExceptionFilter" + "\$1"
        val ex = NullPointerException().apply {
            stackTrace = arrayOf(
                StackTraceElement("android.view.ViewGroup", "dispatchHoverEvent", "ViewGroup.java", 4567),
                StackTraceElement("android.view.ViewRootImpl", "handleHoverEvent", "ViewRootImpl.java", 3456),
                StackTraceElement("android.os.Handler", "handleCallback", "Handler.java", 885),
                StackTraceElement("android.os.Looper", "loopOnce", "Looper.java", 2251),
                StackTraceElement("android.os.Looper", "loop", "Looper.java", 2176),
                StackTraceElement(filterFrameClass, "run", "OllamaApplication.kt", 132),
                StackTraceElement("android.os.Handler", "handleCallback", "Handler.java", 885),
                StackTraceElement("android.os.Looper", "loopOnce", "Looper.java", 2251),
                StackTraceElement("android.os.Looper", "loop", "Looper.java", 2176),
                // App frame prevents suppression
                StackTraceElement("com.charles.ollama.client.ui.settings.SettingsScreenKt", "SettingsContent", "SettingsScreen.kt", 88),
            )
        }
        assertFalse(isSuppressibleFrameworkBug(ex))
    }

    @Test
    fun `does not suppress descendant error when OllamaApplication itself has app frame`() {
        // App frames in OllamaApplication itself (like onCreate) must still cause crashes.
        // This proves the exclusion is narrow: only the filter runnable, not the entire class.
        val ex = IllegalArgumentException("parameter must be a descendant of this view").apply {
            stackTrace = arrayOf(
                StackTraceElement("android.view.ViewGroup", "offsetRectBetweenParentAndChild", "ViewGroup.java", 6524),
                StackTraceElement("android.view.ViewRootImpl", "scrollToRectOrFocus", "ViewRootImpl.java", 5618),
                StackTraceElement("android.os.Handler", "handleCallback", "Handler.java", 885),
                StackTraceElement("android.os.Looper", "loopOnce", "Looper.java", 2251),
                StackTraceElement("android.os.Looper", "loop", "Looper.java", 2176),
                // This is NOT the filter runnable - it's OllamaApplication.onCreate,
                // which is app code that must cause a crash
                StackTraceElement("com.charles.ollama.client.OllamaApplication", "onCreate", "OllamaApplication.kt", 45),
                StackTraceElement("android.app.Instrumentation", "callApplicationOnCreate", "Instrumentation.java", 1118),
            )
        }
        assertFalse(isSuppressibleFrameworkBug(ex))
    }
}
