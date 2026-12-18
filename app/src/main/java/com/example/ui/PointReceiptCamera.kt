package com.example.ui

import android.net.Uri
import android.view.Surface
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.timeclock.PunchReceipt
import com.example.data.timeclock.PunchReceiptReader
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PointReceiptCamera(onDismiss: () -> Unit, onReceipt: (PunchReceipt) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val latestReceipt by rememberUpdatedState(onReceipt)
    val main = remember(context) { ContextCompat.getMainExecutor(context) }
    val scope = rememberCoroutineScope()
    val previewView = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FIT_CENTER
        }
    }
    val folder = remember(context) { File(context.cacheDir, "point_receipts") }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var capture by remember { mutableStateOf<ImageCapture?>(null) }
    var streaming by remember { mutableStateOf(false) }
    var capturing by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    var bindingFailed by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var activeSession by remember { mutableStateOf<Any?>(null) }
    val torchState = camera?.cameraInfo?.torchState
    var torch by remember { mutableStateOf(false) }
    DisposableEffect(owner, torchState) {
        val observer = Observer<Int> { torch = it == androidx.camera.core.TorchState.ON }
        torchState?.observe(owner, observer)
        onDispose { torchState?.removeObserver(observer) }
    }
    LaunchedEffect(folder) {
        withContext(Dispatchers.IO) {
            folder.mkdirs()
            folder.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000 }
                ?.forEach { it.delete() }
        }
    }
    DisposableEffect(owner, attempt, previewView) {
        val preview = Preview.Builder().build().apply { setSurfaceProvider(previewView.surfaceProvider) }
        val imageCapture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .build()
        val session = Any()
        activeSession = session
        var boundProvider: ProcessCameraProvider? = null
        val observer = Observer<PreviewView.StreamState> { streaming = it == PreviewView.StreamState.STREAMING }
        previewView.previewStreamState.observe(owner, observer)
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (activeSession === session) {
                try {
                    val provider = future.get()
                    boundProvider = provider
                    camera = provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture)
                    capture = imageCapture
                } catch (_: Exception) {
                    bindingFailed = true
                    error = "Não foi possível iniciar a câmera do NRD. Verifique a permissão e tente novamente."
                }
            }
        }, main)
        onDispose {
            activeSession = null
            capture = null
            camera = null
            streaming = false
            previewView.previewStreamState.removeObserver(observer)
            boundProvider?.unbind(preview, imageCapture)
        }
    }
    fun takePhoto() {
        val imageCapture = capture ?: return
        val session = activeSession ?: return
        if (!streaming || capturing || reading) return
        capturing = true
        error = null
        var pending: File? = null
        try {
            folder.mkdirs()
            val file = File.createTempFile("point-", ".jpg", folder)
            pending = file
            imageCapture.targetRotation = previewView.display?.rotation ?: Surface.ROTATION_0
            imageCapture.takePicture(ImageCapture.OutputFileOptions.Builder(file).build(), main,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onError(exception: ImageCaptureException) {
                        file.delete()
                        if (activeSession !== session) return
                        capturing = false
                        error = "Não foi possível tirar a foto. Tente novamente."
                    }

                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        if (activeSession !== session) { file.delete(); return }
                        capturing = false
                        reading = true
                        scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            try {
                                val input = withContext(Dispatchers.IO) {
                                    InputImage.fromFilePath(context, Uri.fromFile(file))
                                }
                                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                                val parsed = try { PunchReceiptReader.parse(recognizer.process(input).await().text) }
                                    finally { recognizer.close() }
                                if (activeSession === session) {
                                    if (parsed != null) latestReceipt(parsed)
                                    else error = "Não consegui confirmar a data e a hora. Aproxime o papel, mantenha-o inteiro no quadro e tire outra foto."
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                if (activeSession === session) error = "Não foi possível ler a foto. Tente novamente."
                            } finally {
                                file.delete()
                                if (activeSession === session) reading = false
                            }
                        }
                    }
                })
        } catch (_: Exception) {
            pending?.delete()
            capturing = false
            error = "Não foi possível tirar a foto. Tente novamente."
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(topBar = {
            TopAppBar(title = { Text("Comprovante de ponto") }, navigationIcon = {
                TextButton(onClick = onDismiss) { Text("Fechar") }
            })
        }) { padding ->
            Column(Modifier.padding(padding).fillMaxSize().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Enquadre um comprovante inteiro, de frente e sem reflexo.")
                AndroidView(factory = { previewView }, modifier = Modifier.weight(1f).fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                val boundCamera = camera
                if (boundCamera != null && boundCamera.cameraInfo.hasFlashUnit()) {
                    OutlinedButton(onClick = { boundCamera.cameraControl.enableTorch(!torch) },
                        modifier = Modifier.fillMaxWidth(), enabled = streaming && !capturing && !reading) {
                        Text(if (torch) "Apagar lanterna" else "Acender lanterna")
                    }
                }
                Button(onClick = {
                    if (bindingFailed) { bindingFailed = false; error = null; attempt++ }
                    else takePhoto()
                }, modifier = Modifier.fillMaxWidth(),
                    enabled = bindingFailed || (streaming && capture != null && !capturing && !reading)) {
                    Text(when {
                        bindingFailed -> "Tentar abrir a câmera"
                        capturing -> "Capturando…"
                        reading -> "Lendo comprovante…"
                        !streaming -> "Abrindo câmera…"
                        else -> "Tirar foto"
                    })
                }
            }
        }
    }
}
