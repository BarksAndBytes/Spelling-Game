package com.barksandbytes.spelling.poc

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
import android.util.Size
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.barksandbytes.spelling.tiles.RackReading
import com.barksandbytes.spelling.tiles.RecognizerConfig
import com.barksandbytes.spelling.tiles.TileRecognizer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Proof of concept: live camera preview, and underneath it the letters read from the
 * tiles in the rack. Everything runs on the phone; the app has no internet permission.
 */
class MainActivity : ComponentActivity() {
    private lateinit var previewView: PreviewView
    private lateinit var wordView: TextView
    private lateinit var detailsView: TextView
    private lateinit var orderButton: Button

    private lateinit var analysisExecutor: ExecutorService
    private var useFrontCamera = true
    @Volatile private var rightToLeft = false
    @Volatile private var recognizer: TileRecognizer? = null

    // A word only counts once it has been read the same way several frames running.
    private var lastWord = ""
    private var sameCount = 0

    private val askCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startCamera() else wordView.setText(R.string.need_camera)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        previewView = findViewById(R.id.preview)
        wordView = findViewById(R.id.word)
        detailsView = findViewById(R.id.details)
        orderButton = findViewById(R.id.order)
        analysisExecutor = Executors.newSingleThreadExecutor()
        analysisExecutor.execute { recognizer = TileRecognizer() } // loads the letter templates

        findViewById<Button>(R.id.switchCamera).setOnClickListener {
            useFrontCamera = !useFrontCamera
            startCamera()
        }
        orderButton.setOnClickListener {
            rightToLeft = !rightToLeft
            orderButton.setText(if (rightToLeft) R.string.order_right_to_left else R.string.order_left_to_right)
            analysisExecutor.execute { recognizer = TileRecognizer(config = RecognizerConfig(flipOrder = rightToLeft)) }
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            askCamera.launch(Manifest.permission.CAMERA)
        }
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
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
            // Read the frame as the sensor sees it, not mirrored like the selfie preview.
            // The phone faces the child from behind the rack, so the raw frame matches
            // Scott's photo: tiles in spelling order left to right, letters back-to-front.
            val mirror = false
            analysis.setAnalyzer(analysisExecutor) { frame ->
                frame.use {
                    val r = recognizer ?: return@setAnalyzer
                    val start = SystemClock.elapsedRealtime()
                    val image = it.toUprightArgb(mirror)
                    val reading = r.recognize(image)
                    val millis = SystemClock.elapsedRealtime() - start
                    runOnUiThread { show(reading, millis, image.width, image.height) }
                }
            }
            val selector = if (useFrontCamera && provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                CameraSelector.DEFAULT_FRONT_CAMERA
            } else {
                useFrontCamera = false
                CameraSelector.DEFAULT_BACK_CAMERA
            }
            try {
                provider.unbindAll()
                provider.bindToLifecycle(this, selector, preview, analysis)
            } catch (e: Exception) {
                Toast.makeText(this, "Camera failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun show(reading: RackReading, millis: Long, w: Int, h: Int) {
        val word = reading.word
        if (word == lastWord) sameCount++ else { lastWord = word; sameCount = 1 }
        val steady = sameCount >= STEADY_FRAMES

        wordView.text = when {
            word.isEmpty() -> getString(R.string.no_tiles)
            steady -> word
            else -> "$word …"
        }
        val perTile = reading.tiles.joinToString("  ") { "%c %.2f".format(it.letter, it.score) }
        detailsView.text = "tiles=${reading.tiles.size} mirrored=${reading.mirrored} " +
            "${w}x$h ${millis}ms ${if (steady) "steady" else ""}\n$perTile"
    }

    override fun onDestroy() {
        super.onDestroy()
        analysisExecutor.shutdown()
    }

    private companion object {
        const val STEADY_FRAMES = 3
    }
}
