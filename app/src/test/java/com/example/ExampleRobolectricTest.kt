package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.firebase.FirebaseApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `app name matches Naba Patch Engine and Firebase absence does not crash`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Naba Patch Engine", appName)

    // Verify no crash when google-services.json is absent
    assertFalse(FirebaseApp.getApps(context).isNotEmpty())
    val container = (context.applicationContext as? NabaApplication)?.container
    assertNotNull(container)
  }
}
