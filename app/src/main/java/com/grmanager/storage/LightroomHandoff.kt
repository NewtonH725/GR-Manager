package com.grmanager.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.grmanager.diagnostics.SessionLogBuffer

object LightroomHandoff {

    private const val LIGHTROOM_PACKAGE = "com.adobe.lrmobile"

    fun openInLightroom(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return

        val baseIntent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = "image/*"
                putExtra(Intent.EXTRA_STREAM, uris.first())
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "image/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            }
        }.apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val targeted = Intent(baseIntent).setPackage(LIGHTROOM_PACKAGE)
        val pm = context.packageManager
        if (targeted.resolveActivity(pm) != null) {
            SessionLogBuffer.info("STORAGE", "Handing off ${uris.size} item(s) to Lightroom Mobile")
            context.startActivity(targeted)
        } else {
            SessionLogBuffer.info("STORAGE", "Lightroom not found, opening system chooser")
            val chooser = Intent.createChooser(baseIntent, "Apri in Lightroom").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }
    }
}
