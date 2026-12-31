// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
// Based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Line icons for the NestPilot UI, 24 x 24 viewport. */
object PilotIcons {
    private fun line(name: String, vararg paths: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            paths.forEach { d ->
                addPath(
                    pathData = addPathNodes(d),
                    fill = null,
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = 1.8f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    val Menu = line("Menu", "M4 7h16M4 12h16M4 17h11")
    val Edit = line("Edit", "M4 20h4L19 9a2.1 2.1 0 0 0-3-3L5 16v4Z m14 6 3 3")
    val Plus = line("Plus", "M12 5v14M5 12h14")
    val Mic = line("Mic", "M12.0,3.5 H12.0 A3.0,3.0 0 0 1 15.0,6.5 V11.5 A3.0,3.0 0 0 1 12.0,14.5 H12.0 A3.0,3.0 0 0 1 9.0,11.5 V6.5 A3.0,3.0 0 0 1 12.0,3.5 Z M5.5 11.5a6.5 6.5 0 0 0 13 0M12 18v3M8 21h8")
    val ArrowUp = line("ArrowUp", "M12 19V5M6 11l6-6 6 6")
    val ChevronDown = line("ChevronDown", "m6 9 6 6 6-6")
    val ChevronRight = line("ChevronRight", "m9 6 6 6-6 6")
    val ChevronLeft = line("ChevronLeft", "m15 6-6 6 6 6")
    val ChevronUp = line("ChevronUp", "m6 15 6-6 6 6")
    val Sparkle = line("Sparkle", "M12 3.5c.6 3.7 1.8 5 5.5 5.5-3.7.6-4.9 1.8-5.5 5.5-.6-3.7-1.8-4.9-5.5-5.5 3.7-.5 4.9-1.8 5.5-5.5Z M18.5 14.5c.25 1.55.8 2.1 2.35 2.35-1.55.25-2.1.8-2.35 2.35-.25-1.55-.8-2.1-2.35-2.35 1.55-.25 2.1-.8 2.35-2.35ZM5.5 15.5c.2 1.15.6 1.55 1.75 1.75-1.15.2-1.55.6-1.75 1.75-.2-1.15-.6-1.55-1.75-1.75 1.15-.2 1.55-.6 1.75-1.75Z")
    val Phone = line("Phone", "M9.6,2.5 H14.4 A2.6,2.6 0 0 1 17.0,5.1 V18.9 A2.6,2.6 0 0 1 14.4,21.5 H9.6 A2.6,2.6 0 0 1 7.0,18.9 V5.1 A2.6,2.6 0 0 1 9.6,2.5 Z M10.5 5h3M10.5 18.6h3")
    val Power = line("Power", "M12 2.5v9M6.4 6.4a8 8 0 1 0 11.2 0")
    val Cart = line("Cart", "M3.5 4h2.2l2.1 10.1h9.8l1.8-7.2H6.4 M7.9,19.0 a1.4,1.4 0 1 0 2.8,0 a1.4,1.4 0 1 0 -2.8,0 Z M15.6,19.0 a1.4,1.4 0 1 0 2.8,0 a1.4,1.4 0 1 0 -2.8,0 Z")
    val Sliders = line("Sliders", "M4 7h9M17 7h3M4 17h3M11 17h9 M13.0,7.0 a2.0,2.0 0 1 0 4.0,0 a2.0,2.0 0 1 0 -4.0,0 Z M7.0,17.0 a2.0,2.0 0 1 0 4.0,0 a2.0,2.0 0 1 0 -4.0,0 Z")
    val Clock = line("Clock", "M3.5,12.0 a8.5,8.5 0 1 0 17.0,0 a8.5,8.5 0 1 0 -17.0,0 Z M12 7v5.2l3 1.8")
    val Pause = line("Pause", "M8.0,5.0 H9.5 A1.0,1.0 0 0 1 10.5,6.0 V18.0 A1.0,1.0 0 0 1 9.5,19.0 H8.0 A1.0,1.0 0 0 1 7.0,18.0 V6.0 A1.0,1.0 0 0 1 8.0,5.0 Z M14.5,5.0 H16.0 A1.0,1.0 0 0 1 17.0,6.0 V18.0 A1.0,1.0 0 0 1 16.0,19.0 H14.5 A1.0,1.0 0 0 1 13.5,18.0 V6.0 A1.0,1.0 0 0 1 14.5,5.0 Z")
    val Stop = line("Stop", "M8.7,6.5 H15.3 A2.2,2.2 0 0 1 17.5,8.7 V15.3 A2.2,2.2 0 0 1 15.3,17.5 H8.7 A2.2,2.2 0 0 1 6.5,15.3 V8.7 A2.2,2.2 0 0 1 8.7,6.5 Z")
    val Check = line("Check", "m5 12.5 4.4 4.4L19 6.8")
    val Shield = line("Shield", "M12 3.2 19 6v5.4c0 4.1-2.8 7.5-7 9.4-4.2-1.9-7-5.3-7-9.4V6l7-2.8Z m9 12 2.1 2.1 4-4.2")
    val Lock = line("Lock", "M8.0,10.0 H16.0 A3.0,3.0 0 0 1 19.0,13.0 V17.0 A3.0,3.0 0 0 1 16.0,20.0 H8.0 A3.0,3.0 0 0 1 5.0,17.0 V13.0 A3.0,3.0 0 0 1 8.0,10.0 Z M8.5 10V7.8a3.5 3.5 0 0 1 7 0V10M12 14v2")
    val Home = line("Home", "m3.5 11 8.5-7 8.5 7 M5.5 9.5V20h13V9.5M10 20v-5h4v5")
    val Bag = line("Bag", "M6 8h12l1 12H5L6 8Z M9 8V6a3 3 0 0 1 6 0v2")
    val Play = line("Play", "m8 5 10.5 7L8 19V5Z")
    val Bell = line("Bell", "M6 16.5h12l-1.4-2.1V10a4.6 4.6 0 0 0-9.2 0v4.4L6 16.5Z M10 19a2 2 0 0 0 4 0")
    val Layers = line("Layers", "m12 3 9 5-9 5-9-5 9-5Z m3 12 9 5 9-5M3 16l9 5 9-5")
    val Image = line("Image", "M6.5,4.5 H17.5 A3.0,3.0 0 0 1 20.5,7.5 V16.5 A3.0,3.0 0 0 1 17.5,19.5 H6.5 A3.0,3.0 0 0 1 3.5,16.5 V7.5 A3.0,3.0 0 0 1 6.5,4.5 Z M7.2,9.5 a1.3,1.3 0 1 0 2.6,0 a1.3,1.3 0 1 0 -2.6,0 Z m4.5 17 4.8-4.7 3.1 3 2.4-2.3 4.7 4.3")
    val Cloud = line("Cloud", "M7 18.5h10a3.6 3.6 0 0 0 .6-7.15 5.6 5.6 0 0 0-10.9-1.3A4.3 4.3 0 0 0 7 18.5Z")
    val Download = line("Download", "M12 4v10.5M7.6 10.3 12 14.7l4.4-4.4M5 19.5h14")
    val Link = line("Link", "M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1.2 1.2M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1.2-1.2")
    val Refresh = line("Refresh", "M20 11a8 8 0 0 0-14.7-3M4 4v4h4M4 13a8 8 0 0 0 14.7 3M20 20v-4h-4")
    val Search = line("Search", "M4.200000000000001,10.8 a6.6,6.6 0 1 0 13.2,0 a6.6,6.6 0 1 0 -13.2,0 Z m16 16 4.4 4.4")
    val Eye = line("Eye", "M2.6 12S6.1 5.9 12 5.9 21.4 12 21.4 12 17.9 18.1 12 18.1 2.6 12 2.6 12Z M9.3,12.0 a2.7,2.7 0 1 0 5.4,0 a2.7,2.7 0 1 0 -5.4,0 Z")
    val Wifi = line("Wifi", "M2.5 8.5a14 14 0 0 1 19 0M6 12a9 9 0 0 1 12 0M9.3 15.4a4 4 0 0 1 5.4 0 M10.9,18.7 a1.1,1.1 0 1 0 2.2,0 a1.1,1.1 0 1 0 -2.2,0 Z")
    val Camera = line("Camera", "M4 8.5h3l1.5-2h7L17 8.5h3v11H4v-11Z M9.2,14.0 a2.8,2.8 0 1 0 5.6,0 a2.8,2.8 0 1 0 -5.6,0 Z")
    val File = line("File", "M7 3.5h7l4 4V20.5H7V3.5Z M14 3.5V7.5h4")
    val Delete = line("Delete", "M5 7h14M9 7V4.5h6V7M7 7l1 13h8l1-13M10 11v6M14 11v6")
    val Copy = line("Copy", "M9 9h10v10H9V9Z M5 15V5h10")
    val Volume = line("Volume", "M4 9.5h3.5L12 5.5v13l-4.5-4H4v-5Z M15 9a4 4 0 0 1 0 6 M17.5 6.5a7.5 7.5 0 0 1 0 11")
    val Branch = line("Branch", "M8 10.5 16 6.5M8 13.5 16 17.5 M6.0,14.0 a2.0,2.0 0 1 0 4.0,0 a2.0,2.0 0 1 0 -4.0,0 Z M16.0,8.5 a2.0,2.0 0 1 0 4.0,0 a2.0,2.0 0 1 0 -4.0,0 Z M16.0,16.0 a2.0,2.0 0 1 0 4.0,0 a2.0,2.0 0 1 0 -4.0,0 Z")
    val Chart = line("Chart", "M4 19.5h16M5.5 15.5l4-4.5 3.5 3 5-7")
    val Close = line("Close", "M6 6l12 12M18 6 6 18")
    val Globe = line("Globe", "M12.0,3.0 a9.0,9.0 0 1 0 0.0,18.0 a9.0,9.0 0 1 0 0.0,-18.0 Z M3 12h18M12 3c2.5 2.4 3.8 5.4 3.8 9s-1.3 6.6-3.8 9c-2.5-2.4-3.8-5.4-3.8-9S9.5 5.4 12 3Z")
}
