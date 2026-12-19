package com.example.ui.icons

import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.vector.ImageVector

private var _barChart: ImageVector? = null
val AppIcons.BarChart: ImageVector
    get() = _barChart ?: buildAppIcon("filled.BarChart") {
        appPath {
            moveTo(4.0f, 9.0f)
            horizontalLineToRelative(4.0f)
            verticalLineToRelative(11.0f)
            horizontalLineToRelative(-4.0f)
            close()
        }
        appPath {
            moveTo(16.0f, 13.0f)
            horizontalLineToRelative(4.0f)
            verticalLineToRelative(7.0f)
            horizontalLineToRelative(-4.0f)
            close()
        }
        appPath {
            moveTo(10.0f, 4.0f)
            horizontalLineToRelative(4.0f)
            verticalLineToRelative(16.0f)
            horizontalLineToRelative(-4.0f)
            close()
        }
    }.also { _barChart = it }

private var _bolt: ImageVector? = null
val AppIcons.Bolt: ImageVector
    get() = _bolt ?: buildAppIcon("filled.Bolt") {
        appPath {
            moveTo(11.0f, 21.0f)
            horizontalLineToRelative(-1.0f)
            lineToRelative(1.0f, -7.0f)
            horizontalLineTo(7.5f)
            curveToRelative(-0.58f, 0.0f, -0.57f, -0.32f, -0.38f, -0.66f)
            curveToRelative(0.19f, -0.34f, 0.05f, -0.08f, 0.07f, -0.12f)
            curveTo(8.48f, 10.94f, 10.42f, 7.54f, 13.0f, 3.0f)
            horizontalLineToRelative(1.0f)
            lineToRelative(-1.0f, 7.0f)
            horizontalLineToRelative(3.5f)
            curveToRelative(0.49f, 0.0f, 0.56f, 0.33f, 0.47f, 0.51f)
            lineToRelative(-0.07f, 0.15f)
            curveTo(12.96f, 17.55f, 11.0f, 21.0f, 11.0f, 21.0f)
            close()
        }
    }.also { _bolt = it }

