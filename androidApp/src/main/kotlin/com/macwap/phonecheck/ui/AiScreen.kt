package com.macwap.phonecheck.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.macwap.phonecheck.ai.AiClient
import com.macwap.phonecheck.ai.Prompts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Chat lines shown on screen. Kept for the process so the answer survives going back and forth. */
private object AiChat {
  val lines = mutableStateListOf<AiClient.Msg>()
}

@Composable
fun AiScreen(back: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var settings by remember { mutableStateOf(AiClient.load(context)) }
  var showSettings by remember { mutableStateOf(!settings.ready) }
  var busy by remember { mutableStateOf(false) }
  var error by remember { mutableStateOf<String?>(null) }
  var question by remember { mutableStateOf("") }
  val list = rememberLazyListState()

  fun ask(label: String, prompt: String, image: ByteArray? = null) {
    if (busy) return
    if (!settings.ready) { showSettings = true; error = "Add your API key first."; return }
    error = null
    busy = true
    // The test results go in the first message every time, so the answer always uses the latest results.
    val history = AiChat.lines.filter { it.imageJpeg == null }.takeLast(6)
    AiChat.lines += AiClient.Msg("user", label, image)
    scope.launch {
      runCatching {
        withContext(Dispatchers.IO) {
          AiClient.chat(settings, buildList {
            add(AiClient.Msg("system", Prompts.SYSTEM))
            add(AiClient.Msg("user", "Test results:\n" + Prompts.context(context)))
            addAll(history)
            add(AiClient.Msg("user", prompt, image))
          })
        }
      }.onSuccess { AiChat.lines += AiClient.Msg("assistant", it) }
        .onFailure { error = it.message ?: "AI request failed." }
      busy = false
    }
  }

  val photoFile = remember { File(context.cacheDir, "share/ai_photo.jpg").also { it.parentFile?.mkdirs() } }
  val photoUri: Uri = remember { FileProvider.getUriForFile(context, context.packageName + ".files", photoFile) }
  val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
    if (ok) scope.launch {
      val jpeg = withContext(Dispatchers.Default) { AiClient.photoJpeg(context, photoUri) }
      if (jpeg == null) error = "Could not read the photo." else ask("Check this photo for damage", Prompts.PHOTO, jpeg)
    }
  }

  val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) scope.launch {
      val jpeg = withContext(Dispatchers.Default) { AiClient.photoJpeg(context, uri) }
      if (jpeg == null) error = "Could not read the photo." else ask("Check this photo for damage", Prompts.PHOTO, jpeg)
    }
  }

  LaunchedEffect(AiChat.lines.size) { if (AiChat.lines.isNotEmpty()) list.animateScrollToItem(AiChat.lines.size + 1) }

  LazyColumn(Modifier.fillMaxSize().systemBarsPadding().imePadding(), state = list) {
    item { ScreenTitle("AI helper", "Explains the result in plain words", back) }

    item {
      Card {
        if (showSettings) {
          Text("AI settings", style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
          OutlinedTextField(settings.key, { settings = settings.copy(key = it) }, label = { Text("API key") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
          OutlinedTextField(settings.model, { settings = settings.copy(model = it) }, label = { Text("Model") }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
          OutlinedTextField(settings.baseUrl, { settings = settings.copy(baseUrl = it) }, label = { Text("API address (OpenAI compatible)") },
            singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
          Note("The key stays only on this phone and goes only to the API address above. Photos and results are sent there when you use AI.")
          ButtonRow {
            MainButton("Save", Modifier.weight(1f), enabled = settings.ready) {
              AiClient.save(context, settings); settings = AiClient.load(context); showSettings = false; error = null
            }
            SoftButton("Reset address", Modifier.weight(1f)) {
              settings = settings.copy(baseUrl = AiClient.DEFAULT_URL, model = AiClient.DEFAULT_MODEL)
            }
          }
        } else {
          MainButton("Explain the result", busy = busy) { ask("Explain the result", Prompts.EXPLAIN) }
          Spacer(Modifier.height(8.dp))
          SoftButton("Price estimate (OMR)", Modifier.fillMaxWidth(), enabled = !busy) { ask("Price estimate (OMR)", Prompts.PRICE) }
          Text("Photo check", style = androidx.compose.material3.MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
          ButtonRow {
            SoftButton("Pick photo", Modifier.weight(1f), enabled = !busy) { gallery.launch("image/*") }
            SoftButton("Camera", Modifier.weight(1f), enabled = !busy) { camera.launch(photoUri) }
          }
          Note("Take a clear photo of this phone's screen, back or frame with another phone, send it here and pick it. Or use the camera with a mirror.")
          SoftButton("AI settings", Modifier.padding(top = 8.dp), enabled = !busy) { showSettings = true }
        }
        error?.let { Text(it, color = Palette.Red, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp)) }
      }
    }

    itemsIndexed(AiChat.lines) { _, m -> Bubble(m) }
    if (busy) item { Text("Thinking…", color = Palette.Sub, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) }

    item {
      Card {
        OutlinedTextField(question, { question = it }, label = { Text("Ask about this phone") },
          modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        ButtonRow {
          MainButton("Ask", Modifier.weight(1f), enabled = question.isNotBlank() && !busy) {
            val q = question.trim(); question = ""; ask(q, q)
          }
          SoftButton("Clear chat", Modifier.weight(1f), enabled = !busy && AiChat.lines.isNotEmpty()) { AiChat.lines.clear() }
        }
      }
    }
    item { Spacer(Modifier.height(24.dp)) }
  }
}

@Composable
private fun Bubble(m: AiClient.Msg) {
  val mine = m.role == "user"
  Column(
    Modifier.fillMaxWidth().padding(start = if (mine) 56.dp else 16.dp, end = if (mine) 16.dp else 56.dp, top = 4.dp, bottom = 4.dp)
      .clip(RoundedCornerShape(18.dp)).background(if (mine) Palette.Blue else Palette.Card).padding(12.dp),
  ) {
    Text(if (m.imageJpeg != null) "[Photo] ${m.text}" else m.text, fontSize = 15.sp)
  }
}
