package com.macwap.phonecheck.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.macwap.phonecheck.check.Attestation
import com.macwap.phonecheck.check.CheckId
import com.macwap.phonecheck.check.DeviceInfo
import com.macwap.phonecheck.check.Imei
import com.macwap.phonecheck.check.Session
import com.macwap.phonecheck.check.SettingsCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun IdentityScreen(back: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var busy by remember { mutableStateOf(false) }
  var imei1 by remember { mutableStateOf(Session.imei) }
  var imei2 by remember { mutableStateOf("") }

  fun runIdentity() {
    busy = true
    scope.launch {
      val db = AppState.db(context)
      val r = withContext(Dispatchers.IO) { Attestation.run(context, isOnline(context)) }
      AppState.attestation = r
      Session.put(Attestation.verdict(r))
      withContext(Dispatchers.Default) {
        Session.put(DeviceInfo.softwareCheck(context))
        Session.put(DeviceInfo.hardwareCheck(context, db.forThisPhone(), r.model))
        Session.put(SettingsCheck.check(context))
      }
      busy = false
    }
  }

  LaunchedEffect(Unit) { if (Session.results[CheckId.IDENTITY] == null) runIdentity() }

  LazyColumn(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
    item { ScreenTitle("Identity", "Is this a genuine, unmodified phone?", back) }
    item {
      Card {
        ResultRow(CheckId.IDENTITY)
        ResultRow(CheckId.SOFTWARE)
        ResultRow(CheckId.HARDWARE)
        ResultRow(CheckId.SETTINGS)
        Spacer(Modifier.height(6.dp))
        MainButton(if (busy) "Checking…" else "Check again", busy = busy) { runIdentity() }
        Note("The phone's secure chip signs its own state with a key Google certified. A fake phone or a modified ROM can't forge that. Internet lets the app also check Google's list of leaked keys.")
      }
    }
    item { SectionLabel("IMEI") }
    item {
      Card {
        Text("Android doesn't let apps read the IMEI. Dial *#06#, then type the number here.", style = androidx.compose.material3.MaterialTheme.typography.bodyMedium)
        ButtonRow {
          SoftButton("Open *#06#", Modifier.weight(1f)) {
            runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode("*#06#")))) }
          }
        }
        OutlinedTextField(
          value = imei1, onValueChange = { imei1 = it.filter(Char::isDigit).take(15) },
          label = { Text("IMEI 1") }, singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        )
        OutlinedTextField(
          value = imei2, onValueChange = { imei2 = it.filter(Char::isDigit).take(15) },
          label = { Text("IMEI 2 (dual SIM, optional)") }, singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        )
        Spacer(Modifier.height(10.dp))
        MainButton("Check IMEI", enabled = imei1.isNotEmpty()) {
          Session.imei = imei1
          Session.put(Imei.check(imei1, imei2, AppState.db(context)))
        }
        ResultRow(CheckId.IMEI)
      }
    }
    item { Spacer(Modifier.height(24.dp)) }
  }
}
