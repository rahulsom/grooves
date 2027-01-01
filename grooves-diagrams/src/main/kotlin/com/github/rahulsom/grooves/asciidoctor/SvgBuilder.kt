package com.github.rahulsom.grooves.asciidoctor

import com.github.rahulsom.grooves.asciidoctor.Constants.CSS
import com.github.rahulsom.grooves.asciidoctor.Constants.EVENT_SPACE
import com.github.rahulsom.grooves.asciidoctor.Constants.FIRST_TRACK_Y
import com.github.rahulsom.grooves.asciidoctor.Constants.INSET
import com.github.rahulsom.grooves.asciidoctor.Constants.LANE_HEIGHT
import com.github.rahulsom.grooves.asciidoctor.Constants.STACK_STEP_X
import com.github.rahulsom.grooves.asciidoctor.Constants.STACK_STEP_Y
import com.github.rahulsom.svg.Circle
import com.github.rahulsom.svg.Desc
import com.github.rahulsom.svg.G
import com.github.rahulsom.svg.Line
import com.github.rahulsom.svg.ObjectFactory
import com.github.rahulsom.svg.Path
import com.github.rahulsom.svg.Rect
import com.github.rahulsom.svg.SVGMarkerClass
import com.github.rahulsom.svg.SVGStyleClass
import com.github.rahulsom.svg.Svg
import com.github.rahulsom.svg.Text
import com.github.rahulsom.svg.Title
import jakarta.xml.bind.JAXBContext
import jakarta.xml.bind.Marshaller.JAXB_FORMATTED_OUTPUT
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.max

/**
 * Builds an SVG from a text representation of event sourced aggregates.
 */
