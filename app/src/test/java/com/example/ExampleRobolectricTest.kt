package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name matches WinDroid 11 brand`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("WinDroid 11", appName)
    }

    @Test
    fun `application initializes hardware inspector and qemu manager safely`() {
        val app = ApplicationProvider.getApplicationContext<WinDroidApplication>()
        assertNotNull(app.hardwareInspector)
        assertNotNull(app.qemuManager)
        val hw = app.hardwareInspector.inspect()
        assertNotNull(hw.deviceModel)
        val runtime = app.qemuManager.inspectRuntime()
        assertNotNull(runtime.nativeLibDir)
    }
}
