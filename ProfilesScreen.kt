package com.titan.tunnel.ui.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.titan.tunnel.R
import com.titan.tunnel.core.model.ConfigLocks
import com.titan.tunnel.core.model.Profile
import com.titan.tunnel.ui.MainViewModel
import com.titan.tunnel.ui.UiState
import com.titan.tunnel.ui.components.TitanCard
import com.titan.tunnel.ui.theme.LocalTitanColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfilesScreen(ui: UiState, vm: MainViewModel) {
    val c = LocalTitanColors.current
    val ctx = LocalContext.current

    var exporting by remember { mutableStateOf<Profile?>(null) }
    var exportOptions by remember { mutableStateOf<ExportOptions?>(null) }

    val qrLauncher = rememberLauncherForActivityResult(ScanContract()) { r ->
        r.contents?.let { vm.importFromText(it) }
    }
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.askImportTitan(it) }
    }
    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val p = exporting
        val o = exportOptions
        if (uri != null && p != null && o != null) vm.exportTitan(p, o.passphrase, o.days, o.locks, uri)
        exporting = null; exportOptions = null
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(stringResource(R.string.tab_profiles), color = c.text, fontSize = 20.sp)
        Spacer(Modifier.padding(4.dp))

        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val text = cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                vm.importFromText(text)
            }) { Icon(Icons.Rounded.ContentPaste, null); Spacer(Modifier.padding(2.dp)); Text(stringResource(R.string.import_clipboard)) }
            FilledTonalButton(onClick = {
                qrLauncher.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                    .setBeepEnabled(false).setOrientationLocked(false))
            }) { Icon(Icons.Rounded.QrCodeScanner, null); Spacer(Modifier.padding(2.dp)); Text(stringResource(R.string.import_qr)) }
            FilledTonalButton(onClick = { openLauncher.launch(arrayOf("*/*")) }) {
                Icon(Icons.Rounded.FileDownload, null); Spacer(Modifier.padding(2.dp)); Text(stringResource(R.string.import_file))
            }
        }
        Spacer(Modifier.padding(6.dp))

        if (ui.profiles.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.profiles_empty), color = c.textMuted)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(ui.profiles, key = { it.id }) { p ->
                    ProfileRow(
                        p, selected = p.id == ui.activeProfile?.id, ping = ui.pings[p.id],
                        pinged = ui.pings.containsKey(p.id),
                        onSelect = { vm.selectProfile(p.id) }, onPing = { vm.ping(p) },
                        onExport = { exporting = p }, onDelete = { vm.deleteProfile(p.id) }
                    )
                }
            }
        }
    }

    // Export : options puis sélecteur de fichier
    exporting?.let { profile ->
        if (exportOptions == null) ExportDialog(
            onDismiss = { exporting = null },
            onConfirm = { o ->
                exportOptions = o
                saveLauncher.launch(profile.name.replace(Regex("[^\\p{L}\\p{N} ._-]"), "") + ".titan")
            }
        )
    }

    // Import : phrase secrète
    ui.pendingImportUri?.let {
        PassphraseDialog(onDismiss = { vm.cancelImportTitan() }, onConfirm = { vm.importTitan(it) })
    }
}

@Composable
private fun ProfileRow(
    p: Profile, selected: Boolean, ping: Long?, pinged: Boolean,
    onSelect: () -> Unit, onPing: () -> Unit, onExport: () -> Unit, onDelete: () -> Unit
) {
    val c = LocalTitanColors.current
    TitanCard(Modifier.clickable { onSelect() }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected, onSelect)
            Column(Modifier.weight(1f)) {
                Text(p.name, color = c.text, fontWeight = FontWeight.SemiBold)
                Text("${p.protocol.label} · ${p.server}:${p.port}", color = c.textMuted, fontSize = 12.sp)
                if (pinged) {
                    Text(
                        if (ping != null) "$ping ms" else stringResource(R.string.ping_fail),
                        color = if (ping != null) c.success else c.danger, fontSize = 12.sp
                    )
                }
            }
            IconButton(onPing) { Icon(Icons.Rounded.Speed, stringResource(R.string.ping), tint = c.accent) }
            if (!p.imported || p.locks == ConfigLocks()) {
                IconButton(onExport) { Icon(Icons.Rounded.FileUpload, stringResource(R.string.export), tint = c.accentAlt) }
            }
            IconButton(onDelete) { Icon(Icons.Rounded.Delete, stringResource(R.string.delete), tint = c.danger) }
        }
    }
}

data class ExportOptions(val passphrase: String, val days: Int?, val locks: ConfigLocks)

@Composable
private fun ExportDialog(onDismiss: () -> Unit, onConfirm: (ExportOptions) -> Unit) {
    var pass by remember { mutableStateOf("") }
    var days by remember { mutableStateOf("") }
    var lockPayload by remember { mutableStateOf(false) }
    var lockSni by remember { mutableStateOf(false) }
    var lockServer by remember { mutableStateOf(false) }
    var mobileOnly by remember { mutableStateOf(false) }
    var antiRoot by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.export_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    pass, { pass = it }, label = { Text(stringResource(R.string.passphrase)) },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    days, { days = it.filter(Char::isDigit) }, label = { Text(stringResource(R.string.validity_days)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                CheckRow(stringResource(R.string.lock_payload), lockPayload) { lockPayload = it }
                CheckRow(stringResource(R.string.lock_sni), lockSni) { lockSni = it }
                CheckRow(stringResource(R.string.lock_server), lockServer) { lockServer = it }
                CheckRow(stringResource(R.string.lock_mobile_only), mobileOnly) { mobileOnly = it }
                CheckRow(stringResource(R.string.lock_anti_root), antiRoot) { antiRoot = it }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onConfirm(
                    ExportOptions(pass, days.toIntOrNull()?.takeIf { it > 0 },
                        ConfigLocks(lockPayload, lockSni, lockServer, mobileOnly, antiRoot))
                )
            }) { Text(stringResource(R.string.confirm)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun PassphraseDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var pass by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.import_title)) },
        text = {
            OutlinedTextField(
                pass, { pass = it }, label = { Text(stringResource(R.string.passphrase)) },
                singleLine = true, visualTransformation = PasswordVisualTransformation()
            )
        },
        confirmButton = { TextButton({ onConfirm(pass) }) { Text(stringResource(R.string.confirm)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked, onChange)
        Text(label)
    }
}
