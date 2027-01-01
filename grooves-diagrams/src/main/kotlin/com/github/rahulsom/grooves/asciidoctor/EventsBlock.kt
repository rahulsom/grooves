package com.github.rahulsom.grooves.asciidoctor

import org.asciidoctor.Options
import org.asciidoctor.ast.StructuralNode
import org.asciidoctor.ast.StructuralNode.SUBSTITUTION_SPECIAL_CHARACTERS
import org.asciidoctor.extension.BlockProcessor
import org.asciidoctor.extension.Reader
import java.io.File
import java.math.BigInteger
import java.security.MessageDigest

/**
 * Renders an Events block as SVG.
 *
 * @author Rahul Somasunderam
 */
class EventsBlock(
    name: String,
) : BlockProcessor(name, mapOf("contexts" to listOf(":literal"), "content_model" to ":simple")) {
    override fun process(
        parent: StructuralNode,
        reader: Reader,
        attributes: MutableMap<String, Any>?,
    ): Any {
        val document = parent.document
        val outputPath = document.options[Options.TO_DIR] as? String
        val outDir =
            outputPath?.let(::File)
                ?: File(document.attributes["gradle-projectdir"] as String, "build/docs/asciidoc")
        outDir.mkdirs()

        val input = reader.readLines().joinToString("\n")

        var filename = (attributes ?: emptyMap())["2"] as String? ?: hash(input)
        filename = if (filename.endsWith(".svg")) filename else "$filename.svg"

        val diagram = SvgBuilder(input)
        diagram.write(File(outDir, filename))

        val newAttributes =
            mapOf<String, Any>(
                "type" to ":image",
                "target" to filename,
                "format" to "svg",
                "alt" to (attributes?.get("alt") ?: diagram.accessibleDescription()),
                "interactive-option" to "",
                "fallback" to (attributes?.get("fallback") ?: filename),
            )

        val group = if (document.isBasebackend("html")) createBlock(parent, "open", "") else null
        val image = createBlock(group ?: parent, "image", input, newAttributes, attributes?.mapKeys { it })
        if (group == null) return image

        group.append(image)
        val details =
            createBlock(
                group,
                "example",
                "",
                mapOf("collapsible-option" to ""),
                mapOf("content_model" to ":compound"),
            ).apply { title = "Event details" }
        val source = createBlock(details, "listing", input)
        source.style = "source"
        source.setSubstitutions(SUBSTITUTION_SPECIAL_CHARACTERS)
        details.append(source)
        group.append(details)
        return group
    }

    private fun hash(input: String) =
        MessageDigest.getInstance("SHA256").let { messageDigest ->
            messageDigest.update(input.toByteArray())
            val hash = BigInteger(1, messageDigest.digest())
            hash.toString(16).substring(0, 15)
        }
}