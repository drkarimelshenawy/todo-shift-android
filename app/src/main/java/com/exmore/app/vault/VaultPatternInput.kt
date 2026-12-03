package com.exmore.app.vault

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import kotlin.math.hypot

@Composable
internal fun VaultPatternInput(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showPath: Boolean = false,
    onPatternComplete:
        (List<Int>) -> Unit
) {
    var path by remember {
        mutableStateOf<List<Int>>(
            emptyList()
        )
    }

    val completedCallback by rememberUpdatedState(onPatternComplete)

    val idle =
        MaterialTheme.colorScheme
            .outlineVariant

    val selected = MaterialTheme.colorScheme.primary
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .pointerInput(enabled,showPath) {
                if (!enabled) {
                    return@pointerInput
                }

                fun center(
                    index: Int
                ): Offset {
                    val row =
                        index / 3

                    val col =
                        index % 3

                    val stepX =
                        size.width / 4f

                    val stepY =
                        size.height / 4f

                    return Offset(
                        x =
                            stepX *
                                (col + 1),
                        y =
                            stepY *
                                (row + 1)
                    )
                }

                fun nodeAt(
                    position: Offset
                ): Int? {
                    val radius =
                        minOf(
                            size.width,
                            size.height
                        ) / 8f

                    var best:
                        Pair<Int, Float>? =
                        null

                    for (index in 0..8) {
                        val c =
                            center(index)

                        val distance =
                            hypot(
                                position.x -
                                    c.x,
                                position.y -
                                    c.y
                            )

                        if (
                            distance <= radius &&
                            (
                                best == null ||
                                    distance <
                                    best!!.second
                                )
                        ) {
                            best =
                                index to distance
                        }
                    }

                    return best?.first
                }

                fun middleNode(
                    from: Int,
                    to: Int
                ): Int? {
                    val aRow = from / 3
                    val aCol = from % 3
                    val bRow = to / 3
                    val bCol = to % 3

                    val rowDiff =
                        abs(aRow - bRow)

                    val colDiff =
                        abs(aCol - bCol)

                    val hasMiddle =
                        (
                            rowDiff == 2 &&
                                colDiff == 0
                            ) ||
                            (
                                rowDiff == 0 &&
                                    colDiff == 2
                                ) ||
                            (
                                rowDiff == 2 &&
                                    colDiff == 2
                                )

                    if (!hasMiddle) {
                        return null
                    }

                    val middleRow =
                        (aRow + bRow) / 2

                    val middleCol =
                        (aCol + bCol) / 2

                    return (
                        middleRow * 3 +
                            middleCol
                        )
                }

                fun addNode(
                    node: Int
                ) {
                    if (node in path) {
                        return
                    }

                    val previous =
                        path.lastOrNull()

                    if (previous != null) {
                        val middle =
                            middleNode(
                                previous,
                                node
                            )

                        if (
                            middle != null &&
                            middle !in path
                        ) {
                            path =
                                path + middle
                        }
                    }

                    path =
                        path + node
                }

                awaitEachGesture {
                    // Observe the first down, not the post-touch-slop position.
                    val down=awaitFirstDown(requireUnconsumed=false)
                    path=emptyList()
                    completedCallback(emptyList())
                    down.consume()
                    nodeAt(down.position)?.let(::addNode)
                    var previous=down.position
                    var finished=false
                    try {
                        while(true){
                            val event=awaitPointerEvent()
                            val change=event.changes.firstOrNull{it.id==down.id} ?: break
                            if(event.changes.any{it.id!=down.id&&it.pressed})break
                            if(change.isConsumed)break
                            val position=change.position
                            val distance=hypot(position.x-previous.x,position.y-previous.y)
                            val steps=(distance/(minOf(size.width,size.height)/20f).coerceAtLeast(1f)).toInt().coerceIn(1,100)
                            for(i in 1..steps){
                                val fraction=i.toFloat()/steps
                                val point=Offset(previous.x+(position.x-previous.x)*fraction,previous.y+(position.y-previous.y)*fraction)
                                nodeAt(point)?.let(::addNode)
                            }
                            previous=position
                            change.consume()
                            if(!change.pressed){
                                val completed=path.takeIf{it.size>=6}?:emptyList()
                                path=if(showPath)completed else emptyList()
                                completedCallback(completed)
                                finished=true
                                break
                            }
                        }
                    }finally{
                        if(!finished){path=emptyList();completedCallback(emptyList())}
                    }
                }
            }
    ) {
        fun center(
            index: Int
        ): Offset {
            val row =
                index / 3

            val col =
                index % 3

            return Offset(
                x =
                    size.width /
                        4f *
                        (col + 1),

                y =
                    size.height /
                        4f *
                        (row + 1)
            )
        }

        // Setup previews the gesture; ordinary unlock always hides its trace.
        if(showPath)path.zipWithNext().forEach{(a,b)->drawLine(selected,center(a),center(b),strokeWidth=6f,cap=androidx.compose.ui.graphics.StrokeCap.Round)}
        for (index in 0..8) {
            val marked=showPath&&index in path
            drawCircle(color=if(marked)selected else idle,radius=if(marked)18f else 14f,center=center(index))
        }
    }
}
