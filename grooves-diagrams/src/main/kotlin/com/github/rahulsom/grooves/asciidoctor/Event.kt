package com.github.rahulsom.grooves.asciidoctor

import com.github.rahulsom.grooves.asciidoctor.Constants.EVENT_RADIUS
import com.github.rahulsom.svg.Circle
import com.github.rahulsom.svg.G
import com.github.rahulsom.svg.ObjectFactory
import com.github.rahulsom.svg.Path
import com.github.rahulsom.svg.Text
import com.github.rahulsom.svg.Title
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Represents an event while rendering in Asciidoctor.
 */
class Event(
    private val counter: Int,
    var id: String,
    var date: Date,
    var description: String,
    var type: EventType,
) {
    var reverted = false
    var x: Int = 0
    var y: Int = 0

    internal val visible get() = description != "."
    internal val created get() = description.contains("created")
    internal val reference get() = description.substringAfterLast(' ')

    private val state get() = if (reverted) " reverted" else ""
    private val formattedDate get() = SimpleDateFormat("yyyy-MM-dd").format(date)

    override fun toString(): String = "  - $id $formattedDate $description ($type)"

    internal fun accessibleLabel(): String = "$id ($formattedDate) $description" + if (reverted) " (reverted)" else ""

    internal fun buildSvg(): G {
        val factory = ObjectFactory()
        val group =
            G()
                .withId("event_$counter")
                .withClazz("event ${type.name}$state")
                .withSVGDescriptionClassOrSVGAnimationClassOrSVGStructureClass(
                    factory.createTitle(Title().withContent(accessibleLabel())),
                )
        if (created) {
            group.withSVGDescriptionClassOrSVGAnimationClassOrSVGStructureClass(
                factory.createCircle(
                    Circle()
                        .withCx("$x")
                        .withCy("$y")
                        .withR("${EVENT_RADIUS + 4}")
                        .withClazz("created"),
                ),
            )
        }
        return group.withSVGDescriptionClassOrSVGAnimationClassOrSVGStructureClass(
            factory.createCircle(
                Circle()
                    .withCx("$x")
                    .withCy("$y")
                    .withR("$EVENT_RADIUS")
                    .withClazz("node"),
            ),
            factory.createText(
                Text()
                    .withX("$x")
                    .withY("${y + 4}")
                    .withClazz("event-id")
                    .withContent(id),
            ),
        )
    }

    internal fun addConnectorTo(
        target: Event,
        group: G,
    ) {
        val factory = ObjectFactory()
        val path = Path().withClazz("connector ${type.name}$state")
        val targetClearance = EVENT_RADIUS + if (target.created) 6 else 2
        if (type == EventType.Revert) {
            val tipY = target.y - targetClearance
            val approachY = maxOf(5, tipY - 12)
            val archY = maxOf(5, minOf(y, approachY) - abs(x - target.x) / 6)
            // Leave the source diagonally so chained reverts have distinct incoming and outgoing paths.
            val departureX = x + (target.x - x) / 3
            path
                .withD("M $x $y C $departureX $archY, ${target.x} $archY, ${target.x} $approachY V $tipY")
                .withMarkerEnd("url(#revert-arrow)")
            group.withSVGDescriptionClassOrSVGAnimationClassOrSVGStructureClass(factory.createPath(path))
            return
        }
        if (type == EventType.DeprecatedBy && hypot((x - target.x).toDouble(), (y - target.y).toDouble()) < 3 * EVENT_RADIUS) {
            // Leave a straight approach so the arrowhead doesn't blend into the bend.
            val bendStartX = maxOf(x, target.x) + 27
            val outerX = bendStartX + 7
            path
                .withD("M $x $y H $bendStartX C $outerX $y, $outerX ${target.y}, $bendStartX ${target.y} H ${target.x + targetClearance}")
                .withMarkerEnd("url(#merge-arrow)")
            group.withSVGDescriptionClassOrSVGAnimationClassOrSVGStructureClass(factory.createPath(path))
            return
        }

        val midX = (x + target.x) / 2
        val midY = (y + target.y) / 2
        val bend = (abs(y - target.y) / 3).coerceIn(24, 55)
        val controlX = if (type == EventType.Disjoin) midX - bend else midX + bend
        val controlY = if (y == target.y) maxOf(8, midY - 28) else midY
        val marker = if (type == EventType.DeprecatedBy) "merge-arrow" else null

        // Keep arrowheads outside the target marker. Undirected links continue under both nodes.
        val dx = controlX - target.x
        val dy = controlY - target.y
        val distance = hypot(dx.toDouble(), dy.toDouble())
        val clearance = if (marker == null || distance == 0.0) 0.0 else targetClearance / distance
        val endX = target.x + (dx * clearance).toInt()
        val endY = target.y + (dy * clearance).toInt()
        path.withD("M $x $y Q $controlX $controlY $endX $endY")
        marker?.let { path.withMarkerEnd("url(#$it)") }
        group.withSVGDescriptionClassOrSVGAnimationClassOrSVGStructureClass(factory.createPath(path))

        val symbol = type.linkSymbol ?: return
        // Keep the symbol away from the middle lane when a link spans three lanes.
        val t = if (y < target.y) 1.0 / 3 else 2.0 / 3
        val u = 1 - t
        val symbolX = (u * u * x + 2 * u * t * controlX + t * t * endX).toInt()
        val symbolY = (u * u * y + 2 * u * t * controlY + t * t * endY).toInt()
        group.withSVGDescriptionClassOrSVGAnimationClassOrSVGStructureClass(
            factory.createG(connectorBadge(symbolX, symbolY, symbol, reverted)),
        )
    }
}

internal fun connectorBadge(
    x: Int,
    y: Int,
    symbol: String,
    reverted: Boolean = false,
): G {
    val factory = ObjectFactory()
    val state = if (reverted) " reverted" else ""
    return G().withSVGDescriptionClassOrSVGAnimationClassOrSVGStructureClass(
        factory.createCircle(
            Circle()
                .withCx("$x")
                .withCy("$y")
                .withR("8")
                .withClazz("connector-badge$state"),
        ),
        factory.createText(
            Text()
                .withX("$x")
                .withY("${y + 4}")
                .withClazz("connector-symbol$state")
                .withContent(symbol),
        ),
    )
}