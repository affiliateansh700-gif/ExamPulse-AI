package com.example.ui.icons

import androidx.compose.ui.graphics.vector.ImageVector

private var _launch: ImageVector? = null
val AppIcons.Launch: ImageVector
    get() = _launch ?: buildAppIcon("filled.Launch") {
        appPath {
            moveTo(19.0f, 19.0f)
            horizontalLineTo(5.0f)
            verticalLineTo(5.0f)
            horizontalLineToRelative(7.0f)
            verticalLineTo(3.0f)
            horizontalLineTo(5.0f)
            curveToRelative(-1.11f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
            verticalLineToRelative(14.0f)
            curveToRelative(0.0f, 1.1f, 0.89f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(14.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            verticalLineToRelative(-7.0f)
            horizontalLineToRelative(-2.0f)
            verticalLineToRelative(7.0f)
            close()
            moveTo(14.0f, 3.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(3.59f)
            lineToRelative(-9.83f, 9.83f)
            lineToRelative(1.41f, 1.41f)
            lineTo(19.0f, 6.41f)
            verticalLineTo(10.0f)
            horizontalLineToRelative(2.0f)
            verticalLineTo(3.0f)
            horizontalLineToRelative(-7.0f)
            close()
        }
    }.also { _launch = it }

private var _menuBookFilled: ImageVector? = null
val AppIcons.MenuBookFilled: ImageVector
    get() = _menuBookFilled ?: buildAppIcon("filled.MenuBook") {
        appPath {
            moveTo(21.0f, 5.0f)
            curveToRelative(-1.11f, -0.35f, -2.33f, -0.5f, -3.5f, -0.5f)
            curveToRelative(-1.95f, 0.0f, -4.05f, 0.4f, -5.5f, 1.5f)
            curveToRelative(-1.45f, -1.1f, -3.55f, -1.5f, -5.5f, -1.5f)
            reflectiveCurveTo(2.45f, 4.9f, 1.0f, 6.0f)
            verticalLineToRelative(14.65f)
            curveToRelative(0.0f, 0.25f, 0.25f, 0.5f, 0.5f, 0.5f)
            curveToRelative(0.1f, 0.0f, 0.15f, -0.05f, 0.25f, -0.05f)
            curveTo(3.1f, 20.45f, 5.05f, 20.0f, 6.5f, 20.0f)
            curveToRelative(1.95f, 0.0f, 4.05f, 0.4f, 5.5f, 1.5f)
            curveToRelative(1.35f, -0.85f, 3.8f, -1.5f, 5.5f, -1.5f)
            curveToRelative(1.65f, 0.0f, 3.35f, 0.3f, 4.75f, 1.05f)
            curveToRelative(0.1f, 0.05f, 0.15f, 0.05f, 0.25f, 0.05f)
            curveToRelative(0.25f, 0.0f, 0.5f, -0.25f, 0.5f, -0.5f)
            verticalLineTo(6.0f)
            curveTo(22.4f, 5.55f, 21.75f, 5.25f, 21.0f, 5.0f)
            close()
            moveTo(21.0f, 18.5f)
            curveToRelative(-1.1f, -0.35f, -2.3f, -0.5f, -3.5f, -0.5f)
            curveToRelative(-1.7f, 0.0f, -4.15f, 0.65f, -5.5f, 1.5f)
            verticalLineTo(8.0f)
            curveToRelative(1.35f, -0.85f, 3.8f, -1.5f, 5.5f, -1.5f)
            curveToRelative(1.2f, 0.0f, 2.4f, 0.15f, 3.5f, 0.5f)
            verticalLineTo(18.5f)
            close()
        }
        appPath {
            moveTo(17.5f, 10.5f)
            curveToRelative(0.88f, 0.0f, 1.73f, 0.09f, 2.5f, 0.26f)
            verticalLineTo(9.24f)
            curveTo(19.21f, 9.09f, 18.36f, 9.0f, 17.5f, 9.0f)
            curveToRelative(-1.7f, 0.0f, -3.24f, 0.29f, -4.5f, 0.83f)
            verticalLineToRelative(1.66f)
            curveTo(14.13f, 10.85f, 15.7f, 10.5f, 17.5f, 10.5f)
            close()
        }
        appPath {
            moveTo(13.0f, 12.49f)
            verticalLineToRelative(1.66f)
            curveToRelative(1.13f, -0.64f, 2.7f, -0.99f, 4.5f, -0.99f)
            curveToRelative(0.88f, 0.0f, 1.73f, 0.09f, 2.5f, 0.26f)
            verticalLineTo(11.9f)
            curveToRelative(-0.79f, -0.15f, -1.64f, -0.24f, -2.5f, -0.24f)
            curveTo(15.8f, 11.66f, 14.26f, 11.96f, 13.0f, 12.49f)
            close()
        }
        appPath {
            moveTo(17.5f, 14.33f)
            curveToRelative(-1.7f, 0.0f, -3.24f, 0.29f, -4.5f, 0.83f)
            verticalLineToRelative(1.66f)
            curveToRelative(1.13f, -0.64f, 2.7f, -0.99f, 4.5f, -0.99f)
            curveToRelative(0.88f, 0.0f, 1.73f, 0.09f, 2.5f, 0.26f)
            verticalLineToRelative(-1.52f)
            curveTo(19.21f, 14.41f, 18.36f, 14.33f, 17.5f, 14.33f)
            close()
        }
    }.also { _menuBookFilled = it }

private var _phoneAndroid: ImageVector? = null
val AppIcons.PhoneAndroid: ImageVector
    get() = _phoneAndroid ?: buildAppIcon("filled.PhoneAndroid") {
        appPath {
            moveTo(16.0f, 1.0f)
            lineTo(8.0f, 1.0f)
            curveTo(6.34f, 1.0f, 5.0f, 2.34f, 5.0f, 4.0f)
            verticalLineToRelative(16.0f)
            curveToRelative(0.0f, 1.66f, 1.34f, 3.0f, 3.0f, 3.0f)
            horizontalLineToRelative(8.0f)
            curveToRelative(1.66f, 0.0f, 3.0f, -1.34f, 3.0f, -3.0f)
            lineTo(19.0f, 4.0f)
            curveToRelative(0.0f, -1.66f, -1.34f, -3.0f, -3.0f, -3.0f)
            close()
            moveTo(14.0f, 21.0f)
            horizontalLineToRelative(-4.0f)
            verticalLineToRelative(-1.0f)
            horizontalLineToRelative(4.0f)
            verticalLineToRelative(1.0f)
            close()
            moveTo(17.25f, 18.0f)
            lineTo(6.75f, 18.0f)
            lineTo(6.75f, 4.0f)
            horizontalLineToRelative(10.5f)
            verticalLineToRelative(14.0f)
            close()
        }
    }.also { _phoneAndroid = it }

private var _pictureAsPdf: ImageVector? = null
val AppIcons.PictureAsPdf: ImageVector
    get() = _pictureAsPdf ?: buildAppIcon("filled.PictureAsPdf") {
        appPath {
            moveTo(20.0f, 2.0f)
            lineTo(8.0f, 2.0f)
            curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
            verticalLineToRelative(12.0f)
            curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(12.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            lineTo(22.0f, 4.0f)
            curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
            close()
            moveTo(11.5f, 9.5f)
            curveToRelative(0.0f, 0.83f, -0.67f, 1.5f, -1.5f, 1.5f)
            lineTo(9.0f, 11.0f)
            verticalLineToRelative(2.0f)
            lineTo(7.5f, 13.0f)
            lineTo(7.5f, 7.0f)
            lineTo(10.0f, 7.0f)
            curveToRelative(0.83f, 0.0f, 1.5f, 0.67f, 1.5f, 1.5f)
            verticalLineToRelative(1.0f)
            close()
            moveTo(16.5f, 11.5f)
            curveToRelative(0.0f, 0.83f, -0.67f, 1.5f, -1.5f, 1.5f)
            horizontalLineToRelative(-2.5f)
            lineTo(12.5f, 7.0f)
            lineTo(15.0f, 7.0f)
            curveToRelative(0.83f, 0.0f, 1.5f, 0.67f, 1.5f, 1.5f)
            verticalLineToRelative(3.0f)
            close()
            moveTo(20.5f, 8.5f)
            lineTo(19.0f, 8.5f)
            verticalLineToRelative(1.0f)
            horizontalLineToRelative(1.5f)
            lineTo(20.5f, 11.0f)
            lineTo(19.0f, 11.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(-1.5f)
            lineTo(17.5f, 7.0f)
            horizontalLineToRelative(3.0f)
            verticalLineToRelative(1.5f)
            close()
            moveTo(9.0f, 9.5f)
            horizontalLineToRelative(1.0f)
            verticalLineToRelative(-1.0f)
            lineTo(9.0f, 8.5f)
            verticalLineToRelative(1.0f)
            close()
            moveTo(4.0f, 6.0f)
            lineTo(2.0f, 6.0f)
            verticalLineToRelative(14.0f)
            curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(14.0f)
            verticalLineToRelative(-2.0f)
            lineTo(4.0f, 20.0f)
            lineTo(4.0f, 6.0f)
            close()
            moveTo(14.0f, 11.5f)
            horizontalLineToRelative(1.0f)
            verticalLineToRelative(-3.0f)
            horizontalLineToRelative(-1.0f)
            verticalLineToRelative(3.0f)
            close()
        }
    }.also { _pictureAsPdf = it }

private var _removeCircleOutline: ImageVector? = null
val AppIcons.RemoveCircleOutline: ImageVector
    get() = _removeCircleOutline ?: buildAppIcon("filled.RemoveCircleOutline") {
        appPath {
            moveTo(7.0f, 11.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(10.0f)
            verticalLineToRelative(-2.0f)
            lineTo(7.0f, 11.0f)
            close()
            moveTo(12.0f, 2.0f)
            curveTo(6.48f, 2.0f, 2.0f, 6.48f, 2.0f, 12.0f)
            reflectiveCurveToRelative(4.48f, 10.0f, 10.0f, 10.0f)
            reflectiveCurveToRelative(10.0f, -4.48f, 10.0f, -10.0f)
            reflectiveCurveTo(17.52f, 2.0f, 12.0f, 2.0f)
            close()
            moveTo(12.0f, 20.0f)
            curveToRelative(-4.41f, 0.0f, -8.0f, -3.59f, -8.0f, -8.0f)
            reflectiveCurveToRelative(3.59f, -8.0f, 8.0f, -8.0f)
            reflectiveCurveToRelative(8.0f, 3.59f, 8.0f, 8.0f)
            reflectiveCurveToRelative(-3.59f, 8.0f, -8.0f, 8.0f)
            close()
        }
    }.also { _removeCircleOutline = it }

private var _saveAlt: ImageVector? = null
val AppIcons.SaveAlt: ImageVector
    get() = _saveAlt ?: buildAppIcon("filled.SaveAlt") {
        appPath {
            moveTo(19.0f, 12.0f)
            verticalLineToRelative(7.0f)
            lineTo(5.0f, 19.0f)
            verticalLineToRelative(-7.0f)
            lineTo(3.0f, 12.0f)
            verticalLineToRelative(7.0f)
            curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(14.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            verticalLineToRelative(-7.0f)
            horizontalLineToRelative(-2.0f)
            close()
            moveTo(13.0f, 12.67f)
            lineToRelative(2.59f, -2.58f)
            lineTo(17.0f, 11.5f)
            lineToRelative(-5.0f, 5.0f)
            lineToRelative(-5.0f, -5.0f)
            lineToRelative(1.41f, -1.41f)
            lineTo(11.0f, 12.67f)
            lineTo(11.0f, 3.0f)
            horizontalLineToRelative(2.0f)
            close()
        }
    }.also { _saveAlt = it }

private var _schedule: ImageVector? = null
val AppIcons.Schedule: ImageVector
    get() = _schedule ?: buildAppIcon("filled.Schedule") {
        appPath {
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
        appPath {
            moveTo(12.5f, 7.0f)
            horizontalLineTo(11.0f)
            verticalLineToRelative(6.0f)
            lineToRelative(5.25f, 3.15f)
            lineToRelative(0.75f, -1.23f)
            lineToRelative(-4.5f, -2.67f)
            close()
        }
    }.also { _schedule = it }

private var _science: ImageVector? = null
val AppIcons.Science: ImageVector
    get() = _science ?: buildAppIcon("filled.Science") {
        appPath {
            moveTo(19.8f, 18.4f)
            lineTo(14.0f, 10.67f)
            verticalLineTo(6.5f)
            lineToRelative(1.35f, -1.69f)
            curveTo(15.61f, 4.48f, 15.38f, 4.0f, 14.96f, 4.0f)
            horizontalLineTo(9.04f)
            curveTo(8.62f, 4.0f, 8.39f, 4.48f, 8.65f, 4.81f)
            lineTo(10.0f, 6.5f)
            verticalLineToRelative(4.17f)
            lineTo(4.2f, 18.4f)
            curveTo(3.71f, 19.06f, 4.18f, 20.0f, 5.0f, 20.0f)
            horizontalLineToRelative(14.0f)
            curveTo(19.82f, 20.0f, 20.29f, 19.06f, 19.8f, 18.4f)
            close()
        }
    }.also { _science = it }

private var _shield: ImageVector? = null
val AppIcons.Shield: ImageVector
    get() = _shield ?: buildAppIcon("filled.Shield") {
        appPath {
            moveTo(12.0f, 1.0f)
            lineTo(3.0f, 5.0f)
            verticalLineToRelative(6.0f)
            curveToRelative(0.0f, 5.55f, 3.84f, 10.74f, 9.0f, 12.0f)
            curveToRelative(5.16f, -1.26f, 9.0f, -6.45f, 9.0f, -12.0f)
            verticalLineTo(5.0f)
            lineToRelative(-9.0f, -4.0f)
            close()
        }
    }.also { _shield = it }

private var _sync: ImageVector? = null
val AppIcons.Sync: ImageVector
    get() = _sync ?: buildAppIcon("filled.Sync") {
        appPath {
            moveTo(12.0f, 4.0f)
            lineTo(12.0f, 1.0f)
            lineTo(8.0f, 5.0f)
            lineToRelative(4.0f, 4.0f)
            lineTo(12.0f, 6.0f)
            curveToRelative(3.31f, 0.0f, 6.0f, 2.69f, 6.0f, 6.0f)
            curveToRelative(0.0f, 1.01f, -0.25f, 1.97f, -0.7f, 2.8f)
            lineToRelative(1.46f, 1.46f)
            curveTo(19.54f, 15.03f, 20.0f, 13.57f, 20.0f, 12.0f)
            curveToRelative(0.0f, -4.42f, -3.58f, -8.0f, -8.0f, -8.0f)
            close()
            moveTo(12.0f, 18.0f)
            curveToRelative(-3.31f, 0.0f, -6.0f, -2.69f, -6.0f, -6.0f)
            curveToRelative(0.0f, -1.01f, 0.25f, -1.97f, 0.7f, -2.8f)
            lineTo(5.24f, 7.74f)
            curveTo(4.46f, 8.97f, 4.0f, 10.43f, 4.0f, 12.0f)
            curveToRelative(0.0f, 4.42f, 3.58f, 8.0f, 8.0f, 8.0f)
            verticalLineToRelative(3.0f)
            lineToRelative(4.0f, -4.0f)
            lineToRelative(-4.0f, -4.0f)
            verticalLineToRelative(3.0f)
            close()
        }
    }.also { _sync = it }

private var _print: ImageVector? = null
val AppIcons.Print: ImageVector
    get() = _print ?: buildAppIcon("filled.Print") {
        appPath {
            moveTo(19.0f, 8.0f)
            horizontalLineTo(5.0f)
            curveToRelative(-1.66f, 0.0f, -3.0f, 1.34f, -3.0f, 3.0f)
            verticalLineToRelative(6.0f)
            horizontalLineToRelative(4.0f)
            verticalLineToRelative(4.0f)
            horizontalLineToRelative(12.0f)
            verticalLineToRelative(-4.0f)
            horizontalLineToRelative(4.0f)
            verticalLineToRelative(-6.0f)
            curveToRelative(0.0f, -1.66f, -1.34f, -3.0f, -3.0f, -3.0f)
            close()
            moveTo(16.0f, 19.0f)
            horizontalLineTo(8.0f)
            verticalLineToRelative(-5.0f)
            horizontalLineToRelative(8.0f)
            verticalLineToRelative(5.0f)
            close()
            moveTo(19.0f, 12.0f)
            curveToRelative(-0.55f, 0.0f, -1.0f, -0.45f, -1.0f, -1.0f)
            reflectiveCurveToRelative(0.45f, -1.0f, 1.0f, -1.0f)
            reflectiveCurveToRelative(1.0f, 0.45f, 1.0f, 1.0f)
            reflectiveCurveToRelative(-0.45f, 1.0f, -1.0f, 1.0f)
            close()
            moveTo(18.0f, 3.0f)
            horizontalLineTo(6.0f)
            verticalLineToRelative(4.0f)
            horizontalLineToRelative(12.0f)
            verticalLineTo(3.0f)
            close()
        }
    }.also { _print = it }

private var _computer: ImageVector? = null
val AppIcons.Computer: ImageVector
    get() = _computer ?: buildAppIcon("filled.Computer") {
        appPath {
            moveTo(20.0f, 18.0f)
            curveToRelative(1.1f, 0.0f, 1.99f, -0.9f, 1.99f, -2.0f)
            lineTo(22.0f, 6.0f)
            curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
            horizontalLineTo(4.0f)
            curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
            verticalLineToRelative(10.0f)
            curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
            horizontalLineTo(0.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(24.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(-4.0f)
            close()
            moveTo(4.0f, 6.0f)
            horizontalLineToRelative(16.0f)
            verticalLineToRelative(10.0f)
            horizontalLineTo(4.0f)
            verticalLineTo(6.0f)
            close()
        }
    }.also { _computer = it }
