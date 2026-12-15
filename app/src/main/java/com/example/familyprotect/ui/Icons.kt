package com.example.familyprotect.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

// Line icons on a 24 grid, 2px stroke, round caps. Tinted by Icon(tint = ...).
private fun circle(cx: Float, cy: Float, r: Float) =
    "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0"

private fun rect(x: Float, y: Float, w: Float, h: Float, r: Float) =
    "M${x + r} ${y}h${w - 2 * r}a$r $r 0 0 1 $r ${r}v${h - 2 * r}a$r $r 0 0 1 -$r ${r}h${-(w - 2 * r)}a$r $r 0 0 1 -$r -${r}v${-(h - 2 * r)}a$r $r 0 0 1 $r -${r}z"

private fun lineW(name: String, strokeWidth: Float, vararg paths: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        paths.forEach {
            addPath(
                pathData = addPathNodes(it),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = strokeWidth,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()

private fun line(name: String, vararg paths: String): ImageVector =
    lineW(name, 2f, *paths)

private fun solid(name: String, path: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        addPath(pathData = addPathNodes(path), fill = SolidColor(Color.Black))
    }.build()

object FpIcons {
    val ShieldFill = solid("shieldFill", "M12 22.5s8.5-4.2 8.5-10.6V4.6L12 1.5 3.5 4.6v7.3C3.5 18.3 12 22.5 12 22.5z")
    val ShieldOk = line("shieldOk", "M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z", "m9 12 2 2 4-4")
    val Bell = line("bell", "M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9", "M10.3 21a1.94 1.94 0 0 0 3.4 0")
    val Gear = line("gear", "M12.22 2h-.44a2 2 0 0 0-2 2v.18a2 2 0 0 1-1 1.73l-.43.25a2 2 0 0 1-2 0l-.15-.08a2 2 0 0 0-2.73.73l-.22.38a2 2 0 0 0 .73 2.73l.15.1a2 2 0 0 1 1 1.72v.51a2 2 0 0 1-1 1.74l-.15.09a2 2 0 0 0-.73 2.73l.22.38a2 2 0 0 0 2.73.73l.15-.08a2 2 0 0 1 2 0l.43.25a2 2 0 0 1 1 1.73V20a2 2 0 0 0 2 2h.44a2 2 0 0 0 2-2v-.18a2 2 0 0 1 1-1.73l.43-.25a2 2 0 0 1 2 0l.15.08a2 2 0 0 0 2.73-.73l.22-.39a2 2 0 0 0-.73-2.73l-.15-.08a2 2 0 0 1-1-1.74v-.5a2 2 0 0 1 1-1.74l.15-.09a2 2 0 0 0 .73-2.73l-.22-.38a2 2 0 0 0-2.73-.73l-.15.08a2 2 0 0 1-2 0l-.43-.25a2 2 0 0 1-1-1.73V4a2 2 0 0 0-2-2z", circle(12f, 12f, 3f))
    val Globe = line("globe", circle(12f, 12f, 10f), "M2 12h20", "M12 2a15.3 15.3 0 0 1 4 10 15.3 15.3 0 0 1-4 10 15.3 15.3 0 0 1-4-10 15.3 15.3 0 0 1 4-10z")
    val Info = line("info", circle(12f, 12f, 10f), "M12 16v-4", "M12 8h.01")
    val Book = line("book", "M4 19.5v-15A2.5 2.5 0 0 1 6.5 2H20v20H6.5a2.5 2.5 0 0 1 0-5H20")
    val Lock = line("lock", rect(3f, 11f, 18f, 11f, 2f), "M7 11V7a5 5 0 0 1 10 0v4")
    val Clock = line("clock", circle(12f, 12f, 10f), "M12 6v6l4 2")
    val User = line("user", circle(12f, 8f, 4f), "M4 21v-1a6 6 0 0 1 6-6h4a6 6 0 0 1 6 6v1")
    val Home = line("home", "M3 10.5 12 3l9 7.5V20a1 1 0 0 1-1 1h-5v-6h-6v6H4a1 1 0 0 1-1-1z")
    val Chart = line("chart", "M3 3v18h18", "M8 17v-5", "M13 17V8", "M18 17v-8")
    val Users = line("users", circle(9f, 7f, 4f), "M3 21v-2a4 4 0 0 1 4-4h4a4 4 0 0 1 4 4v2", "M16 3.13a4 4 0 0 1 0 7.75", "M21 21v-2a4 4 0 0 0-3-3.85")
    val Phone = line("phone", "M22 16.92v3a2 2 0 0 1-2.18 2 19.79 19.79 0 0 1-8.63-3.07 19.5 19.5 0 0 1-6-6 19.79 19.79 0 0 1-3.07-8.67A2 2 0 0 1 4.11 2h3a2 2 0 0 1 2 1.72c.13.96.36 1.9.7 2.81a2 2 0 0 1-.45 2.11L8.09 9.91a16 16 0 0 0 6 6l1.27-1.27a2 2 0 0 1 2.11-.45c.91.34 1.85.57 2.81.7A2 2 0 0 1 22 16.92z")
    val PhoneOff = line("phoneOff", "M10.68 13.31a16 16 0 0 0 3.41 2.6l1.27-1.27a2 2 0 0 1 2.11-.45c.91.34 1.85.57 2.81.7a2 2 0 0 1 1.72 2v3a2 2 0 0 1-2.18 2 19.79 19.79 0 0 1-8.63-3.07 19.42 19.42 0 0 1-3.33-2.67m-2.67-3.34a19.79 19.79 0 0 1-3.07-8.63A2 2 0 0 1 4.11 2h3a2 2 0 0 1 2 1.72c.13.96.36 1.9.7 2.81a2 2 0 0 1-.45 2.11L8.09 9.91", "M22 2 2 22")
    val Shield = line("shield", "M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z", "m9 12 2 2 4-4")
    val Unlink = line("unlink", "m18.84 12.25 1.72-1.71a5 5 0 0 0-7.07-7.07l-1.72 1.71", "m5.17 11.75-1.71 1.71a5 5 0 0 0 7.07 7.07l1.71-1.71", "M8 2v3M2 8h3M16 19v3M19 16h3")
    val Package = line("pkg", "M21 8 12 3 3 8v8l9 5 9-5z", "m3 8 9 5 9-5", "M12 13v8")
    val Alert = line("alert", "M10.29 3.86 1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z", "M12 9v4M12 17h.01")
    val Check = line("check", "M20 6 9 17l-5-5")
    val Chevron = line("chev", "m9 18 6-6-6-6")
    val Back = line("back", "m15 18-6-6 6-6")
    val Bluetooth = line("bt", "m7 7 10 10-5 5V2l5 5L7 17")
    val Eye = line("eye", "M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7-10-7-10-7z", circle(12f, 12f, 3f))
    val EyeOff = line("eyeOff", "M2 12s3.5-7 10-7c2 0 3.8.7 5.2 1.6M22 12s-3.5 7-10 7c-2 0-3.8-.7-5.2-1.6", "M3 3l18 18")
    val Bank = line("bank", "M3 21h18", "M5 17v-6M9.5 17v-6M14.5 17v-6M19 17v-6", "M12 3 21 8H3z")
    val Key = line("key", circle(7.5f, 15.5f, 4.5f), "m10.8 12.2 9.7-9.7M16 7l3 3M18.5 4.5l2 2")
    val Message = line("msg", "M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z")
    val Layers = line("layers", "m12 2 10 5-10 5L2 7z", "m2 17 10 5 10-5", "m2 12 10 5 10-5")
    val Hand = line("hand", "M9 11V4.5a1.5 1.5 0 0 1 3 0V10m0-1.5a1.5 1.5 0 0 1 3 0V11m0-1a1.5 1.5 0 0 1 3 0v4a7 7 0 0 1-7 7h-.5a7 7 0 0 1-5.6-2.8L3.6 15a1.5 1.5 0 0 1 2.4-1.8L9 16")
    val Speaker = line("speaker", "M11 5 6 9H2v6h4l5 4z", "M15.5 8.5a5 5 0 0 1 0 7M19 5a10 10 0 0 1 0 14")
    val MicOff = line("micOff", "M2 2l20 20", "M18.9 13.2A7 7 0 0 0 19 12v-2M5 10v2a7 7 0 0 0 12 5", "M15 9.3V5a3 3 0 0 0-5.7-1.3M9 9v3a3 3 0 0 0 5.1 2.1M12 19v3")
    val Keypad = line("keypad", *listOf(6f to 5f, 12f to 5f, 18f to 5f, 6f to 11f, 12f to 11f, 18f to 11f, 6f to 17f, 12f to 17f, 18f to 17f).map { circle(it.first, it.second, 1f) }.toTypedArray())
    val Pause = line("pause", "M8 5v14M16 5v14")
    val Video = line("video", "m22 8-6 4 6 4z", rect(2f, 6f, 14f, 12f, 2f))
    val Plus = line("plus", "M12 5v14M5 12h14")
    val Pulse = line("pulse", "M22 12h-4l-3 9L9 3l-3 9H2")
    val Siren = line("siren", "M7 18v-6a5 5 0 0 1 10 0v6", "M5 21h14v-3H5zM12 2v2M4.2 5.2l1.4 1.4M19.8 5.2l-1.4 1.4")
    val Send = line("send", "m22 2-7 20-4-9-9-4z", "M22 2 11 13")
    val Play = line("play", "m7 4 13 8-13 8z")
    val Edit = line("edit", "M12 20h9", "M16.5 3.5a2.12 2.12 0 0 1 3 3L7 19l-4 1 1-4Z")
    val Trash = line("trash", "M3 6h18", "M8 6V4h8v2", "M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6")
    val ArrowUp = line("arrowUp", "M12 19V5", "m5 12 7-7 7 7")
    val Close = line("close", "M18 6 6 18", "m6 6 12 12")
    val ExternalLink = line("externalLink", "M15 3h6v6", "M10 14 21 3", "M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6")
    val Search = line("search", circle(11f, 11f, 7f), "M20 20l-3.5-3.5")
    val ScanText = lineW(
        "scanText",
        1.85f,
        "M3 7V5a2 2 0 0 1 2-2h2",
        "M17 3h2a2 2 0 0 1 2 2v2",
        "M21 17v2a2 2 0 0 1-2 2h-2",
        "M7 21H5a2 2 0 0 1-2-2v-2",
        "M7 9h10M7 13h7M7 17h4",
    )
    val UserCheck = lineW(
        "userCheck",
        1.85f,
        circle(9f, 7f, 4f),
        "M2 21v-2a4 4 0 0 1 4-4h6a4 4 0 0 1 4 4v2",
        "m16 11 2 2 4-4",
    )
    val Sliders = lineW(
        "sliders",
        1.85f,
        "M4 6h5",
        circle(11f, 6f, 2f),
        "M13 6h7",
        "M4 12h9",
        circle(15f, 12f, 2f),
        "M17 12h3",
        "M4 18h4",
        circle(10f, 18f, 2f),
        "M12 18h8",
    )
    val ListLog = lineW(
        "listLog",
        1.85f,
        "M9 6h11M9 12h11M9 18h11",
        "M4 6h.01M4 12h.01M4 18h.01",
    )
    val Image = lineW(
        "image",
        1.85f,
        rect(3f, 3f, 18f, 18f, 2f),
        circle(9f, 9f, 2f),
        "m21 15-3.086-3.086a2 2 0 0 0-2.828 0L6 21",
    )
    val Clipboard = lineW(
        "clipboard",
        1.85f,
        "M16 4h2a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h2",
        rect(8f, 2f, 8f, 4f, 1f),
        "M9 12h6M9 16h4",
    )
    val LinkChain = lineW(
        "linkChain",
        1.85f,
        "M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71",
        "M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71",
    )
    val PhoneSearch = lineW(
        "phoneSearch",
        1.85f,
        "M13 18.6a14 14 0 0 1-7.6-7.6l1.7-1.7a1.5 1.5 0 0 0 .32-1.57 8.5 8.5 0 0 1-.5-2.1A1.5 1.5 0 0 0 5.44 4H3a1.5 1.5 0 0 0-1.5 1.65A16 16 0 0 0 18.35 22.5 1.5 1.5 0 0 0 20 21v-2.44a1.5 1.5 0 0 0-1.62-1.48 8.5 8.5 0 0 1-2.1-.5 1.5 1.5 0 0 0-1.57.32z",
        circle(16.5f, 7.5f, 3.5f),
        "m19 10 2.5 2.5",
    )
    val LogOut = lineW(
        "logOut",
        1.85f,
        "M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4",
        "M16 17l5-5-5-5",
        "M21 12H9",
    )
    val Smartphone = lineW(
        "smartphone",
        1.85f,
        rect(5f, 2f, 14f, 20f, 2f),
        "M12 18h.01",
    )
    val TextSize = lineW(
        "textSize",
        1.85f,
        "M4 7V5h12v2",
        "M10 5v14",
        "M7 19h6",
        "M14 13h6",
        "M17 13v6",
    )
    val HelpCircle = lineW(
        "helpCircle",
        1.85f,
        circle(12f, 12f, 10f),
        "M9.09 9a3 3 0 0 1 5.83 1c0 2-3 3-3 3",
        "M12 17h.01",
    )
    val RefreshCw = lineW(
        "refreshCw",
        1.85f,
        "M21 12a9 9 0 0 0-9-9 9.75 9.75 0 0 0-6.74 2.74L3 8",
        "M3 3v5h5",
        "M3 12a9 9 0 0 0 9 9 9.75 9.75 0 0 0 6.74-2.74L21 16",
        "M16 16h5v5",
    )
    val Mic = lineW(
        "mic",
        1.85f,
        "M12 2a3 3 0 0 0-3 3v7a3 3 0 0 0 6 0V5a3 3 0 0 0-3-3Z",
        "M19 10v2a7 7 0 0 1-14 0v-2",
        "M12 19v3",
    )
    val QrCode = lineW(
        "qrCode",
        1.85f,
        rect(3f, 3f, 5f, 5f, 1f),
        rect(16f, 3f, 5f, 5f, 1f),
        rect(3f, 16f, 5f, 5f, 1f),
        "M21 16h-3a2 2 0 0 0-2 2v3",
        "M21 21v.01",
        "M12 7v3a2 2 0 0 1-2 2H7",
        "M3 12h.01",
        "M12 3h.01",
        "M12 16v.01",
        "M16 12h1",
        "M21 12v.01",
        "M12 21v-1",
    )
}
