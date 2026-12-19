package io.github.sophanitkeo.editingapp.core.gif

import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import javax.imageio.metadata.IIOMetadataNode

/** One frame of a GIF as it's stored: where it goes, how big it is, how long it stays and what happens after. */
data class StoredFrame(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
    val delayCs: Int,
    val disposal: String,
    val seeThrough: Boolean,
)

/** A GIF read back with Java's own decoder: each frame as a viewer shows it, ARGB, and as it's stored. For tests. */
class ReadGif(
    val width: Int,
    val height: Int,
    val shown: List<IntArray>,
    val stored: List<StoredFrame>,
    val loopsForever: Boolean,
) {
    val delaysCs: List<Int> get() = stored.map { it.delayCs }
}

fun readGif(bytes: ByteArray): ReadGif {
    val reader = ImageIO.getImageReadersByFormatName("gif").next()
    ImageIO.createImageInputStream(ByteArrayInputStream(bytes)).use { input ->
        reader.input = input
        val screen = reader.streamMetadata.getAsTree("javax_imageio_gif_stream_1.0").child("LogicalScreenDescriptor")
        val width = screen.int("logicalScreenWidth")
        val height = screen.int("logicalScreenHeight")
        val canvas = IntArray(width * height)
        val shown = ArrayList<IntArray>()
        val stored = ArrayList<StoredFrame>()
        var loops = false
        val count = reader.getNumImages(true)
        for (i in 0 until count) {
            val tree = reader.getImageMetadata(i).getAsTree("javax_imageio_gif_image_1.0")
            val descriptor = tree.child("ImageDescriptor")
            val control = tree.child("GraphicControlExtension")
            val frame = StoredFrame(
                left = descriptor.int("imageLeftPosition"),
                top = descriptor.int("imageTopPosition"),
                width = descriptor.int("imageWidth"),
                height = descriptor.int("imageHeight"),
                delayCs = control.int("delayTime"),
                disposal = control.attribute("disposalMethod"),
                seeThrough = control.attribute("transparentColorFlag") == "TRUE",
            )
            stored += frame
            tree.childOrNull("ApplicationExtensions")?.let { extensions ->
                for (j in 0 until extensions.childNodes.length) {
                    val extension = extensions.childNodes.item(j) as IIOMetadataNode
                    val data = extension.userObject as ByteArray
                    if (extension.getAttribute("applicationID") == "NETSCAPE" && data[0].toInt() == 1) {
                        loops = (data[1].toInt() and 0xFF) == 0 && (data[2].toInt() and 0xFF) == 0
                    }
                }
            }
            val image = reader.read(i)
            check(image.width == frame.width && image.height == frame.height)
            for (y in 0 until frame.height) for (x in 0 until frame.width) {
                val argb = image.getRGB(x, y)
                if ((argb ushr 24) == 0) continue
                canvas[(frame.top + y) * width + frame.left + x] = argb
            }
            shown += canvas.copyOf()
            if (frame.disposal == "restoreToBackgroundColor") {
                for (y in frame.top until frame.top + frame.height) for (x in frame.left until frame.left + frame.width) {
                    canvas[y * width + x] = 0
                }
            }
        }
        reader.dispose()
        return ReadGif(width, height, shown, stored, loops)
    }
}

private fun Node.child(name: String): IIOMetadataNode = requireNotNull(childOrNull(name)) { "No $name" }

private fun Node.childOrNull(name: String): IIOMetadataNode? {
    for (i in 0 until childNodes.length) {
        val node = childNodes.item(i)
        if (node.nodeName == name) return node as IIOMetadataNode
    }
    return null
}

private fun IIOMetadataNode.attribute(name: String): String = getAttribute(name)

private fun IIOMetadataNode.int(name: String): Int = getAttribute(name).toInt()
