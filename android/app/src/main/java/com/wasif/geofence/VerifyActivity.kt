package com.wasif.geofence

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.floatingactionbutton.FloatingActionButton
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Selfie verification (check-in, check-out, before going outside, admin request).
 * Live camera only: an old photo cannot be picked from the gallery. The photo is stamped with name, time and location.
 */
class VerifyActivity : AppCompatActivity() {
    companion object { const val TYPE = "type"; const val REQ = "req" }

    private lateinit var preview: PreviewView
    private lateinit var review: ImageView
    private lateinit var shutter: FloatingActionButton
    private lateinit var barReview: View
    private lateinit var progress: ProgressBar
    private var imageCapture: ImageCapture? = null
    private var bitmap: Bitmap? = null
    private var type = "request"
    private var reqId = 0
    private var minutes = 60
    private var takenTs = 0L
    private var lat: Double? = null
    private var lng: Double? = null

    private val reqCam = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startCamera() else { Util.toast(this, "Verification is not possible without camera permission"); finish() }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setContentView(R.layout.activity_verify)
        type = intent.getStringExtra(TYPE) ?: "request"
        reqId = intent.getIntExtra(REQ, 0)
        preview = findViewById(R.id.preview)
        review = findViewById(R.id.review)
        shutter = findViewById(R.id.btnShutter)
        barReview = findViewById(R.id.barReview)
        progress = findViewById(R.id.progress)
        findViewById<TextView>(R.id.tvTitle).text = when (type) {
            "checkin" -> "Check-in: show your face to the camera and take a photo"
            "checkout" -> "Check-out: show your face to the camera and take a photo"
            "leave" -> "Verification before going outside: take a selfie"
            else -> "Take a verification selfie for the admin"
        }
        shutter.setOnClickListener { capture() }
        findViewById<MaterialButton>(R.id.btnRetake).setOnClickListener { showCamera() }
        findViewById<MaterialButton>(R.id.btnSend).setOnClickListener { send() }

        locate()
        if (type == "leave") askMinutes() else begin()
    }

    private fun askMinutes() {
        val labels = arrayOf("15 minutes", "30 minutes", "1 hour", "2 hours", "4 hours")
        val mins = intArrayOf(15, 30, 60, 120, 240)
        var sel = 2
        MaterialAlertDialogBuilder(this).setTitle("How long will you be outside?")
            .setSingleChoiceItems(labels, sel) { _, w -> sel = w }
            .setPositiveButton("Next") { _, _ -> minutes = mins[sel]; begin() }
            .setNegativeButton("Cancel") { _, _ -> finish() }
            .setCancelable(false).show()
    }

    private fun begin() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCamera()
        else reqCam.launch(Manifest.permission.CAMERA)
    }

    @SuppressLint("MissingPermission")
    private fun locate() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        LocationServices.getFusedLocationProviderClient(this).lastLocation.addOnSuccessListener { l ->
            if (l != null) { lat = l.latitude; lng = l.longitude }
        }
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            val pv = Preview.Builder().build()
            pv.setSurfaceProvider(preview.surfaceProvider)
            val ic = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
            imageCapture = ic
            val sel = if (provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) CameraSelector.DEFAULT_FRONT_CAMERA
                      else CameraSelector.DEFAULT_BACK_CAMERA
            try {
                provider.unbindAll()
                provider.bindToLifecycle(this, sel, pv, ic)
            } catch (e: Exception) {
                Util.toast(this, "Could not start the camera"); finish()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun capture() {
        val ic = imageCapture ?: return
        shutter.isEnabled = false
        ic.takePicture(ContextCompat.getMainExecutor(this), object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val rot = image.imageInfo.rotationDegrees
                val raw = image.toBitmap()
                image.close()
                takenTs = System.currentTimeMillis() / 1000
                bitmap = prepare(raw, rot)
                review.setImageBitmap(bitmap)
                review.visibility = View.VISIBLE
                barReview.visibility = View.VISIBLE
                shutter.visibility = View.GONE
            }

            override fun onError(e: ImageCaptureException) {
                shutter.isEnabled = true
                Util.toast(this@VerifyActivity, "Could not take the photo, please try again")
            }
        })
    }

    private fun showCamera() {
        review.visibility = View.GONE
        barReview.visibility = View.GONE
        shutter.visibility = View.VISIBLE
        shutter.isEnabled = true
        bitmap = null
    }

    /** Rotate, downscale, and stamp name/time/location on the photo */
    private fun prepare(src: Bitmap, rot: Int): Bitmap {
        val m = Matrix()
        m.postRotate(rot.toFloat())
        var b = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
        val sc = 1024f / maxOf(b.width, b.height)
        if (sc < 1f) b = Bitmap.createScaledBitmap(b, (b.width * sc).toInt(), (b.height * sc).toInt(), true)
        val out = b.copy(Bitmap.Config.ARGB_8888, true)
        val cv = Canvas(out)
        val ts = SimpleDateFormat("dd MMM yyyy  HH:mm:ss", Locale.getDefault()).format(Date())
        val p = Prefs(this)
        val l1 = "${p.name}  •  ${Util.photoLabel(type)}"
        val loc = if (lat != null && lng != null) String.format(Locale.US, "  •  %.5f, %.5f", lat, lng) else ""
        val l2 = ts + loc
        val size = out.width * 0.04f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.textSize = size
        paint.color = Color.argb(150, 0, 0, 0)
        val boxH = size * 3.2f
        cv.drawRect(0f, out.height - boxH, out.width.toFloat(), out.height.toFloat(), paint)
        paint.color = Color.WHITE
        cv.drawText(l1, size * 0.5f, out.height - boxH + size * 1.3f, paint)
        paint.textSize = size * 0.85f
        cv.drawText(l2, size * 0.5f, out.height - boxH + size * 2.5f, paint)
        return out
    }

    private fun send() {
        val bmp = bitmap ?: return
        progress.visibility = View.VISIBLE
        barReview.visibility = View.GONE
        val app = applicationContext
        val t = type; val rq = reqId; val mn = minutes; val ts = takenTs; val la = lat; val lo = lng
        Thread {
            val baos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 75, baos)
            val meta = JSONObject().put("type", t).put("taken_ts", ts).put("minutes", mn).put("request_id", rq)
            if (la != null && lo != null) meta.put("lat", la).put("lng", lo)
            PhotoQueue.enqueue(app, baos.toByteArray(), meta)
            PhotoQueue.flush(app)
            val left = PhotoQueue.pending(app)
            runOnUiThread {
                Util.toast(this, if (left == 0) "✔ Photo sent"
                                 else "No internet: the photo is saved and will upload automatically once you are online")
                finish()
            }
        }.start()
    }
}
