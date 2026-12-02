package com.spider.notes

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object NoteIcons {
    val Back = strokeIcon("Back") {
        moveTo(15f, 5f); lineTo(8f, 12f); lineTo(15f, 19f)
    }
    val Pencil = strokeIcon("Pencil") {
        moveTo(4f, 20f); lineTo(8f, 20f); lineTo(19f, 9f); lineTo(15f, 5f); lineTo(4f, 16f); close()
    }
    val Check = strokeIcon("Check") {
        moveTo(5f, 12f); lineTo(10f, 17f); lineTo(19f, 7f)
    }
    val Folder = strokeIcon("Folder") {
        moveTo(3f, 6f); lineTo(9f, 6f); lineTo(11f, 8f); lineTo(21f, 8f); lineTo(21f, 19f); lineTo(3f, 19f); close()
    }
    val BulletList = strokeIcon("BulletList") {
        moveTo(9f, 6f); lineTo(20f, 6f)
        moveTo(9f, 12f); lineTo(20f, 12f)
        moveTo(9f, 18f); lineTo(20f, 18f)
        moveTo(4.5f, 6f); lineTo(4.51f, 6f)
        moveTo(4.5f, 12f); lineTo(4.51f, 12f)
        moveTo(4.5f, 18f); lineTo(4.51f, 18f)
    }
    val Checklist = strokeIcon("Checklist") {
        moveTo(4f, 4f); lineTo(20f, 4f); lineTo(20f, 20f); lineTo(4f, 20f); close()
        moveTo(8f, 12f); lineTo(11f, 15f); lineTo(16f, 9f)
    }
    val Link = strokeIcon("Link") {
        moveTo(9.5f, 14.5f); lineTo(14.5f, 9.5f)
        moveTo(11f, 7f); lineTo(13f, 5f)
        arcTo(3.5f, 3.5f, 0f, false, true, 19f, 11f)
        lineTo(17f, 13f)
        moveTo(13f, 17f); lineTo(11f, 19f)
        arcTo(3.5f, 3.5f, 0f, false, true, 5f, 13f)
        lineTo(7f, 11f)
    }
    val Trash = strokeIcon("Trash") {
        moveTo(4f, 7f); lineTo(20f, 7f)
        moveTo(9f, 7f); lineTo(9f, 4f); lineTo(15f, 4f); lineTo(15f, 7f)
        moveTo(6f, 7f); lineTo(7f, 20f); lineTo(17f, 20f); lineTo(18f, 7f)
        moveTo(10f, 11f); lineTo(10f, 16f)
        moveTo(14f, 11f); lineTo(14f, 16f)
    }
    val Plus = strokeIcon("Plus") {
        moveTo(12f, 5f); lineTo(12f, 19f)
        moveTo(5f, 12f); lineTo(19f, 12f)
    }
    val Chevron = strokeIcon("Chevron") {
        moveTo(9f, 6f); lineTo(15f, 12f); lineTo(9f, 18f)
    }
    val Sync = strokeIcon("Sync") {
        moveTo(20f, 11f)
        arcTo(8f, 8f, 0f, false, false, 5.1f, 8f)
        moveTo(4f, 4f); lineTo(4f, 8f); lineTo(8f, 8f)
        moveTo(4f, 13f)
        arcTo(8f, 8f, 0f, false, false, 18.9f, 16f)
        moveTo(20f, 20f); lineTo(20f, 16f); lineTo(16f, 16f)
    }
    val Code = strokeIcon("Code") {
        moveTo(8f, 7f); lineTo(3f, 12f); lineTo(8f, 17f)
        moveTo(16f, 7f); lineTo(21f, 12f); lineTo(16f, 17f)
    }
}

private fun strokeIcon(name: String, block: PathBuilder.() -> Unit): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).path(
        stroke = SolidColor(Color.White),
        strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathBuilder = block,
    ).build()
