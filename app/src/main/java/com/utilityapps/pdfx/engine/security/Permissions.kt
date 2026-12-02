package com.utilityapps.pdfx.engine.security

import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.utilityapps.pdfx.engine.organize.openPdf
import java.io.File

/** Anyone can open the file (empty user password); the owner password is needed to lift the restrictions. AES-256. */
fun setPermissions(input: File, output: File, ownerPassword: String, allowPrint: Boolean, allowCopy: Boolean, allowEdit: Boolean, openPassword: String = "") {
    require(ownerPassword.isNotBlank()) { "Enter an owner password." }
    val ap = AccessPermission().apply {
        setCanPrint(allowPrint)
        setCanPrintDegraded(allowPrint)
        setCanExtractContent(allowCopy)
        setCanExtractForAccessibility(true)
        setCanModify(allowEdit)
        setCanModifyAnnotations(allowEdit)
        setCanFillInForm(allowEdit)
        setCanAssembleDocument(allowEdit)
    }
    openPdf(input, openPassword).use { doc ->
        doc.protect(StandardProtectionPolicy(ownerPassword, "", ap).apply { encryptionKeyLength = 256 })
        doc.save(output)
    }
}
