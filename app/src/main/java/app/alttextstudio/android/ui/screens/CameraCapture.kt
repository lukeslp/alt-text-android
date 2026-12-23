/* Consumes one scoped camera capture, removing that exact temporary file even on cancellation. */
package app.alttextstudio.android.ui.screens

import java.io.File

internal suspend fun readCapturedPhoto(file: File, read: suspend () -> ByteArray?): ByteArray? =
    try {
        read()
    } finally {
        file.delete()
    }