private var _calculate: ImageVector? = null
val AppIcons.Calculate: ImageVector
    get() = _calculate ?: buildAppIcon("filled.Calculate") {
        appPath {
            moveTo(19.0f, 3.0f)
            horizontalLineTo(5.0f)
            curveTo(3.9f, 3.0f, 3.0f, 3.9f, 3.0f, 5.0f)
            verticalLineToRelative(14.0f)
            curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(14.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            verticalLineTo(5.0f)
            curveTo(21.0f, 3.9f, 20.1f, 3.0f, 19.0f, 3.0f)
            close()
            moveTo(13.03f, 7.06f)
            lineTo(14.09f, 6.0f)
            lineToRelative(1.41f, 1.41f)
            lineTo(16.91f, 6.0f)
            lineToRelative(1.06f, 1.06f)
            lineToRelative(-1.41f, 1.41f)
            lineToRelative(1.41f, 1.41f)
            lineToRelative(-1.06f, 1.06f)
            lineTo(15.5f, 9.54f)
            lineToRelative(-1.41f, 1.41f)
            lineToRelative(-1.06f, -1.06f)
            lineToRelative(1.41f, -1.41f)
            lineTo(13.03f, 7.06f)
            close()
            moveTo(6.25f, 7.72f)
            horizontalLineToRelative(5.0f)
            verticalLineToRelative(1.5f)
            horizontalLineToRelative(-5.0f)
            verticalLineTo(7.72f)
            close()
            moveTo(11.5f, 16.0f)
            horizontalLineToRelative(-2.0f)
            verticalLineToRelative(2.0f)
            horizontalLineTo(8.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineTo(6.0f)
            verticalLineToRelative(-1.5f)
            horizontalLineToRelative(2.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(1.5f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(2.0f)
            verticalLineTo(16.0f)
            close()
            moveTo(18.0f, 17.25f)
            horizontalLineToRelative(-5.0f)
            verticalLineToRelative(-1.5f)
            horizontalLineToRelative(5.0f)
            verticalLineTo(17.25f)
            close()
            moveTo(18.0f, 14.75f)
            horizontalLineToRelative(-5.0f)
            verticalLineToRelative(-1.5f)
            horizontalLineToRelative(5.0f)
            verticalLineTo(14.75f)
            close()
        }
    }.also { _calculate = it }

private var _calendarMonth: ImageVector? = null
val AppIcons.CalendarMonth: ImageVector
    get() = _calendarMonth ?: buildAppIcon("filled.CalendarMonth") {
        appPath {
            moveTo(19.0f, 4.0f)
            horizontalLineToRelative(-1.0f)
            verticalLineTo(2.0f)
            horizontalLineToRelative(-2.0f)
            verticalLineToRelative(2.0f)
            horizontalLineTo(8.0f)
            verticalLineTo(2.0f)
            horizontalLineTo(6.0f)
            verticalLineToRelative(2.0f)
            horizontalLineTo(5.0f)
            curveTo(3.89f, 4.0f, 3.01f, 4.9f, 3.01f, 6.0f)
            lineTo(3.0f, 20.0f)
            curveToRelative(0.0f, 1.1f, 0.89f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(14.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            verticalLineTo(6.0f)
            curveTo(21.0f, 4.9f, 20.1f, 4.0f, 19.0f, 4.0f)
            close()
            moveTo(19.0f, 20.0f)
            horizontalLineTo(5.0f)
            verticalLineTo(10.0f)
            horizontalLineToRelative(14.0f)
            verticalLineTo(20.0f)
            close()
            moveTo(9.0f, 14.0f)
            horizontalLineTo(7.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(2.0f)
            verticalLineTo(14.0f)
            close()
            moveTo(13.0f, 14.0f)
            horizontalLineToRelative(-2.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(2.0f)
            verticalLineTo(14.0f)
            close()
            moveTo(17.0f, 14.0f)
            horizontalLineToRelative(-2.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(2.0f)
            verticalLineTo(14.0f)
            close()
            moveTo(9.0f, 18.0f)
            horizontalLineTo(7.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(2.0f)
            verticalLineTo(18.0f)
            close()
            moveTo(13.0f, 18.0f)
            horizontalLineToRelative(-2.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(2.0f)
            verticalLineTo(18.0f)
            close()
            moveTo(17.0f, 18.0f)
            horizontalLineToRelative(-2.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(2.0f)
            verticalLineTo(18.0f)
            close()
        }
    }.also { _calendarMonth = it }

private var _calendarToday: ImageVector? = null
val AppIcons.CalendarToday: ImageVector
    get() = _calendarToday ?: buildAppIcon("filled.CalendarToday") {
        appPath {
            moveTo(20.0f, 3.0f)
            horizontalLineToRelative(-1.0f)
            lineTo(19.0f, 1.0f)
            horizontalLineToRelative(-2.0f)
            verticalLineToRelative(2.0f)
            lineTo(7.0f, 3.0f)
            lineTo(7.0f, 1.0f)
            lineTo(5.0f, 1.0f)
            verticalLineToRelative(2.0f)
            lineTo(4.0f, 3.0f)
            curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
            verticalLineToRelative(16.0f)
            curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(16.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            lineTo(22.0f, 5.0f)
            curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
            close()
            moveTo(20.0f, 21.0f)
            lineTo(4.0f, 21.0f)
            lineTo(4.0f, 8.0f)
            horizontalLineToRelative(16.0f)
            verticalLineToRelative(13.0f)
            close()
        }
    }.also { _calendarToday = it }

private var _cancel: ImageVector? = null
val AppIcons.Cancel: ImageVector
    get() = _cancel ?: buildAppIcon("filled.Cancel") {
        appPath {
            moveTo(12.0f, 2.0f)
            curveTo(6.47f, 2.0f, 2.0f, 6.47f, 2.0f, 12.0f)
            reflectiveCurveToRelative(4.47f, 10.0f, 10.0f, 10.0f)
            reflectiveCurveToRelative(10.0f, -4.47f, 10.0f, -10.0f)
            reflectiveCurveTo(17.53f, 2.0f, 12.0f, 2.0f)
            close()
            moveTo(17.0f, 15.59f)
            lineTo(15.59f, 17.0f)
            lineTo(12.0f, 13.41f)
            lineTo(8.41f, 17.0f)
            lineTo(7.0f, 15.59f)
            lineTo(10.59f, 12.0f)
            lineTo(7.0f, 8.41f)
            lineTo(8.41f, 7.0f)
            lineTo(12.0f, 10.59f)
            lineTo(15.59f, 7.0f)
            lineTo(17.0f, 8.41f)
            lineTo(13.41f, 12.0f)
            lineTo(17.0f, 15.59f)
            close()
        }
    }.also { _cancel = it }

private var _cloudDone: ImageVector? = null
val AppIcons.CloudDone: ImageVector
    get() = _cloudDone ?: buildAppIcon("filled.CloudDone") {
        appPath {
            moveTo(19.35f, 10.04f)
            curveTo(18.67f, 6.59f, 15.64f, 4.0f, 12.0f, 4.0f)
            curveTo(9.11f, 4.0f, 6.6f, 5.64f, 5.35f, 8.04f)
            curveTo(2.34f, 8.36f, 0.0f, 10.91f, 0.0f, 14.0f)
            curveToRelative(0.0f, 3.31f, 2.69f, 6.0f, 6.0f, 6.0f)
            horizontalLineToRelative(13.0f)
            curveToRelative(2.76f, 0.0f, 5.0f, -2.24f, 5.0f, -5.0f)
            curveToRelative(0.0f, -2.64f, -2.05f, -4.78f, -4.65f, -4.96f)
            close()
            moveTo(10.0f, 17.0f)
            lineToRelative(-3.5f, -3.5f)
            lineToRelative(1.41f, -1.41f)
            lineTo(10.0f, 14.17f)
            lineTo(15.18f, 9.0f)
            lineToRelative(1.41f, 1.41f)
            lineTo(10.0f, 17.0f)
            close()
        }
    }.also { _cloudDone = it }

private var _cloudUpload: ImageVector? = null
val AppIcons.CloudUpload: ImageVector
    get() = _cloudUpload ?: buildAppIcon("filled.CloudUpload") {
        appPath {
            moveTo(19.35f, 10.04f)
            curveTo(18.67f, 6.59f, 15.64f, 4.0f, 12.0f, 4.0f)
            curveTo(9.11f, 4.0f, 6.6f, 5.64f, 5.35f, 8.04f)
            curveTo(2.34f, 8.36f, 0.0f, 10.91f, 0.0f, 14.0f)
            curveToRelative(0.0f, 3.31f, 2.69f, 6.0f, 6.0f, 6.0f)
            horizontalLineToRelative(13.0f)
            curveToRelative(2.76f, 0.0f, 5.0f, -2.24f, 5.0f, -5.0f)
            curveToRelative(0.0f, -2.64f, -2.05f, -4.78f, -4.65f, -4.96f)
            close()
            moveTo(14.0f, 13.0f)
            verticalLineToRelative(4.0f)
            horizontalLineToRelative(-4.0f)
            verticalLineToRelative(-4.0f)
            horizontalLineTo(7.0f)
            lineToRelative(5.0f, -5.0f)
            lineToRelative(5.0f, 5.0f)
            horizontalLineToRelative(-3.0f)
            close()
        }
    }.also { _cloudUpload = it }

private var _code: ImageVector? = null
val AppIcons.Code: ImageVector
    get() = _code ?: buildAppIcon("filled.Code") {
        appPath {
            moveTo(9.4f, 16.6f)
            lineTo(4.8f, 12.0f)
            lineToRelative(4.6f, -4.6f)
            lineTo(8.0f, 6.0f)
            lineToRelative(-6.0f, 6.0f)
            lineToRelative(6.0f, 6.0f)
            lineToRelative(1.4f, -1.4f)
            close()
            moveTo(14.6f, 16.6f)
            lineToRelative(4.6f, -4.6f)
            lineToRelative(-4.6f, -4.6f)
            lineTo(16.0f, 6.0f)
            lineToRelative(6.0f, 6.0f)
            lineToRelative(-6.0f, 6.0f)
            lineToRelative(-1.4f, -1.4f)
            close()
        }
    }.also { _code = it }

private var _contentCopy: ImageVector? = null
val AppIcons.ContentCopy: ImageVector
    get() = _contentCopy ?: buildAppIcon("filled.ContentCopy") {
        appPath {
            moveTo(16.0f, 1.0f)
            lineTo(4.0f, 1.0f)
            curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
            verticalLineToRelative(14.0f)
            horizontalLineToRelative(2.0f)
            lineTo(4.0f, 3.0f)
            horizontalLineToRelative(12.0f)
            lineTo(16.0f, 1.0f)
            close()
            moveTo(19.0f, 5.0f)
            lineTo(8.0f, 5.0f)
            curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
            verticalLineToRelative(14.0f)
            curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(11.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            lineTo(21.0f, 7.0f)
            curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
            close()
            moveTo(19.0f, 21.0f)
            lineTo(8.0f, 21.0f)
            lineTo(8.0f, 7.0f)
            horizontalLineToRelative(11.0f)
            verticalLineToRelative(14.0f)
            close()
        }
    }.also { _contentCopy = it }
