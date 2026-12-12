/*
 * Pleco Stroke Order diagnostic / compatibility patch.
 *
 * This patch is read-only with respect to the APK: it does not modify DEX,
 * native libraries, module data, or purchase/entitlement state.
 *
 * It reports:
 *  - Presence of the embedded Stroke Order module manifest and database.
 *  - Manifest identifiers and advertised coverage.
 *  - Database size, header, and SHA-256.
 *  - Presence of Pleco's native engine for each ABI.
 *  - DEX classes containing the Stroke Order feature/demo/view strings,
 *    including method signatures and selected referenced symbols.
 *
 * It intentionally throws PatchException at the end so Morphe displays the
 * report. Run this patch by itself. It will not produce a patched APK.
 */
package app.template.patches.pleco

import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByStrings
import app.morphe.patcher.patch.listApkEntries
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceFile
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

private const val MODULE_ID = "10007801"
private const val MODULE_PREFIX = "assets/modules/$MODULE_ID/"
private const val MANIFEST_PATH = "${MODULE_PREFIX}manifest.xml"
private const val DATABASE_PATH = "${MODULE_PREFIX}p2cdl.pdb"
private const val ENGINE_LIBRARY_NAME = "libplecoengine.so"

// Hash measured from the APK supplied in this conversation. A different hash
// does not automatically mean corruption; the user may be testing another build.
private const val UPLOADED_APK_DATABASE_SHA256 =
    "bbae12316d17539c399ed0dd33fa0d1e5f3c902028cf3d968583636447260543"

private val PLECO_32101_COMPATIBILITY = Compatibility(
    name = "Pleco Chinese Dictionary",
    packageName = "com.pleco.chinesesystem",
    apkFileType = ApkFileType.APK,
    appIconColor = 0x0077B8,
    targets = listOf(
        AppTarget(version = "3.2.101")
    )
)

private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
    .digest(bytes)
    .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }

private fun printableHeader(bytes: ByteArray, limit: Int = 32): String =
    bytes.take(limit).joinToString("") { byte ->
        val value = byte.toInt() and 0xff
        if (value in 32..126) value.toChar().toString() else "."
    }

private fun classDetails(
    classes: List<com.android.tools.smali.dexlib2.iface.ClassDef>,
    maxClasses: Int = 6,
    maxMethods: Int = 30,
    maxReferencesPerMethod: Int = 12,
): String {
    if (classes.isEmpty()) return "No class contained the requested DEX string."

    return classes.take(maxClasses).joinToString("\n\n") { classDef ->
        val methodLines = classDef.methods.take(maxMethods).map { method ->
            val signature = "${method.name}(${method.parameterTypes.joinToString("")})${method.returnType}"
            val interestingReferences = method.implementation
                ?.instructions
                ?.mapNotNull { instruction ->
                    (instruction as? ReferenceInstruction)?.reference?.toString()
                }
                ?.filter { reference ->
                    reference.contains("plecoengineJNI", ignoreCase = true) ||
                        reference.contains("feature", ignoreCase = true) ||
                        reference.contains("stroke", ignoreCase = true) ||
                        reference.contains("status", ignoreCase = true)
                }
                ?.distinct()
                ?.take(maxReferencesPerMethod)
                .orEmpty()

            if (interestingReferences.isEmpty()) {
                "  $signature"
            } else {
                "  $signature\n    refs: ${interestingReferences.joinToString(" | ")}"
            }
        }

        "Class: ${classDef.type}\n${methodLines.joinToString("\n")}"
    }
}

