package io.github.sophanitkeo.editingapp.export

import android.content.Intent
import android.net.Uri

/** Intents that hand an exported video to other apps, which may read it until they're done with it. */
object VideoIntents {
    private const val MIME_TYPE = "video/mp4"

    /** Plays the video in the user's video player or gallery. */
    fun view(uri: Uri): Intent =
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, MIME_TYPE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

    /** The share sheet, to post the video or send it. */
    fun share(uri: Uri, title: CharSequence?): Intent {
        val send = Intent(Intent.ACTION_SEND)
            .setType(MIME_TYPE)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, title)
    }
}
