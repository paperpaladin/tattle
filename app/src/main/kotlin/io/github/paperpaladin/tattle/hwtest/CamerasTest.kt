// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.hwtest

import android.Manifest
import android.content.res.Configuration
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.providers.cameraFacingName

/** A camera to preview: its id, and the logical camera it is part of when it is a physical id the id list leaves out. */
private class PreviewTarget(val id: String, val physicalOf: String?)

private const val MAX_PREVIEW_PIXELS = 1280 * 960

/** Every listed camera id in turn, then the physical ids behind logical cameras that are not listed. */
@Composable
internal fun CamerasTest(finish: Finish) {
    WithPermission(Manifest.permission.CAMERA, finish) { CamerasBody(finish) }
}

@Composable
private fun CamerasBody(finish: Finish) {
    val manager = LocalContext.current.getSystemService(CameraManager::class.java)
    val targets = remember {
        runCatching {
            val listed = manager!!.cameraIdList.toList()
            val physical = if (Build.VERSION.SDK_INT >= 28) {
                listed.flatMap { logical ->
                    runCatching { manager.getCameraCharacteristics(logical).physicalCameraIds }.getOrDefault(emptySet())
                        .filter { it !in listed }.map { PreviewTarget(it, logical) }
                }.distinctBy { it.id }
            } else {
                emptyList()
            }
            listed.map { PreviewTarget(it, null) } + physical
        }.getOrDefault(emptyList())
    }
    if (manager == null || targets.isEmpty()) {
        UnavailableFrame(stringResource(R.string.hwtest_cameras_none), finish)
        return
    }
    val resources = LocalResources.current
    var index by remember { mutableIntStateOf(0) }
    val streamed = remember { mutableStateListOf<String>() }
    val target = targets[index]
    TestFrame(
        stringResource(R.string.hwtest_cameras_help),
        finish,
        note = { resources.getQuantityString(R.plurals.hwtest_cameras_note, targets.size, streamed.distinct().size, targets.size) },
        // No camera has shown a picture (all busy, disabled or failing): nothing to pass.
        passEnabled = streamed.isNotEmpty(),
    ) {
        val facing = runCatching { manager.getCameraCharacteristics(target.id).get(CameraCharacteristics.LENS_FACING) }.getOrNull()
        Text(
            if (target.physicalOf == null) {
                stringResource(R.string.hwtest_cameras_label, index + 1, targets.size, target.id, facing?.let(::cameraFacingName).orEmpty())
            } else {
                stringResource(R.string.hwtest_cameras_label_physical, index + 1, targets.size, target.id, target.physicalOf)
            },
            style = MaterialTheme.typography.titleSmall,
        )
        // A new key closes the old preview before the next one opens.
        key(target.id) { CameraPreview(manager, target.id) { streamed += target.id } }
        Row(Modifier.fillMaxWidth()) {
            TextButton(onClick = { index = (index + 1) % targets.size }, enabled = targets.size > 1) {
                Text(stringResource(R.string.hwtest_next))
            }
        }
    }
}

/** What one preview holds open. Closing is safe to call twice and safe while an open is still in flight. */
private class CameraHold {
    val handler = Handler(Looper.getMainLooper())

    @Volatile
    var closed = false
    var device: CameraDevice? = null
    var session: CameraCaptureSession? = null

    fun close() {
        closed = true
        runCatching { session?.close() }
        runCatching { device?.close() }
        session = null
        device = null
    }
}

private fun errorName(code: Int): String = when (code) {
    CameraDevice.StateCallback.ERROR_CAMERA_IN_USE -> "ERROR_CAMERA_IN_USE"
    CameraDevice.StateCallback.ERROR_MAX_CAMERAS_IN_USE -> "ERROR_MAX_CAMERAS_IN_USE"
    CameraDevice.StateCallback.ERROR_CAMERA_DISABLED -> "ERROR_CAMERA_DISABLED"
    CameraDevice.StateCallback.ERROR_CAMERA_DEVICE -> "ERROR_CAMERA_DEVICE"
    CameraDevice.StateCallback.ERROR_CAMERA_SERVICE -> "ERROR_CAMERA_SERVICE"
    else -> "unknown"
}

