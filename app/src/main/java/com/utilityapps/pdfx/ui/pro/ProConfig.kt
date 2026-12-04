package com.utilityapps.pdfx.ui.pro

/** Everything the user must fill in or tune for Pro lives here. */
object ProConfig {
    // Play Console: one subscription with two base plans, plus one in-app (non-consumable) product.
    const val SUB_PRODUCT_ID = "pdfx_pro"               // TODO create in Play Console (Subscriptions)
    const val BASE_PLAN_MONTHLY = "monthly"             // TODO base plan id
    const val BASE_PLAN_YEARLY = "yearly"               // TODO base plan id
    const val LIFETIME_PRODUCT_ID = "pdfx_pro_lifetime" // TODO create in Play Console (In-app products)

    /** SHA-256 of the reviewer access code (hidden unlock: Settings > About, tap the version 7 times). The code itself lives outside the repo. */
    const val REVIEW_CODE_SHA256 = "421583e0f04c656292a0d14848588289bcbf884568a74602065608d44ee96914"

    /** Tools that need Pro (Tool enum names). Everything else is free. */
    val PRO_TOOLS = setOf("Redact", "ReplaceText", "Sanitize", "Permissions", "Stamp")

    /** Free users may add this many files to one merge / images-to-PDF / image-tool batch. */
    const val FREE_BATCH_LIMIT = 10

    /** A watched rewarded ad unlocks that one Pro feature for this long. */
    const val REWARD_PASS_MS = 5 * 60_000L

    /** Searchable (OCR text layer) PDF output is Pro. */
    const val SEARCHABLE_PDF_PRO = true

    /** For the cloud-drive code: cloud sync/backup is Pro when true (read ProStore.isPro). */
    const val CLOUD_SYNC_PRO = true
}
