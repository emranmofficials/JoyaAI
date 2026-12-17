package com.joyaai.assistant.wake

import android.content.Context
import android.content.res.AssetManager
import com.joyaai.assistant.data.AppLogger
import org.vosk.Model
import java.io.File
import java.io.FileOutputStream

/**
 * Unpacks the bundled Vosk acoustic model from assets/model-en-us into filesDir once
 * (guarded by a .unpacked_v1 marker and required-file verification) and loads it.
 */
object VoskModelLoader {

    private const val ASSET_MODEL_DIR = "model-en-us"
    private const val TARGET_DIR_NAME = "vosk-model-en-us"
    private const val MARKER_FILE = ".unpacked_v1"

    private val REQUIRED_FILES = listOf(
        "am/final.mdl",
        "conf/model.conf",
        "graph/HCLr.fst",
        "graph/Gr.fst"
    )

    fun loadModel(context: Context): Model {
        val destDir = File(context.filesDir, TARGET_DIR_NAME)
        val marker = File(destDir, MARKER_FILE)

        if (!marker.exists() || !hasRequiredModelFiles(destDir)) {
            unpackModel(context.assets, destDir, marker)
        }

        return try {
            Model(destDir.absolutePath)
        } catch (t: Throwable) {
            AppLogger.w("Wake", "Vosk model load failed (${t.javaClass.simpleName}), re-unpacking model")
            unpackModel(context.assets, destDir, marker)
            Model(destDir.absolutePath)
        }
    }

    private fun hasRequiredModelFiles(destDir: File): Boolean {
        return REQUIRED_FILES.all { rel ->
            val file = File(destDir, rel)
            file.isFile && file.length() > 0L
        }
    }

    private fun unpackModel(assets: AssetManager, destDir: File, marker: File) {
        if (destDir.exists()) {
            destDir.deleteRecursively()
        }
        destDir.mkdirs()
        copyAssetFolder(assets, ASSET_MODEL_DIR, destDir)
        if (!hasRequiredModelFiles(destDir)) {
            throw IllegalStateException("Bundled Vosk wake model files are incomplete after unpack")
        }
        marker.createNewFile()
    }

    private fun copyAssetFolder(assets: AssetManager, assetPath: String, destDir: File) {
        val entries = assets.list(assetPath) ?: return
        if (entries.isEmpty()) {
            assets.open(assetPath).use { input ->
                FileOutputStream(destDir).use { output ->
                    input.copyTo(output)
                }
            }
            return
        }

        if (!destDir.exists()) {
            destDir.mkdirs()
        }

        for (name in entries) {
            val childAsset = "$assetPath/$name"
            val childDest = File(destDir, name)
            val subEntries = assets.list(childAsset)
            if (subEntries != null && subEntries.isNotEmpty()) {
                copyAssetFolder(assets, childAsset, childDest)
            } else {
                assets.open(childAsset).use { input ->
                    FileOutputStream(childDest).use { output ->
                        input.copyTo(output)
                    }
                }
            }
        }
    }
}