@Composable
private fun CameraPreview(manager: CameraManager, id: String, onStreaming: () -> Unit) {
    val resources = LocalResources.current
    val hold = remember { CameraHold() }
    var status by remember { mutableStateOf(resources.getString(R.string.hwtest_cameras_opening)) }
    val chars = remember(id) { runCatching { manager.getCameraCharacteristics(id) }.getOrNull() }
    val size = remember(id) {
        chars?.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)?.getOutputSizes(SurfaceTexture::class.java)
            ?.filter { it.width * it.height <= MAX_PREVIEW_PIXELS }?.maxByOrNull { it.width * it.height }
    }
    DisposableEffect(Unit) { onDispose { hold.close() } }
    if (size == null) {
        Text(stringResource(R.string.hwtest_cameras_no_size), color = MaterialTheme.colorScheme.error)
        return
    }
    // The preview buffer is in sensor orientation, which the texture view turns to the device's natural one.
    val portrait = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
    val sensor = chars?.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0
    val swapped = (sensor % 180 == 90) == portrait
    val ratio = if (swapped) size.height.toFloat() / size.width else size.width.toFloat() / size.height

    fun open(texture: SurfaceTexture) {
        texture.setDefaultBufferSize(size.width, size.height)
        val surface = Surface(texture)
        try {
            manager.openCamera(
                id,
                object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        if (hold.closed) {
                            camera.close()
                            return
                        }
                        hold.device = camera
                        startSession(camera, surface, hold, { status = it }, onStreaming, resources.getString(R.string.hwtest_cameras_streaming, size.width, size.height))
                    }

                    override fun onDisconnected(camera: CameraDevice) {
                        camera.close()
                        status = resources.getString(R.string.hwtest_cameras_disconnected)
                    }

                    override fun onError(camera: CameraDevice, error: Int) {
                        camera.close()
                        status = resources.getString(R.string.hwtest_cameras_error, errorName(error), error)
                    }
                },
                hold.handler,
            )
        } catch (t: Throwable) {
            status = t.toString()
        }
    }

    // The open is delayed 300 ms below, to let the previous preview's close finish in the camera service.
    AndroidView(
        factory = { context ->
            TextureView(context).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                        hold.handler.postDelayed({ if (!hold.closed) open(surface) }, 300)
                    }

                    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit

                    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                        hold.close()
                        return true
                    }

                    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                }
            }
        },
        modifier = Modifier.fillMaxWidth().layout { measurable, constraints ->
            val width = constraints.maxWidth
            val placeable = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(width, (width / ratio).toInt()))
            layout(width, placeable.height) { placeable.place(0, 0) }
        },
    )
    Text(status, style = MaterialTheme.typography.bodyMedium)
}

private fun startSession(
    camera: CameraDevice,
    surface: Surface,
    hold: CameraHold,
    onStatus: (String) -> Unit,
    onStreaming: () -> Unit,
    streamingText: String,
) {
    val callback = object : CameraCaptureSession.StateCallback() {
        override fun onConfigured(session: CameraCaptureSession) {
            if (hold.closed) {
                session.close()
                return
            }
            hold.session = session
            try {
                val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply { addTarget(surface) }.build()
                session.setRepeatingRequest(request, null, hold.handler)
                onStatus(streamingText)
                onStreaming()
            } catch (t: Throwable) {
                onStatus(t.toString())
            }
        }

        override fun onConfigureFailed(session: CameraCaptureSession) {
            onStatus("onConfigureFailed")
        }
    }
    try {
        if (Build.VERSION.SDK_INT >= 28) {
            camera.createCaptureSession(
                SessionConfiguration(SessionConfiguration.SESSION_REGULAR, listOf(OutputConfiguration(surface)), { hold.handler.post(it) }, callback),
            )
        } else {
            @Suppress("DEPRECATION")
            camera.createCaptureSession(listOf(surface), callback, hold.handler)
        }
    } catch (t: Throwable) {
        onStatus(t.toString())
    }
}
