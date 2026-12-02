package com.exmore.app.vault

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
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

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .pointerInput(enabled) {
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

                detectDragGestures(
                    onDragStart = {
                            position ->

                        path =
                            emptyList()

                        // Clear any previously accepted pattern immediately when a new gesture begins.
                        completedCallback(emptyList())
                        nodeAt(position)
                            ?.let {
                                addNode(it)
                            }
                    },

                    onDrag = {
                            change,
                            _ ->

                        nodeAt(
                            change.position
                        )?.let {
                            addNode(it)
                        }
                    },

                    onDragEnd = {
                        val completed =
                            path

                        path = emptyList()
                        completedCallback(completed.takeIf{it.size>=6} ?: emptyList())
                    },

                    onDragCancel = {
                        path = emptyList()
                        completedCallback(emptyList())
                    }
                )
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

        // Identical unselected nodes only: no trace, progress, or selected-state rendering.
        for (index in 0..8) drawCircle(color=idle,radius=14f,center=center(index))
    }
}
