package com.utilityapps.pdfx.ui.annotate

import com.utilityapps.pdfx.ui.components.GradientButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items

import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.engine.edit.FormEngine
import com.utilityapps.pdfx.files.newOutDir
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** I1 + I2: a generated list of the PDF's form fields; saves a filled copy, optionally flattened. */
@Composable
fun FormScreen(input: File, onDone: (File) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var fields by remember { mutableStateOf<List<FormEngine.Field>?>(null) }
    val values = remember { mutableStateMapOf<String, String>() }
    var flatten by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var warn by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(input) {
        try {
            val f = withContext(Dispatchers.IO) { FormEngine.fields(input) }
            f.forEach { values[it.name] = it.value }
            fields = f
        } catch (e: Exception) { error = editError(e); fields = emptyList() }
    }

    EditScaffold(stringResource(R.string.form_title), onBack) {
        val list = fields
        when {
            list == null -> Text(stringResource(R.string.edit_loading))
            list.isEmpty() -> Text(error ?: stringResource(R.string.form_none))
            else -> LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list, key = { it.name }) { f ->
                    when (f.type) {
                        FormEngine.Type.Text -> OutlinedTextField(values[f.name].orEmpty(), { values[f.name] = it }, label = { Text(f.label) }, modifier = Modifier.fillMaxWidth())
                        FormEngine.Type.Checkbox -> Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(values[f.name] == "true", { values[f.name] = it.toString() }); Text(f.label)
                        }
                        else -> Column2(f.label) {
                            // Radio / dropdown / list: tap a choice. Same single-choice control for all three.
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ChoiceMenu(f.options, values[f.name].orEmpty()) { values[f.name] = it }
                            }
                        }
                    }
                }
            }
        }
        warn?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        error?.takeIf { fields?.isNotEmpty() == true }?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { Switch(flatten, { flatten = it }); Text(stringResource(R.string.form_flatten)) }
        GradientButton(
            onClick = {
                scope.runEdit({ busy = it }, { error = it }) {
                    val out = File(ctx.newOutDir(), input.nameWithoutExtension + "_filled.pdf")
                    val failed = FormEngine.fill(input, out, values.toMap(), flatten)
                    warn = if (failed.isEmpty()) null else ctx.getString(R.string.form_failed, failed.joinToString())
                    withContext(Dispatchers.Main) { onDone(out) }
                }
            },
            enabled = !busy && !fields.isNullOrEmpty(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text(stringResource(if (busy) R.string.edit_working else R.string.edit_save)) }
    }
}

@Composable
private fun Column2(label: String, content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.Column { Text(label, style = MaterialTheme.typography.labelLarge); content() }
}

@Composable
private fun ChoiceMenu(options: List<String>, selected: String, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text(selected.ifBlank { stringResource(R.string.form_choose) }) }
    DropdownMenu(open, { open = false }) { options.forEach { o -> DropdownMenuItem({ Text(o) }, { onPick(o); open = false }) } }
}
