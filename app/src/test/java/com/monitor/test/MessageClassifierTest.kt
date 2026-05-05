package com.monitor.test

import com.monitor.MessageClassifier
import org.junit.Assert.*
import org.junit.Test

class MessageClassifierTest {

    // ---- classifyByTargetName (String-based, no Handler object needed) ----

    @Test
    fun `classify ActivityThreadH LAUNCH_ACTIVITY as ACTIVITY`() {
        assertEquals("ACTIVITY",
            MessageClassifier.classifyByTargetName("android.app.ActivityThread\$H", 100))
    }

    @Test
    fun `classify ActivityThreadH RESUME_ACTIVITY as ACTIVITY`() {
        assertEquals("ACTIVITY",
            MessageClassifier.classifyByTargetName("android.app.ActivityThread\$H", 107))
    }

    @Test
    fun `classify ActivityThreadH PAUSE_ACTIVITY as ACTIVITY`() {
        assertEquals("ACTIVITY",
            MessageClassifier.classifyByTargetName("android.app.ActivityThread\$H", 101))
    }

    @Test
    fun `classify ActivityThreadH DESTROY_ACTIVITY as ACTIVITY`() {
        assertEquals("ACTIVITY",
            MessageClassifier.classifyByTargetName("android.app.ActivityThread\$H", 109))
    }

    @Test
    fun `classify ActivityThreadH NEW_INTENT as ACTIVITY`() {
        assertEquals("ACTIVITY",
            MessageClassifier.classifyByTargetName("android.app.ActivityThread\$H", 112))
    }

    @Test
    fun `classify ActivityThreadH RELAUNCH_ACTIVITY as ACTIVITY`() {
        assertEquals("ACTIVITY",
            MessageClassifier.classifyByTargetName("android.app.ActivityThread\$H", 126))
    }

    @Test
    fun `classify ActivityThreadH EXECUTE_TRANSACTION as ACTIVITY`() {
        assertEquals("ACTIVITY",
            MessageClassifier.classifyByTargetName("android.app.ActivityThread\$H", 159))
    }

    @Test
    fun `classify RECEIVER as BROADCAST`() {
        assertEquals("BROADCAST",
            MessageClassifier.classifyByTargetName("android.app.ActivityThread\$H", 113))
    }

    @Test
    fun `classify CREATE_SERVICE as SERVICE`() {
        assertEquals("SERVICE",
            MessageClassifier.classifyByTargetName("android.app.ActivityThread\$H", 114))
    }

    @Test
    fun `classify SERVICE_ARGS as SERVICE`() {
        assertEquals("SERVICE",
            MessageClassifier.classifyByTargetName("android.app.ActivityThread\$H", 115))
    }

    @Test
    fun `classify STOP_SERVICE as SERVICE`() {
        assertEquals("SERVICE",
            MessageClassifier.classifyByTargetName("android.app.ActivityThread\$H", 116))
    }

    @Test
    fun `classify BIND_SERVICE as SERVICE`() {
        assertEquals("SERVICE",
            MessageClassifier.classifyByTargetName("android.app.ActivityThread\$H", 121))
    }

    @Test
    fun `classify UNBIND_SERVICE as SERVICE`() {
        assertEquals("SERVICE",
            MessageClassifier.classifyByTargetName("android.app.ActivityThread\$H", 122))
    }

    @Test
    fun `classify BIND_APPLICATION as APP_START`() {
        assertEquals("APP_START",
            MessageClassifier.classifyByTargetName("android.app.ActivityThread\$H", 110))
    }

    @Test
    fun `classify INSTALL_PROVIDER as PROVIDER`() {
        assertEquals("PROVIDER",
            MessageClassifier.classifyByTargetName("android.app.ActivityThread\$H", 145))
    }

    @Test
    fun `classify unknown ActivityThreadH what as SYSTEM_H`() {
        assertEquals("SYSTEM_H",
            MessageClassifier.classifyByTargetName("android.app.ActivityThread\$H", 999))
    }

    @Test
    fun `classify ViewRootImpl as VSYNC`() {
        assertEquals("VSYNC",
            MessageClassifier.classifyByTargetName("android.view.ViewRootImpl\$ViewRootHandler", 0))
    }

    @Test
    fun `classify Choreographer as VSYNC`() {
        assertEquals("VSYNC",
            MessageClassifier.classifyByTargetName("android.view.Choreographer\$FrameHandler", 0))
    }

    @Test
    fun `classify TraversalRunnable as VSYNC`() {
        assertEquals("VSYNC",
            MessageClassifier.classifyByTargetName("android.view.ViewRootImpl\$TraversalRunnable", 0))
    }

    @Test
    fun `classify Input as INPUT`() {
        assertEquals("INPUT",
            MessageClassifier.classifyByTargetName("android.view.ViewRootImpl\$WindowInputEventReceiver", 0))
    }

    @Test
    fun `classify unknown handler as CUSTOM`() {
        assertEquals("CUSTOM",
            MessageClassifier.classifyByTargetName("com.example.MyHandler", 42))
    }

    // ---- isKeyMessage ----

    @Test
    fun `ACTIVITY messages are key messages`() {
        assertTrue(MessageClassifier.isKeyMessage(100))  // LAUNCH_ACTIVITY
        assertTrue(MessageClassifier.isKeyMessage(107))  // RESUME_ACTIVITY
        assertTrue(MessageClassifier.isKeyMessage(109))  // DESTROY_ACTIVITY
    }

    @Test
    fun `SERVICE messages are key messages`() {
        assertTrue(MessageClassifier.isKeyMessage(114))  // CREATE_SERVICE
        assertTrue(MessageClassifier.isKeyMessage(115))  // SERVICE_ARGS
        assertTrue(MessageClassifier.isKeyMessage(116))  // STOP_SERVICE
    }

    @Test
    fun `BROADCAST is key message`() {
        assertTrue(MessageClassifier.isKeyMessage(113))
    }

    @Test
    fun `APP_START and PROVIDER are key messages`() {
        assertTrue(MessageClassifier.isKeyMessage(110))  // BIND_APPLICATION
        assertTrue(MessageClassifier.isKeyMessage(145))  // INSTALL_PROVIDER
    }

    @Test
    fun `VSYNC is not key message`() {
        assertFalse(MessageClassifier.isKeyMessage(0))
    }

    @Test
    fun `CUSTOM what is not key message`() {
        assertFalse(MessageClassifier.isKeyMessage(42))
        assertFalse(MessageClassifier.isKeyMessage(999))
    }
}
