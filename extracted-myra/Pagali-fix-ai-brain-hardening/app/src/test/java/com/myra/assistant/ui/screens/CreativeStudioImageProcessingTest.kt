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
    fun greetingCardCreatesSeparateFullSizeBitmapWithoutChangingOriginal() {
        val background = Bitmap.createBitmap(600, 750, Bitmap.Config.ARGB_8888)
        val originalColor = Color.rgb(36, 72, 108)
        background.eraseColor(originalColor)

        val result = renderGreetingCard(
            background,
            "जन्मदिन की हार्दिक शुभकामनाएँ। आपका जीवन खुशियों से भरा रहे।",
        )

        assertNotSame(background, result)
        assertEquals(600, result.width)
        assertEquals(750, result.height)
        assertEquals(originalColor, background.getPixel(300, 375))
        assertEquals(Bitmap.Config.ARGB_8888, result.config)
        assertTrue(result.isMutable)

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
