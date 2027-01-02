// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
package org.nestbox.app.pilot

import android.graphics.Bitmap
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import java.util.concurrent.TimeUnit

/**
 * Local, on-device OCR for the phone agent. The bundled Chinese recognizer
 * also reads Latin text mixed into Chinese UIs; screenshots are processed in
 * process and never sent to a network service. Calls block, so run them from
 * an IO/background thread.
 */
internal object ScreenOcr {
    private const val TAG = "NestPilotOcr"
    private const val TIMEOUT_SECONDS = 15L
    private val recognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }

    /** Returns normalized lines, or an empty list if ML Kit cannot read the image. */
    @Synchronized
    fun recognize(bitmap: Bitmap): List<OcrTextLine> {
        return try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val result = Tasks.await(recognizer.process(image), TIMEOUT_SECONDS, TimeUnit.SECONDS)
            val lines = ArrayList<OcrTextLine>()
            for (block in result.textBlocks) {
                for (line in block.lines) {
                    val box = line.boundingBox ?: continue
                    lines += OcrTextLine(
                        text = line.text,
                        left = box.left,
                        top = box.top,
                        right = box.right,
                        bottom = box.bottom,
                    )
                }
            }
            normalizeOcrLines(lines)
        } catch (t: Throwable) {
            Log.w(TAG, "OCR failed: ${t.javaClass.simpleName}: ${t.message}")
            emptyList()
        }
    }
}