@Suppress("unused")
val plecoStrokeOrderDiagnosticPatch = patch(
    name = "Pleco — Stroke Order diagnostics",
    description = "Read-only diagnostics for the bundled Stroke Order module and engine references.",
) {
    compatibleWith(PLECO_32101_COMPATIBILITY)

    execute {
        val entries = listApkEntries(MODULE_PREFIX).toSet()
        val manifestEntryPresent = MANIFEST_PATH in entries
        val databaseEntryPresent = DATABASE_PATH in entries

        val manifestFile = if (manifestEntryPresent) {
            resourceFile(MANIFEST_PATH, false).takeIf { it.exists() }
        } else {
            null
        }
        val databaseFile = if (databaseEntryPresent) {
            resourceFile(DATABASE_PATH, false).takeIf { it.exists() }
        } else {
            null
        }

        val manifestText = manifestFile?.readText(StandardCharsets.UTF_8).orEmpty()
        val databaseBytes = databaseFile?.readBytes() ?: ByteArray(0)
        val databaseHash = if (databaseBytes.isNotEmpty()) sha256(databaseBytes) else "unavailable"
        val databaseHeader = if (databaseBytes.isNotEmpty()) printableHeader(databaseBytes) else "unavailable"

        val engineLibraries = listApkEntries("lib/")
            .filter { it.substringAfterLast('/') == ENGINE_LIBRARY_NAME }
            .sorted()

        val featureClasses = classDefByStrings("PlecoEngineFeatureStroke")
        val demoClasses = classDefByStrings("Stroke Order Demo")
        val rendererClasses = classDefByStrings("StrokeOrderBox")

        val featureDetails = classDetails(featureClasses)
        val demoDetails = classDetails(demoClasses, maxMethods = 20)
        val rendererDetails = classDetails(rendererClasses, maxMethods = 20)

        val manifestHasExpectedId = manifestText.contains("id=\"$MODULE_ID\"")
        val manifestHasStrokeOrderName = manifestText.contains("Stroke Order Diagrams", ignoreCase = true)
        val manifestMentions28k = manifestText.contains("28,000")
        val hashMatchesUploadedApk = databaseHash.equals(UPLOADED_APK_DATABASE_SHA256, ignoreCase = true)

        val report = buildString {
            appendLine("PLECO STROKE ORDER DIAGNOSTICS")
            appendLine("Read-only inspection. No APK code, data, or entitlement state was changed.")
            appendLine("Target compatibility: com.pleco.chinesesystem / 3.2.101")
            appendLine()

            appendLine("[MODULE ARCHIVE ENTRIES]")
            appendLine("Module directory entries: ${entries.size}")
            appendLine("Manifest entry present: $manifestEntryPresent")
            appendLine("Database entry present: $databaseEntryPresent")
            entries.sorted().forEach { appendLine("  $it") }
            appendLine()

            appendLine("[MANIFEST]")
            appendLine("Manifest staged/readable: ${manifestFile != null}")
            appendLine("Expected module id present: $manifestHasExpectedId")
            appendLine("Stroke Order name present: $manifestHasStrokeOrderName")
            appendLine("Manifest advertises ~28,000 characters: $manifestMentions28k")
            appendLine(manifestText.take(2500).ifBlank { "Manifest content unavailable." })
            appendLine()

            appendLine("[DATABASE]")
            appendLine("Database staged/readable: ${databaseFile != null}")
            appendLine("Database bytes: ${databaseBytes.size}")
            appendLine("Database header: $databaseHeader")
            appendLine("Database SHA-256: $databaseHash")
            appendLine("Matches uploaded APK baseline: $hashMatchesUploadedApk")
            appendLine("Note: matching the APK hash identifies the same payload; it does not validate each database record.")
            appendLine()

            appendLine("[NATIVE ENGINE LIBRARIES]")
            if (engineLibraries.isEmpty()) appendLine("No libplecoengine.so entry found.")
            engineLibraries.forEach { appendLine(it) }
            appendLine()

            appendLine("[DEX: PlecoEngineFeatureStroke]")
            appendLine("Matching classes: ${featureClasses.size}")
            appendLine(featureDetails.take(7000))
            appendLine()

            appendLine("[DEX: Stroke Order Demo UI STRING]")
            appendLine("Matching classes: ${demoClasses.size}")
            appendLine(demoDetails.take(3500))
            appendLine()

            appendLine("[DEX: StrokeOrderBox RENDERER STRING]")
            appendLine("Matching classes: ${rendererClasses.size}")
            appendLine(rendererDetails.take(3500))
            appendLine()

            appendLine("[INTERPRETATION]")
            appendLine("- The manifest describes the module; it does not prove the database has every advertised record.")
            appendLine("- The database size and hash identify the bundled payload; they do not decode or count its records.")
            appendLine("- DEX string hits identify classes containing those strings; they do not prove runtime entitlement status.")
            appendLine("- Native library presence does not prove which feature-state result the engine returns at runtime.")
            appendLine("- This diagnostic does not change purchase, licensing, module registration, or feature flags.")
        }

        // Intentional stop: Morphe surfaces PatchException text. Run this patch
        // by itself and copy the complete diagnostic message from the failure.
        throw PatchException(report)
    }
}
