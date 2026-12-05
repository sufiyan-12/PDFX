package com.utilityapps.pdfx.engine.security

import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationFileAttachment
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import com.utilityapps.pdfx.engine.organize.openPdf
import java.io.File

/** [formFields] flattens fields into plain page content (look kept, not editable). [annotations] covers notes/markup, not links or fields. */
data class SanitizeOptions(
    val javaScript: Boolean = true,
    val attachments: Boolean = true,
    val links: Boolean = false,
    val annotations: Boolean = false,
    val formFields: Boolean = false,
    val metadata: Boolean = true,
)

fun sanitize(input: File, output: File, o: SanitizeOptions) {
    openPdf(input).use { doc ->
        val cat = doc.documentCatalog
        if (o.javaScript) {
            cat.names?.cosObject?.removeItem(COSName.JAVA_SCRIPT)
            if (cat.cosObject.getDictionaryObject(COSName.OPEN_ACTION) is COSDictionary) cat.cosObject.removeItem(COSName.OPEN_ACTION)
            cat.cosObject.removeItem(COSName.AA)
            cat.acroForm?.fieldTree?.forEach { it.cosObject.removeItem(COSName.AA) }
        }
        if (o.attachments) cat.names?.cosObject?.removeItem(COSName.EMBEDDED_FILES)
        if (o.metadata) { doc.documentInformation = com.tom_roush.pdfbox.pdmodel.PDDocumentInformation(); cat.metadata = null }
        if (o.formFields) cat.acroForm?.let { it.flatten(); cat.acroForm = null }
        for (p in doc.pages) {
            if (o.javaScript) p.cosObject.removeItem(COSName.AA)
            val keep = p.annotations.filter { a ->
                when (a) {
                    is PDAnnotationLink -> !o.links
                    is PDAnnotationFileAttachment -> !o.attachments
                    is PDAnnotationWidget -> true
                    else -> !o.annotations
                }
            }
            if (o.javaScript) keep.forEach {
                it.cosObject.removeItem(COSName.AA)
                val act = it.cosObject.getDictionaryObject(COSName.A) as? COSDictionary
                if (act?.getNameAsString(COSName.S) == "JavaScript") it.cosObject.removeItem(COSName.A)
            }
            p.annotations = keep
        }
        doc.save(output)
    }
}
