package com.myra.assistant.ui.screens

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CreativeStudioImageProcessingTest {
    @Test
    fun greetingCardOverlaysExactHindiMessageOnANewBitmap() {
        val background = Bitmap.createBitmap(600, 750, Bitmap.Config.ARGB_8888)
        background.eraseColor(Color.rgb(36, 72, 108))

        val result = renderGreetingCard(
            background,
            "जन्मदिन की हार्दिक शुभकामनाएँ। आपका जीवन खुशियों से भरा रहे।",
        )

        assertNotSame(background, result)
        assertEquals(600, result.width)
        assertEquals(750, result.height)
        // The center of the translucent panel is safely away from rounded corners and text layout edges.
        assertTrue(result.getPixel(300, 375) != background.getPixel(300, 375))

        result.recycle()
        background.recycle()
    }

    @Test(expected = IllegalArgumentException::class)
    fun greetingCardRejectsAnEmptyMessage() {
        val background = Bitmap.createBitmap(100, 120, Bitmap.Config.ARGB_8888)
        try {
            renderGreetingCard(background, " ")
        } finally {
            background.recycle()
        }
    }
}