class SvgBuilder(
    input: String,
) {
    private val aggregates = mutableListOf<Aggregate>()
    var allEvents: MutableList<Event> = mutableListOf()
    var dates: MutableMap<Date, Double> = mutableMapOf()

    init {
        var counter = 0
        val dateFormat = SimpleDateFormat("yyyy-MM-dd")
        input.lineSequence().forEach { line ->
            if (line.startsWith("|")) {
                val (type, id, description) = line.drop(1).split(",", limit = 3)
                aggregates.add(Aggregate(counter++, type, id, description).apply { index = aggregates.size })
            }
            if (line.startsWith("  - ") || line.startsWith("  + ")) {
                val (sign, id, date, description) = Regex(" +([-+]) ([^ ]+) ([^ ]+) (.+)").matchEntire(line)!!.destructured
                val event = Event(counter++, id, dateFormat.parse(date), description, computeEventType(description))
                event.reverted = sign == "-"
                aggregates.last().events.add(event)
                allEvents.add(event)
            }
        }

        // Keep shared dates aligned across lanes and cap long gaps so they don't dominate the diagram.
        val sortedDates = allEvents.map { it.date }.distinct().sorted()
        val gaps = sortedDates.zipWithNext { earlier, later -> later.time - earlier.time }
        val minGap = gaps.minOrNull() ?: 1
        var offset = 0.0
        sortedDates.forEachIndexed { index, date ->
            if (index > 0) offset += (gaps[index - 1].toDouble() / minGap).coerceAtMost(3.0)
            dates[date] = offset
        }
    }

    internal fun accessibleDescription(): String =
        aggregates.joinToString(" ") { aggregate ->
            val heading = "${aggregate.description} (${aggregate.type} ${aggregate.id})."
            val events = aggregate.events.filter { it.visible }.joinToString("; ") { it.accessibleLabel() }
            if (events.isEmpty()) heading else "$heading ${events.removeSuffix(".")}."
        }

    fun write(file: File) {
        val events = allEvents.filter { it.visible }
        val trackStart = max(128, aggregates.maxOfOrNull { max(it.description.length * 9, it.label.length * 7) + 28 } ?: 0)
        val firstEventX = trackStart + 25
        val dateGroupsByAggregate = aggregates.associateWith { it.events.filter { event -> event.visible }.groupBy { event -> event.date } }
        val extraSpaceByDate = mutableMapOf<Date, Int>()
        for (groups in dateGroupsByAggregate.values) {
            for ((date, sameDay) in groups) {
                extraSpaceByDate.merge(date, (sameDay.size - 1) * STACK_STEP_X, ::maxOf)
            }
        }
        // Reserve space for the widest stack on each date across all lanes.
        var reservedSpace = 0
        val dateOffsets =
            dates.toSortedMap().mapValues { (date, offset) ->
                val column = (offset * EVENT_SPACE).toInt() + reservedSpace
                reservedSpace += extraSpaceByDate.getOrDefault(date, 0)
                column
            }
        val lastDateOffset = ((dates.values.maxOrNull() ?: 0.0) * EVENT_SPACE).toInt()
        val trackEnd = firstEventX + lastDateOffset + reservedSpace + 27
        val width = trackEnd + INSET
        val legend = legendEntries(events)
        val legendColumns = (width - 2 * INSET) / LEGEND_ITEM_WIDTH
        val legendRows = (legend.size + legendColumns - 1) / legendColumns

        val factory = ObjectFactory()
        val lanes = G().withClazz("lanes")
        var laneBottom = 0
        for ((aggregate, dateGroups) in dateGroupsByAggregate) {
            val maxStack = dateGroups.values.maxOfOrNull { it.size } ?: 0
            val extraHeight = max(0, maxStack - 2) * STACK_STEP_Y
            val trackY = laneBottom + extraHeight + FIRST_TRACK_Y
            lanes.withSVGDescriptionClassOrSVGAnimationClassOrSVGStructureClass(
                factory.createG(aggregate.buildSvg(trackY, trackStart, trackEnd)),
            )
            for ((date, sameDay) in dateGroups) {
                sameDay.forEachIndexed { stack, event ->
                    event.x = firstEventX + dateOffsets.getValue(date) + stack * STACK_STEP_X
                    event.y = trackY - stack * STACK_STEP_Y
                }
            }
            laneBottom += LANE_HEIGHT + extraHeight
        }

        val height = max(LANE_HEIGHT, laneBottom) + legendRows * LEGEND_ROW_HEIGHT + if (legend.isEmpty()) 0 else 12
        val svg =
            Svg()
                .withHeight("$height")
                .withWidth("$width")
                .withViewBox("0 0 $width $height")
                .withSVGDescriptionClassOrSVGAnimationClassOrSVGStructureClass(
                    factory.createTitle(Title().withContent("Event timelines")),
                    factory.createDesc(Desc().withContent(accessibleDescription())),
                    factory.createStyle(SVGStyleClass().withContent(CSS)),
                    factory.createDefs(
                        factory.createDefs().withSVGDescriptionClassOrSVGAnimationClassOrSVGStructureClass(
                            factory.createMarker(arrow("time-arrow")),
                            factory.createMarker(arrow("revert-arrow", size = 10)),
                            factory.createMarker(arrow("merge-arrow", size = 11)),
                        ),
                    ),
                    factory.createRect(
                        Rect()
                            .withX("0.5")
                            .withY("0.5")
                            .withWidth("${width - 1}")
                            .withHeight("${height - 1}")
                            .withRx("9")
                            .withClazz("background"),
                    ),
                    factory.createG(lanes),
                    factory.createG(buildConnectors(events)),
                )
        for (event in events) {
            svg.withSVGDescriptionClassOrSVGAnimationClassOrSVGStructureClass(factory.createG(event.buildSvg()))
        }
        if (legend.isNotEmpty()) {
            svg.withSVGDescriptionClassOrSVGAnimationClassOrSVGStructureClass(
                factory.createG(buildLegend(legend, legendColumns, width, laneBottom)),
            )
        }

        val marshaller = JAXBContext.newInstance(Svg::class.java).createMarshaller()
        marshaller.setProperty(JAXB_FORMATTED_OUTPUT, true)
        file.bufferedWriter(Charsets.UTF_8).use { marshaller.marshal(svg, it) }
    }

    private fun buildConnectors(events: List<Event>): G {
        val group = G().withClazz("connectors")
        val byId = events.groupBy { it.id }
        val laneByEvent = aggregates.flatMap { aggregate -> aggregate.events.map { it to aggregate } }.toMap()
        val connected = mutableSetOf<Pair<Event, Event>>()
        for (event in events) {
            val candidates = byId[event.reference].orEmpty()
            val target =
                when (event.type) {
                    EventType.Revert -> {
                        candidates.firstOrNull { laneByEvent[it] == laneByEvent[event] } ?: candidates.firstOrNull()
                    }

                    EventType.Join, EventType.Disjoin, EventType.DeprecatedBy -> {
                        candidates.firstOrNull { it.reference == event.id }
                            ?: candidates.firstOrNull()
                    }

                    else -> {
                        null
                    }
                }
            if (target == null || target == event) continue
            val reciprocal =
                (event.type == EventType.Join || event.type == EventType.Disjoin) &&
                    target.type == event.type && target.reference == event.id
            if (!reciprocal || (target to event) !in connected) {
                if (reciprocal) connected.add(event to target)
                event.addConnectorTo(target, group)
            }
        }
        return group
    }

    private fun arrow(
        id: String,
        size: Int = 8,
    ): SVGMarkerClass =
        SVGMarkerClass()
            .withId(id)
            .withViewBox("0 0 8 8")
            .withRefX("8")
            .withRefY("4")
            .withMarkerWidth("$size")
            .withMarkerHeight("$size")
            .withOrient("auto")
            .withMarkerUnits("userSpaceOnUse")
            .withSVGDescriptionClassOrSVGAnimationClassOrSVGStructureClass(
                ObjectFactory().createPath(Path().withD("M 0 0 L 8 4 L 0 8 Z").withClazz(id)),
            )

    private data class LegendEntry(
        val style: String,
        val label: String,
        val symbol: String? = null,
    )

    private fun legendEntries(events: List<Event>): List<LegendEntry> =
        buildList {
            if (events.any { it.created }) add(LegendEntry("created", "Created"))
            if (events.any { it.reverted }) add(LegendEntry("node reverted", "Reverted"))
            if (events.any { it.type == EventType.Join }) add(LegendEntry("connector Join", "Join", EventType.Join.linkSymbol))
            if (events.any { it.type == EventType.Disjoin }) add(LegendEntry("connector Disjoin", "Disjoin", EventType.Disjoin.linkSymbol))
            if (events.any { it.type == EventType.DeprecatedBy || it.type == EventType.Deprecates }) {
                add(LegendEntry("connector DeprecatedBy", "Merge"))
            }
            if (events.any { it.type == EventType.Revert }) add(LegendEntry("connector Revert", "Revert"))
        }

    private fun buildLegend(
        entries: List<LegendEntry>,
        columns: Int,
        width: Int,
        top: Int,
    ): G {
        val factory = ObjectFactory()
        val group =
            G().withClazz("legend").withSVGDescriptionClassOrSVGAnimationClassOrSVGStructureClass(
                factory.createLine(
                    Line()
                        .withX1("$INSET")
                        .withY1("$top")
                        .withX2("${width - INSET}")
                        .withY2("$top")
                        .withClazz("rule"),
                ),
            )
        entries.forEachIndexed { index, (style, label, symbol) ->
            val x = INSET + index % columns * LEGEND_ITEM_WIDTH
            val y = top + 18 + index / columns * LEGEND_ROW_HEIGHT
            val sampleWidth = if (symbol == null) 18 else 32
            val sample =
                if (style.startsWith("connector")) {
                    factory.createLine(
                        Line()
                            .withX1("$x")
                            .withY1("$y")
                            .withX2("${x + sampleWidth}")
                            .withY2("$y")
                            .withClazz(style),
                    )
                } else {
                    factory.createCircle(
                        Circle()
                            .withCx("${x + 9}")
                            .withCy("$y")
                            .withR("6")
                            .withClazz(style),
                    )
                }
            group.withSVGDescriptionClassOrSVGAnimationClassOrSVGStructureClass(
                sample,
                factory.createText(Text().withX("${x + sampleWidth + 7}").withY("${y + 4}").withContent(label)),
            )
            if (symbol != null) {
                group.withSVGDescriptionClassOrSVGAnimationClassOrSVGStructureClass(
                    factory.createG(connectorBadge(x + sampleWidth / 2, y, symbol)),
                )
            }
        }
        return group
    }

    private fun computeEventType(description: String) =
        when (description) {
            in Regex(".*revert.*") -> EventType.Revert
            in Regex(".*deprecates.*") -> EventType.Deprecates
            in Regex(".*deprecated.*") -> EventType.DeprecatedBy
            in Regex(".*disjoin.*") -> EventType.Disjoin
            in Regex(".*join.*") -> EventType.Join
            else -> EventType.Normal
        }

    private companion object {
        const val LEGEND_ITEM_WIDTH = 87
        const val LEGEND_ROW_HEIGHT = 24
    }
}

operator fun Regex.contains(text: CharSequence): Boolean = this.matches(text)