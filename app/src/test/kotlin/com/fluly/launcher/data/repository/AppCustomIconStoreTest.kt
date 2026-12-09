package com.fluly.launcher.data.repository

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppCustomIconStoreTest {

    private fun pngBytes(size: Int, color: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        return ByteArrayOutputStream().use { output ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
            output.toByteArray()
        }
    }

    @Test
    fun saveSignatureAndClearRoundTrip() {
        val store = AppCustomIconStore(RuntimeEnvironment.getApplication())
        val key = "com.example.app/com.example.app.Main"

        assertFalse(store.hasCustomIcon(key))
        assertNull(store.signatureFor(key))
        assertNull(store.pathFor(key))

        assertTrue(store.savePng(key, pngBytes(64, 0xFFFF0000.toInt())))
        val firstSignature = store.signatureFor(key)
        assertNotNull(firstSignature)
        assertNotNull(store.pathFor(key))
        assertNotNull(store.loadBitmap(key, 64))

        // 再存一次完全相同的字节：mtime 与大小可能都不变，但 revision 必须让签名变化，
        // 否则覆盖图不会刷新。
        assertTrue(store.savePng(key, pngBytes(64, 0xFFFF0000.toInt())))
        val secondSignature = store.signatureFor(key)
        assertNotNull(secondSignature)
        assertNotEquals(firstSignature, secondSignature)

        assertTrue(store.clear(key))
        assertFalse(store.hasCustomIcon(key))
        assertNull(store.signatureFor(key))
    }

    @Test
    fun blankKeyIsRejected() {
        val store = AppCustomIconStore(RuntimeEnvironment.getApplication())
        assertFalse(store.savePng("", pngBytes(32, 0xFF00FF00.toInt())))
        assertFalse(store.hasCustomIcon(""))
    }
}
