package com.wtube.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/* A tall screen with a play sign: the app's own mark for vertical videos. */

private fun PathBuilder.frame(left: Float, top: Float, right: Float, bottom: Float, corner: Float) {
    moveTo(left + corner, top)
    lineTo(right - corner, top)
    quadTo(right, top, right, top + corner)
    lineTo(right, bottom - corner)
    quadTo(right, bottom, right - corner, bottom)
    lineTo(left + corner, bottom)
    quadTo(left, bottom, left, bottom - corner)
    lineTo(left, top + corner)
    quadTo(left, top, left + corner, top)
    close()
}

private fun PathBuilder.play() {
    moveTo(10f, 8.6f)
    lineTo(15.6f, 12f)
    lineTo(10f, 15.4f)
    close()
}

val ShortsFilled: ImageVector by lazy {
    ImageVector.Builder("ShortsFilled", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) {
            frame(5f, 2f, 19f, 22f, 4f)
            play()
        }
    }.build()
}

val ShortsOutlined: ImageVector by lazy {
    ImageVector.Builder("ShortsOutlined", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) {
            frame(5f, 2f, 19f, 22f, 4f)
            frame(6.9f, 3.9f, 17.1f, 20.1f, 2.4f)
        }
        path(fill = SolidColor(Color.Black)) { play() }
    }.build()
}
