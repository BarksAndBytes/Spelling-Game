package com.barksandbytes.spelling.camera

import android.util.Log
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.barksandbytes.spelling.tiles.RackReading
import com.barksandbytes.spelling.tiles.RecognizerConfig
import com.barksandbytes.spelling.tiles.TileRecognizer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Reads the tile rack from every analysed camera frame, all on the phone, and optionally
 * shows the camera picture. With [showPreview] off, nothing is drawn and only the readings
 * come back, so kids see the letters rather than themselves.
 * Frames are read as the sensor sees them (not mirrored like the selfie preview): the phone
 * stands behind the rack facing the kid, so that puts the tiles in spelling order.
 */
@Composable
fun RackCamera(
    front: Boolean,
    rightToLeft: Boolean,
    modifier: Modifier = Modifier,
    showPreview: Boolean = true,
    onReading: (RackReading) -> Unit,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val latest by rememberUpdatedState(onReading)

    DisposableEffect(front, rightToLeft, showPreview, owner) {
        val analysisExecutor = Executors.newSingleThreadExecutor()
        val main = ContextCompat.getMainExecutor(context)
        val disposed = AtomicBoolean(false)
        var recognizer: TileRecognizer? = null // only touched on analysisExecutor
        analysisExecutor.execute { recognizer = TileRecognizer(config = RecognizerConfig(flipOrder = rightToLeft)) }

        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (disposed.get()) return@addListener
            val provider = future.get()
            val preview = if (showPreview) {
                Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
            } else {
                null
            }
            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(
                    ResolutionSelector.Builder()
                        .setResolutionStrategy(
                            ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                        )
                        .build()
                )
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(analysisExecutor) { frame ->
                frame.use {
                    val r = recognizer ?: return@setAnalyzer
                    val reading = r.recognize(it.toUprightArgb(mirror = false))
                    main.execute { if (!disposed.get()) latest(reading) }
                }
            }
            val selector = if (front && provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                CameraSelector.DEFAULT_FRONT_CAMERA
            } else {
                CameraSelector.DEFAULT_BACK_CAMERA
            }
            try {
                provider.unbindAll()
                val useCases = listOfNotNull(preview, analysis).toTypedArray()
                provider.bindToLifecycle(owner, selector, *useCases)
            } catch (e: Exception) {
                Log.e("RackCamera", "Camera failed", e)
            }
        }, main)

        onDispose {
            disposed.set(true)
            if (future.isDone) {
                try {
                    future.get().unbindAll()
                } catch (e: Exception) {
                    Log.w("RackCamera", "Unbind failed", e)
                }
            }
            analysisExecutor.shutdown()
        }
    }

    if (showPreview) {
        AndroidView(factory = { previewView }, modifier = modifier)
    } else {
        Box(modifier)
    }
}
