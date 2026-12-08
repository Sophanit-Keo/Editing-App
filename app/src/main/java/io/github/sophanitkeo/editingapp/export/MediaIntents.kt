package io.github.sophanitkeo.editingapp.export

import android.content.Intent
import android.net.Uri

/** Intents that hand an export to other apps, which may read it until they're done with it. */
object MediaIntents {
    /** Opens the export in the user's gallery, photo viewer or video player. */
    fun view(uri: Uri, mimeType: String): Intent =
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mimeType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

    /** The share sheet, to post the export or send it. */
    fun share(uri: Uri, mimeType: String, title: CharSequence?): Intent {
        val send = Intent(Intent.ACTION_SEND)
            .setType(mimeType)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, title)
    }
}
