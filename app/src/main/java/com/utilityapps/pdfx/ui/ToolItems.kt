package com.utilityapps.pdfx.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector
import com.utilityapps.pdfx.ui.home.DEFAULT_TOOL_CATEGORIES
import com.utilityapps.pdfx.ui.home.ToolCategory
import com.utilityapps.pdfx.ui.home.ToolItem

private val NEW_CATEGORIES = mapOf(
    "SplitModes" to ToolCategory.ORGANIZE, "InsertPages" to ToolCategory.ORGANIZE, "DuplicatePage" to ToolCategory.ORGANIZE, "NUp" to ToolCategory.ORGANIZE,
    "Sanitize" to ToolCategory.SECURITY, "Permissions" to ToolCategory.SECURITY, "Redact" to ToolCategory.SECURITY,
    "TextToPdf" to ToolCategory.CONVERT_TO, "PdfToLongImage" to ToolCategory.CONVERT_FROM,
    "CompressImage" to ToolCategory.IMAGE, "ResizeImage" to ToolCategory.IMAGE, "RotateCropImage" to ToolCategory.IMAGE,
    "Annotate" to ToolCategory.EDIT, "AddImage" to ToolCategory.EDIT, "Shapes" to ToolCategory.EDIT, "Stamp" to ToolCategory.EDIT,
    "ReplaceText" to ToolCategory.EDIT, "FlattenAnnots" to ToolCategory.EDIT, "FillForm" to ToolCategory.SIGN_FORMS,
)

private val TOOL_ICONS: Map<String, ImageVector> = mapOf(
    "Merge" to Icons.Default.MergeType, "Split" to Icons.Default.CallSplit, "Organize" to Icons.Default.GridView,
    "Compress" to Icons.Default.Compress, "ImagesToPdf" to Icons.Default.PhotoLibrary, "PdfToImages" to Icons.Default.Image,
    "Scan" to Icons.Default.DocumentScanner, "Camera" to Icons.Default.PhotoCamera, "ExtractText" to Icons.Default.TextSnippet,
    "QrScan" to Icons.Default.QrCodeScanner, "Watermark" to Icons.Default.WaterDrop, "PageNumbers" to Icons.Default.Tag,
    "RotateAll" to Icons.Default.RotateRight, "RemovePages" to Icons.Default.Delete, "ExtractPages" to Icons.Default.FileCopy,
    "Reverse" to Icons.Default.SwapVert, "ResizePages" to Icons.Default.AspectRatio, "Repair" to Icons.Default.Build,
    "Grayscale" to Icons.Default.InvertColors, "Flatten" to Icons.Default.Layers, "Metadata" to Icons.Default.Info,
    "PdfToText" to Icons.Default.Notes, "ExtractImages" to Icons.Default.Collections, "AddText" to Icons.Default.TextFields,
    "ConvertImage" to Icons.Default.Transform, "Crop" to Icons.Default.Crop, "Sign" to Icons.Default.Draw,
    "Lock" to Icons.Default.Lock, "Unlock" to Icons.Default.LockOpen, "SplitModes" to Icons.Default.ContentCut,
    "InsertPages" to Icons.Default.NoteAdd, "DuplicatePage" to Icons.Default.ContentCopy, "NUp" to Icons.Default.ViewModule,
    "Sanitize" to Icons.Default.CleaningServices, "Permissions" to Icons.Default.AdminPanelSettings, "TextToPdf" to Icons.Default.Description,
    "CompressImage" to Icons.Default.PhotoSizeSelectLarge, "ResizeImage" to Icons.Default.PhotoSizeSelectLarge, "RotateCropImage" to Icons.Default.Flip,
    "PdfToLongImage" to Icons.Default.ViewDay, "Annotate" to Icons.Default.Highlight, "AddImage" to Icons.Default.AddPhotoAlternate,
    "Shapes" to Icons.Default.Category, "Stamp" to Icons.Default.Approval, "ReplaceText" to Icons.Default.FindReplace,
    "FillForm" to Icons.Default.EditNote, "FlattenAnnots" to Icons.Default.Layers, "Redact" to Icons.Default.HideSource,
)

fun defaultToolItem(name: String, label: String): ToolItem {
    val cat = DEFAULT_TOOL_CATEGORIES[name] ?: NEW_CATEGORIES[name] ?: ToolCategory.EDIT
    return ToolItem(name, label, cat, TOOL_ICONS[name] ?: Icons.Default.Description)
}
