package com.example.ui.icons

import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.vector.ImageVector

private var _dataObject: ImageVector? = null
val AppIcons.DataObject: ImageVector
    get() = _dataObject ?: buildAppIcon("filled.DataObject") {
        appPath {
            moveTo(4.0f, 7.0f)
            verticalLineToRelative(2.0f)
            curveToRelative(0.0f, 0.55f, -0.45f, 1.0f, -1.0f, 1.0f)
            horizontalLineTo(2.0f)
            verticalLineToRelative(4.0f)
            horizontalLineToRelative(1.0f)
            curveToRelative(0.55f, 0.0f, 1.0f, 0.45f, 1.0f, 1.0f)
            verticalLineToRelative(2.0f)
            curveToRelative(0.0f, 1.65f, 1.35f, 3.0f, 3.0f, 3.0f)
            horizontalLineToRelative(3.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineTo(7.0f)
            curveToRelative(-0.55f, 0.0f, -1.0f, -0.45f, -1.0f, -1.0f)
            verticalLineToRelative(-2.0f)
            curveToRelative(0.0f, -1.3f, -0.84f, -2.42f, -2.0f, -2.83f)
            verticalLineToRelative(-0.34f)
            curveTo(5.16f, 11.42f, 6.0f, 10.3f, 6.0f, 9.0f)
            verticalLineTo(7.0f)
            curveToRelative(0.0f, -0.55f, 0.45f, -1.0f, 1.0f, -1.0f)
            horizontalLineToRelative(3.0f)
            verticalLineTo(4.0f)
            horizontalLineTo(7.0f)
            curveTo(5.35f, 4.0f, 4.0f, 5.35f, 4.0f, 7.0f)
            close()
        }
        appPath {
            moveTo(21.0f, 10.0f)
            curveToRelative(-0.55f, 0.0f, -1.0f, -0.45f, -1.0f, -1.0f)
            verticalLineTo(7.0f)
            curveToRelative(0.0f, -1.65f, -1.35f, -3.0f, -3.0f, -3.0f)
            horizontalLineToRelative(-3.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(3.0f)
            curveToRelative(0.55f, 0.0f, 1.0f, 0.45f, 1.0f, 1.0f)
            verticalLineToRelative(2.0f)
            curveToRelative(0.0f, 1.3f, 0.84f, 2.42f, 2.0f, 2.83f)
            verticalLineToRelative(0.34f)
            curveToRelative(-1.16f, 0.41f, -2.0f, 1.52f, -2.0f, 2.83f)
            verticalLineToRelative(2.0f)
            curveToRelative(0.0f, 0.55f, -0.45f, 1.0f, -1.0f, 1.0f)
            horizontalLineToRelative(-3.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(3.0f)
            curveToRelative(1.65f, 0.0f, 3.0f, -1.35f, 3.0f, -3.0f)
            verticalLineToRelative(-2.0f)
            curveToRelative(0.0f, -0.55f, 0.45f, -1.0f, 1.0f, -1.0f)
            horizontalLineToRelative(1.0f)
            verticalLineToRelative(-4.0f)
            horizontalLineTo(21.0f)
            close()
        }
    }.also { _dataObject = it }

private var _deleteOutline: ImageVector? = null
val AppIcons.DeleteOutline: ImageVector
    get() = _deleteOutline ?: buildAppIcon("filled.DeleteOutline") {
        appPath {
            moveTo(6.0f, 19.0f)
            curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(8.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            lineTo(18.0f, 7.0f)
            lineTo(6.0f, 7.0f)
            verticalLineToRelative(12.0f)
            close()
            moveTo(8.0f, 9.0f)
            horizontalLineToRelative(8.0f)
            verticalLineToRelative(10.0f)
            lineTo(8.0f, 19.0f)
            lineTo(8.0f, 9.0f)
            close()
            moveTo(15.5f, 4.0f)
            lineToRelative(-1.0f, -1.0f)
            horizontalLineToRelative(-5.0f)
            lineToRelative(-1.0f, 1.0f)
            lineTo(5.0f, 4.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(14.0f)
            lineTo(19.0f, 4.0f)
            close()
        }
    }.also { _deleteOutline = it }

private var _deleteSweep: ImageVector? = null
val AppIcons.DeleteSweep: ImageVector
    get() = _deleteSweep ?: buildAppIcon("filled.DeleteSweep") {
        appPath {
            moveTo(15.0f, 16.0f)
            horizontalLineToRelative(4.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(-4.0f)
            close()
            moveTo(15.0f, 8.0f)
            horizontalLineToRelative(7.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(-7.0f)
            close()
            moveTo(15.0f, 12.0f)
            horizontalLineToRelative(6.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(-6.0f)
            close()
            moveTo(3.0f, 18.0f)
            curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(6.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            lineTo(13.0f, 8.0f)
            lineTo(3.0f, 8.0f)
            verticalLineToRelative(10.0f)
            close()
            moveTo(14.0f, 5.0f)
            horizontalLineToRelative(-3.0f)
            lineToRelative(-1.0f, -1.0f)
            lineTo(6.0f, 4.0f)
            lineTo(5.0f, 5.0f)
            lineTo(2.0f, 5.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(12.0f)
            close()
        }
    }.also { _deleteSweep = it }

private var _description: ImageVector? = null
val AppIcons.Description: ImageVector
    get() = _description ?: buildAppIcon("filled.Description") {
        appPath {
            moveTo(14.0f, 2.0f)
            lineTo(6.0f, 2.0f)
            curveToRelative(-1.1f, 0.0f, -1.99f, 0.9f, -1.99f, 2.0f)
            lineTo(4.0f, 20.0f)
            curveToRelative(0.0f, 1.1f, 0.89f, 2.0f, 1.99f, 2.0f)
            lineTo(18.0f, 22.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            lineTo(20.0f, 8.0f)
            lineToRelative(-6.0f, -6.0f)
            close()
            moveTo(16.0f, 18.0f)
            lineTo(8.0f, 18.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(8.0f)
            verticalLineToRelative(2.0f)
            close()
            moveTo(16.0f, 14.0f)
            lineTo(8.0f, 14.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(8.0f)
            verticalLineToRelative(2.0f)
            close()
            moveTo(13.0f, 9.0f)
            lineTo(13.0f, 3.5f)
            lineTo(18.5f, 9.0f)
            lineTo(13.0f, 9.0f)
            close()
        }
    }.also { _description = it }

private var _devices: ImageVector? = null
val AppIcons.Devices: ImageVector
    get() = _devices ?: buildAppIcon("filled.Devices") {
        appPath {
            moveTo(4.0f, 6.0f)
            horizontalLineToRelative(18.0f)
            lineTo(22.0f, 4.0f)
            lineTo(4.0f, 4.0f)
            curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
            verticalLineToRelative(11.0f)
            lineTo(0.0f, 17.0f)
            verticalLineToRelative(3.0f)
            horizontalLineToRelative(14.0f)
            verticalLineToRelative(-3.0f)
            lineTo(4.0f, 17.0f)
            lineTo(4.0f, 6.0f)
            close()
            moveTo(23.0f, 8.0f)
            horizontalLineToRelative(-6.0f)
            curveToRelative(-0.55f, 0.0f, -1.0f, 0.45f, -1.0f, 1.0f)
            verticalLineToRelative(10.0f)
            curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
            horizontalLineToRelative(6.0f)
            curveToRelative(0.55f, 0.0f, 1.0f, -0.45f, 1.0f, -1.0f)
            lineTo(24.0f, 9.0f)
            curveToRelative(0.0f, -0.55f, -0.45f, -1.0f, -1.0f, -1.0f)
            close()
            moveTo(22.0f, 17.0f)
            horizontalLineToRelative(-4.0f)
            verticalLineToRelative(-7.0f)
            horizontalLineToRelative(4.0f)
            verticalLineToRelative(7.0f)
            close()
        }
    }.also { _devices = it }

private var _documentScanner: ImageVector? = null
val AppIcons.DocumentScanner: ImageVector
    get() = _documentScanner ?: buildAppIcon("filled.DocumentScanner") {
        appPath {
            moveTo(7.0f, 3.0f)
            horizontalLineTo(4.0f)
            verticalLineToRelative(3.0f)
            horizontalLineTo(2.0f)
            verticalLineTo(1.0f)
            horizontalLineToRelative(5.0f)
            verticalLineTo(3.0f)
            close()
            moveTo(22.0f, 6.0f)
            verticalLineTo(1.0f)
            horizontalLineToRelative(-5.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(3.0f)
            verticalLineToRelative(3.0f)
            horizontalLineTo(22.0f)
            close()
            moveTo(7.0f, 21.0f)
            horizontalLineTo(4.0f)
            verticalLineToRelative(-3.0f)
            horizontalLineTo(2.0f)
            verticalLineToRelative(5.0f)
            horizontalLineToRelative(5.0f)
            verticalLineTo(21.0f)
            close()
            moveTo(20.0f, 18.0f)
            verticalLineToRelative(3.0f)
            horizontalLineToRelative(-3.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(5.0f)
            verticalLineToRelative(-5.0f)
            horizontalLineTo(20.0f)
            close()
            moveTo(19.0f, 18.0f)
            curveToRelative(0.0f, 1.1f, -0.9f, 2.0f, -2.0f, 2.0f)
            horizontalLineTo(7.0f)
            curveToRelative(-1.1f, 0.0f, -2.0f, -0.9f, -2.0f, -2.0f)
            verticalLineTo(6.0f)
            curveToRelative(0.0f, -1.1f, 0.9f, -2.0f, 2.0f, -2.0f)
            horizontalLineToRelative(10.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, 0.9f, 2.0f, 2.0f)
            verticalLineTo(18.0f)
            close()
            moveTo(15.0f, 8.0f)
            horizontalLineTo(9.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(6.0f)
            verticalLineTo(8.0f)
            close()
            moveTo(15.0f, 11.0f)
            horizontalLineTo(9.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(6.0f)
            verticalLineTo(11.0f)
            close()
            moveTo(15.0f, 14.0f)
            horizontalLineTo(9.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(6.0f)
            verticalLineTo(14.0f)
            close()
        }
    }.also { _documentScanner = it }

private var _errorOutline: ImageVector? = null
val AppIcons.ErrorOutline: ImageVector
    get() = _errorOutline ?: buildAppIcon("filled.ErrorOutline") {
        appPath {
            moveTo(11.0f, 15.0f)
            horizontalLineToRelative(2.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(-2.0f)
            close()
            moveTo(11.0f, 7.0f)
            horizontalLineToRelative(2.0f)
            verticalLineToRelative(6.0f)
            horizontalLineToRelative(-2.0f)
            close()
            moveTo(11.99f, 2.0f)
            curveTo(6.47f, 2.0f, 2.0f, 6.48f, 2.0f, 12.0f)
            reflectiveCurveToRelative(4.47f, 10.0f, 9.99f, 10.0f)
            curveTo(17.52f, 22.0f, 22.0f, 17.52f, 22.0f, 12.0f)
            reflectiveCurveTo(17.52f, 2.0f, 11.99f, 2.0f)
            close()
            moveTo(12.0f, 20.0f)
            curveToRelative(-4.42f, 0.0f, -8.0f, -3.58f, -8.0f, -8.0f)
            reflectiveCurveToRelative(3.58f, -8.0f, 8.0f, -8.0f)
            reflectiveCurveToRelative(8.0f, 3.58f, 8.0f, 8.0f)
            reflectiveCurveToRelative(-3.58f, 8.0f, -8.0f, 8.0f)
            close()
        }
    }.also { _errorOutline = it }

private var _expandLess: ImageVector? = null
val AppIcons.ExpandLess: ImageVector
    get() = _expandLess ?: buildAppIcon("filled.ExpandLess") {
        appPath {
            moveTo(12.0f, 8.0f)
            lineToRelative(-6.0f, 6.0f)
            lineToRelative(1.41f, 1.41f)
            lineTo(12.0f, 10.83f)
            lineToRelative(4.59f, 4.58f)
            lineTo(18.0f, 14.0f)
            close()
        }
    }.also { _expandLess = it }

private var _expandMore: ImageVector? = null
val AppIcons.ExpandMore: ImageVector
    get() = _expandMore ?: buildAppIcon("filled.ExpandMore") {
        appPath {
            moveTo(16.59f, 8.59f)
            lineTo(12.0f, 13.17f)
            lineTo(7.41f, 8.59f)
            lineTo(6.0f, 10.0f)
            lineToRelative(6.0f, 6.0f)
            lineToRelative(6.0f, -6.0f)
            close()
        }
    }.also { _expandMore = it }

private var _gridView: ImageVector? = null
val AppIcons.GridView: ImageVector
    get() = _gridView ?: buildAppIcon("filled.GridView") {
        appPath(pathFillType = PathFillType.EvenOdd) {
            moveTo(3.0f, 3.0f)
            verticalLineToRelative(8.0f)
            horizontalLineToRelative(8.0f)
            lineTo(11.0f, 3.0f)
            lineTo(3.0f, 3.0f)
            close()
            moveTo(9.0f, 9.0f)
            lineTo(5.0f, 9.0f)
            lineTo(5.0f, 5.0f)
            horizontalLineToRelative(4.0f)
            verticalLineToRelative(4.0f)
            close()
            moveTo(3.0f, 13.0f)
            verticalLineToRelative(8.0f)
            horizontalLineToRelative(8.0f)
            verticalLineToRelative(-8.0f)
            lineTo(3.0f, 13.0f)
            close()
            moveTo(9.0f, 19.0f)
            lineTo(5.0f, 19.0f)
            verticalLineToRelative(-4.0f)
            horizontalLineToRelative(4.0f)
            verticalLineToRelative(4.0f)
            close()
            moveTo(13.0f, 3.0f)
            verticalLineToRelative(8.0f)
            horizontalLineToRelative(8.0f)
            lineTo(21.0f, 3.0f)
            horizontalLineToRelative(-8.0f)
            close()
            moveTo(19.0f, 9.0f)
            horizontalLineToRelative(-4.0f)
            lineTo(15.0f, 5.0f)
            horizontalLineToRelative(4.0f)
            verticalLineToRelative(4.0f)
            close()
            moveTo(13.0f, 13.0f)
            verticalLineToRelative(8.0f)
            horizontalLineToRelative(8.0f)
            verticalLineToRelative(-8.0f)
            horizontalLineToRelative(-8.0f)
            close()
            moveTo(19.0f, 19.0f)
            horizontalLineToRelative(-4.0f)
            verticalLineToRelative(-4.0f)
            horizontalLineToRelative(4.0f)
            verticalLineToRelative(4.0f)
            close()
        }
    }.also { _gridView = it }
