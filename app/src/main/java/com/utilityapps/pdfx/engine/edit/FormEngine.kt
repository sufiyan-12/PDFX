package com.utilityapps.pdfx.engine.edit

import com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDChoice
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDComboBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDListBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDRadioButton
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import java.io.File

/** I1 fill AcroForm fields, I2 flatten. */
object FormEngine {
    enum class Type { Text, Checkbox, Radio, Dropdown, List }

    /** [value] is the current value ("true"/"false" for checkboxes); [options] is empty except for Radio/Dropdown/List. */
    data class Field(val name: String, val type: Type, val value: String, val options: List<String>)

    fun fields(input: File): List<Field> = loadDoc(input).use { doc ->
        val form = doc.documentCatalog.acroForm ?: return emptyList()
        form.fieldTree.mapNotNull { f ->
            when (f) {
                is PDCheckBox -> Field(f.fullyQualifiedName, Type.Checkbox, f.isChecked.toString(), emptyList())
                is PDRadioButton -> Field(f.fullyQualifiedName, Type.Radio, f.value ?: "", f.onValues.toList())
                is PDComboBox -> Field(f.fullyQualifiedName, Type.Dropdown, f.value.firstOrNull() ?: "", f.options)
                is PDListBox -> Field(f.fullyQualifiedName, Type.List, f.value.firstOrNull() ?: "", f.options)
                is PDTextField -> Field(f.fullyQualifiedName, Type.Text, f.value ?: "", emptyList())
                else -> null // buttons and signature fields are not fillable here
            }
        }
    }

    /**
     * Writes [values] (field name -> value) and optionally flattens. Returns names of fields that could not take their value
     * (e.g. characters the form font cannot show, such as Devanagari in a text field).
     */
    fun fill(input: File, output: File, values: Map<String, String>, flatten: Boolean): List<String> = loadDoc(input).use { doc ->
        val form = requireNotNull(doc.documentCatalog.acroForm) { "This PDF has no fillable form." }
        val failed = mutableListOf<String>()
        for ((name, v) in values) {
            val f = form.getField(name) ?: continue
            try {
                when (f) {
                    is PDCheckBox -> if (v == "true") f.check() else f.unCheck()
                    is PDChoice -> f.setValue(v)
                    else -> f.setValue(v)
                }
            } catch (e: Exception) { failed += name }
        }
        if (flatten) form.flatten() else form.setNeedAppearances(true)
        doc.save(output)
        failed
    }

    /** I2 on an existing form: bakes the current values into the page and removes the fields. */
    fun flatten(input: File, output: File) {
        loadDoc(input).use { doc ->
            val form = requireNotNull(doc.documentCatalog.acroForm) { "This PDF has no fillable form." }
            form.flatten()
            doc.save(output)
        }
    }
}
