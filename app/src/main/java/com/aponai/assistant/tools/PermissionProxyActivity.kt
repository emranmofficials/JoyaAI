package com.aponai.assistant.tools

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Translucent, non-exported proxy activity used when a voice tool needs runtime permissions
 * while Apon AI is running in the background.
 */
class PermissionProxyActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val perms = intent.getStringArrayExtra(EXTRA_PERMISSIONS)
        if (perms.isNullOrEmpty()) {
            completePending(true)
            finish()
            return
        }
        ActivityCompat.requestPermissions(this, perms, REQUEST_CODE)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val granted = grantResults.isNotEmpty() &&
            grantResults.all { it == PackageManager.PERMISSION_GRANTED }
        completePending(granted)
        finish()
    }

    override fun onDestroy() {
        completePending(false)
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_PERMISSIONS = "permissions"
        private const val REQUEST_CODE = 4401

        @Volatile
        private var pendingResult: CompletableDeferred<Boolean>? = null

        private fun completePending(granted: Boolean) {
            pendingResult?.let {
                if (!it.isCompleted) it.complete(granted)
            }
        }

        suspend fun ensurePermissions(context: Context, permissions: Array<String>): Boolean {
            val missing = permissions.filter {
                ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
            }.toTypedArray()
            if (missing.isEmpty()) return true

            val deferred = CompletableDeferred<Boolean>()
            pendingResult = deferred

            val intent = Intent(context, PermissionProxyActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(EXTRA_PERMISSIONS, missing)
            }
            context.startActivity(intent)

            return withTimeoutOrNull(15_000L) { deferred.await() } ?: false
        }
    }
}
