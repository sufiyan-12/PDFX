package com.utilityapps.pdfx.ui.organize

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.engine.organize.SplitKind
import com.utilityapps.pdfx.engine.organize.SplitOptions
import com.utilityapps.pdfx.engine.security.SanitizeOptions

/** Insert: [atPage] is 1-based ("before this page"); the shell decides whether the content is blank or a picked PDF. */
data class InsertOptions(val atPage: Int = 1)
data class DuplicateOptions(val page: Int = 1, val copies: Int = 1)
data class NUpOptions(val perSheet: Int = 4)
data class PermissionsOptions(val ownerPassword: String = "", val allowPrint: Boolean = true, val allowCopy: Boolean = false, val allowEdit: Boolean = false)

@Composable
fun SplitOptionsUi(o: SplitOptions, onChange: (SplitOptions) -> Unit) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
    RadioRow(stringResource(R.string.org_split_every_n), o.kind == SplitKind.EVERY_N) { onChange(o.copy(kind = SplitKind.EVERY_N)) }
    RadioRow(stringResource(R.string.org_split_odd_even), o.kind == SplitKind.ODD_EVEN) { onChange(o.copy(kind = SplitKind.ODD_EVEN)) }
    RadioRow(stringResource(R.string.org_split_size), o.kind == SplitKind.BY_SIZE) { onChange(o.copy(kind = SplitKind.BY_SIZE)) }
    RadioRow(stringResource(R.string.org_split_bookmarks), o.kind == SplitKind.BY_BOOKMARKS) { onChange(o.copy(kind = SplitKind.BY_BOOKMARKS)) }
    when (o.kind) {
        SplitKind.EVERY_N -> NumberField(stringResource(R.string.org_pages_per_file), o.n) { onChange(o.copy(n = it)) }
        SplitKind.BY_SIZE -> NumberField(stringResource(R.string.org_max_mb), o.maxMb) { onChange(o.copy(maxMb = it)) }
        else -> {}
    }
}

@Composable
fun InsertOptionsUi(o: InsertOptions, onChange: (InsertOptions) -> Unit) =
    NumberField(stringResource(R.string.org_insert_before), o.atPage) { onChange(o.copy(atPage = it)) }

@Composable
fun DuplicateOptionsUi(o: DuplicateOptions, onChange: (DuplicateOptions) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    NumberField(stringResource(R.string.org_page_number), o.page) { onChange(o.copy(page = it)) }
    NumberField(stringResource(R.string.org_copies), o.copies) { onChange(o.copy(copies = it)) }
}

@Composable
fun NUpOptionsUi(o: NUpOptions, onChange: (NUpOptions) -> Unit) = Column(Modifier.fillMaxWidth()) {
    listOf(2, 4, 6, 9).forEach { n ->
        RadioRow(stringResource(R.string.org_nup_per_sheet, n), o.perSheet == n) { onChange(o.copy(perSheet = n)) }
    }
}

@Composable
fun SanitizeOptionsUi(o: SanitizeOptions, onChange: (SanitizeOptions) -> Unit) = Column(Modifier.fillMaxWidth()) {
    SwitchRow(stringResource(R.string.org_san_js), o.javaScript) { onChange(o.copy(javaScript = it)) }
    SwitchRow(stringResource(R.string.org_san_attachments), o.attachments) { onChange(o.copy(attachments = it)) }
    SwitchRow(stringResource(R.string.org_san_links), o.links) { onChange(o.copy(links = it)) }
    SwitchRow(stringResource(R.string.org_san_annots), o.annotations) { onChange(o.copy(annotations = it)) }
    SwitchRow(stringResource(R.string.org_san_fields), o.formFields) { onChange(o.copy(formFields = it)) }
}

@Composable
fun PermissionsOptionsUi(o: PermissionsOptions, onChange: (PermissionsOptions) -> Unit) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
    OutlinedTextField(
        value = o.ownerPassword, onValueChange = { onChange(o.copy(ownerPassword = it)) },
        label = { Text(stringResource(R.string.org_owner_password)) },
        supportingText = { Text(stringResource(R.string.org_owner_hint)) },
        singleLine = true, visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth(),
    )
    SwitchRow(stringResource(R.string.org_allow_print), o.allowPrint) { onChange(o.copy(allowPrint = it)) }
    SwitchRow(stringResource(R.string.org_allow_copy), o.allowCopy) { onChange(o.copy(allowCopy = it)) }
    SwitchRow(stringResource(R.string.org_allow_edit), o.allowEdit) { onChange(o.copy(allowEdit = it)) }
}

@Composable
private fun RadioRow(label: String, selected: Boolean, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected, role = Role.RadioButton, onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, null)
        Text(label, Modifier.padding(start = 12.dp))
    }

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Switch, onValueChange = onChange), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked, null)
    }

@Composable
private fun NumberField(label: String, value: Int, onChange: (Int) -> Unit) = OutlinedTextField(
    value = if (value == 0) "" else value.toString(),
    onValueChange = { onChange(it.filter(Char::isDigit).take(4).toIntOrNull() ?: 0) },
    label = { Text(label) }, singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
)
