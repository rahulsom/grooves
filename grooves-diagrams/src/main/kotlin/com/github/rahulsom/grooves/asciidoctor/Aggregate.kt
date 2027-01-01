package com.github.rahulsom.grooves.asciidoctor

import com.github.rahulsom.grooves.asciidoctor.Constants.INSET
import com.github.rahulsom.svg.G
import com.github.rahulsom.svg.Line
import com.github.rahulsom.svg.ObjectFactory
import com.github.rahulsom.svg.Text

/**
 * Represents an aggregate when rendering as an image.
 */
class Aggregate(
    private val counter: Int,
    var type: String,
    var id: String,
    var description: String,
) {
    var events: MutableList<Event> = mutableListOf()
    var index: Int = 0

    internal val label = "$type · $id"

    override fun toString(): String = "|$type,$id,$description\n${events.joinToString("\n") { it.toString() }}"

    internal fun buildSvg(
        y: Int,
        trackStart: Int,
        trackEnd: Int,
    ): G {
        val factory = ObjectFactory()
        return G()
            .withId("aggregate_$counter")
            .withClazz("aggregate")
            .withSVGDescriptionClassOrSVGAnimationClassOrSVGStructureClass(
                factory.createText(
                    Text()
                        .withX("$INSET")
                        .withY("${y - 4}")
                        .withClazz("name")
                        .withContent(description),
                ),
                factory.createText(
                    Text()
                        .withX("$INSET")
                        .withY("${y + 14}")
                        .withClazz("identity")
                        .withContent(label),
                ),
                factory.createLine(
                    Line()
                        .withX1("$trackStart")
                        .withY1("$y")
                        .withX2("$trackEnd")
                        .withY2("$y")
                        .withClazz("track")
                        .withMarkerEnd("url(#time-arrow)"),
                ),
            )
    }
}