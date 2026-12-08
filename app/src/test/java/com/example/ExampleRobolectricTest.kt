package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.device.PhoneControlExecutor
import com.example.domain.model.PhoneAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("AYRA AI", appName)
    }

    @Test
    fun `phone control parses Bengali commands and requires confirmation for calls`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val executor = PhoneControlExecutor(context)

        val ytAction = executor.tryDirectLocalCommand("ইউটিউব খুলো")
        assertTrue(ytAction is PhoneAction.OpenApp)
        assertEquals("YouTube", (ytAction as PhoneAction.OpenApp).appQuery)

        val torchAction = executor.tryDirectLocalCommand("টর্চ চালু করো")
        assertTrue(torchAction is PhoneAction.ToggleTorch)
        assertTrue((torchAction as PhoneAction.ToggleTorch).turnOn)

        val callRes = executor.execute(PhoneAction.CallContact("মা"), confirmed = false)
        assertNotNull(callRes.confirmationRequired)
        assertEquals(false, callRes.executed)
    }
}
