/*
 * Copyright (C) 2026
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * Read-only Pleco Stroke Order module diagnostics.
 * This patch reports the embedded module files and their metadata.
 * It does not modify purchase state, feature flags, DEX, or native libraries.
 */
package app.morphe.patches.pleco.misc.addons

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceFile
import app.morphe.patches.shared.compat.AppCompatibilities
import java.security.MessageDigest

private const val STROKE_MODULE = "assets/modules/10007801"
private const val STROKE_MANIFEST = "$STROKE_MODULE/manifest.xml"
private const val STROKE_DATABASE = "$STROKE_MODULE/p2cdl.pdb"

private fun ByteArray.sha256(): String =
    MessageDigest.getInstance("SHA-256")
        .digest(this)
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

@Suppress("unused")
val strokeOrderModuleDiagnosticsPatch = patch(
    name = "Pleco — Stroke Order module diagnostics",
    description = "Inspects the bundled Stroke Order manifest and database without changing the APK.",
) {
    compatibleWith(AppCompatibilities.PLECO)

    execute {
        val manifest = resourceFile(STROKE_MANIFEST, false)
        val database = resourceFile(STROKE_DATABASE, false)

        val report = buildString {
            appendLine("PLECO STROKE ORDER MODULE DIAGNOSTICS")
            appendLine("Read-only inspection; no entitlement or feature state was changed.")
            appendLine()
            appendLine("Manifest path: $STROKE_MANIFEST")
            appendLine("Manifest exists: ${manifest.exists()}")
            if (manifest.exists()) {
                appendLine("Manifest bytes: ${manifest.length()}")
                appendLine("--- manifest content (first 4 KB) ---")
                appendLine(manifest.readText().take(4096))
            }
            appendLine()
            appendLine("Database path: $STROKE_DATABASE")
            appendLine("Database exists: ${database.exists()}")
            if (database.exists()) {
                val bytes = database.readBytes()
                appendLine("Database bytes: ${bytes.size}")
                appendLine("Database SHA-256: ${bytes.sha256()}")
                appendLine("Database first 32 bytes: " +
                    bytes.take(32).joinToString(" ") { "%02x".format(it.toInt() and 0xff) })
            }
            appendLine()
            appendLine("Interpretation:")
            appendLine("- A present manifest/database confirms the payload is packaged in the APK.")
            appendLine("- The hash identifies the database payload; it does not count or validate its character records.")
            appendLine("- This report alone cannot establish why Pleco displays only the demo character set.")
        }

        // Intentional diagnostic stop: copy the report from the patch error output.
        throw PatchException(report)
    }
}
