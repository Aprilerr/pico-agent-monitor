package com.pico.agentmonitor.content

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces

/**
 * Vision Pro inspired specular translucent glass tokens (Light Frosted & Dark Smoked)
 * per SpatialUI text-and-colors.md.
 */
object AppColors {
    val appleGreen = Color( // design-style: fixed-figma-color figma-v2 appleGreen=#30D158
        red = 48 / 255f,
        green = 209 / 255f,
        blue = 88 / 255f,
        alpha = 255 / 255f,
        colorSpace = ColorSpaces.DisplayP3,
    )

    val appleBlue = Color( // design-style: fixed-figma-color figma-v2 appleBlue=#0A84FF
        red = 10 / 255f,
        green = 132 / 255f,
        blue = 255 / 255f,
        alpha = 255 / 255f,
        colorSpace = ColorSpaces.DisplayP3,
    )

    val appleAmber = Color( // design-style: fixed-figma-color figma-v2 appleAmber=#FF9F0A
        red = 255 / 255f,
        green = 159 / 255f,
        blue = 10 / 255f,
        alpha = 255 / 255f,
        colorSpace = ColorSpaces.DisplayP3,
    )

    // Light Vision Pro Glass (true translucent frosted white gradient)
    val lightGlassTop = Color( // design-style: fixed-figma-color visionpro lightGlassTop=#FFFFFF75
        red = 255 / 255f,
        green = 255 / 255f,
        blue = 255 / 255f,
        alpha = 118 / 255f,
        colorSpace = ColorSpaces.DisplayP3,
    )

    val lightGlassBottom = Color( // design-style: fixed-figma-color visionpro lightGlassBottom=#E8EEF847
        red = 232 / 255f,
        green = 238 / 255f,
        blue = 248 / 255f,
        alpha = 72 / 255f,
        colorSpace = ColorSpaces.DisplayP3,
    )

    val lightSpecularTop = Color( // design-style: fixed-figma-color visionpro lightSpecularTop=#FFFFFFCC
        red = 255 / 255f,
        green = 255 / 255f,
        blue = 255 / 255f,
        alpha = 204 / 255f,
        colorSpace = ColorSpaces.DisplayP3,
    )

    val lightSpecularBottom = Color( // design-style: fixed-figma-color visionpro lightSpecularBottom=#FFFFFF40
        red = 255 / 255f,
        green = 255 / 255f,
        blue = 255 / 255f,
        alpha = 64 / 255f,
        colorSpace = ColorSpaces.DisplayP3,
    )

    val lightGlassPill = Color( // design-style: fixed-figma-color visionpro lightGlassPill=#0F172A1C
        red = 15 / 255f,
        green = 23 / 255f,
        blue = 42 / 255f,
        alpha = 28 / 255f,
        colorSpace = ColorSpaces.DisplayP3,
    )

    val lightTextPrimary = Color( // design-style: fixed-figma-color visionpro lightTextPrimary=#0F172A
        red = 15 / 255f,
        green = 23 / 255f,
        blue = 42 / 255f,
        alpha = 255 / 255f,
        colorSpace = ColorSpaces.DisplayP3,
    )

    val lightTextSecondary = Color( // design-style: fixed-figma-color visionpro lightTextSecondary=#1E293B
        red = 30 / 255f,
        green = 41 / 255f,
        blue = 59 / 255f,
        alpha = 235 / 255f,
        colorSpace = ColorSpaces.DisplayP3,
    )

    val lightTextTertiary = Color( // design-style: fixed-figma-color visionpro lightTextTertiary=#334155
        red = 51 / 255f,
        green = 65 / 255f,
        blue = 85 / 255f,
        alpha = 220 / 255f,
        colorSpace = ColorSpaces.DisplayP3,
    )

    // Dark Vision Pro Glass (true translucent smoked dark glass gradient)
    val darkGlassTop = Color( // design-style: fixed-figma-color visionpro darkGlassTop=#1E263894
        red = 30 / 255f,
        green = 38 / 255f,
        blue = 56 / 255f,
        alpha = 148 / 255f,
        colorSpace = ColorSpaces.DisplayP3,
    )

    val darkGlassBottom = Color( // design-style: fixed-figma-color visionpro darkGlassBottom=#0E13206E
        red = 14 / 255f,
        green = 19 / 255f,
        blue = 32 / 255f,
        alpha = 110 / 255f,
        colorSpace = ColorSpaces.DisplayP3,
    )

    val darkSpecularTop = Color( // design-style: fixed-figma-color visionpro darkSpecularTop=#FFFFFF66
        red = 255 / 255f,
        green = 255 / 255f,
        blue = 255 / 255f,
        alpha = 102 / 255f,
        colorSpace = ColorSpaces.DisplayP3,
    )

    val darkSpecularBottom = Color( // design-style: fixed-figma-color visionpro darkSpecularBottom=#FFFFFF1A
        red = 255 / 255f,
        green = 255 / 255f,
        blue = 255 / 255f,
        alpha = 26 / 255f,
        colorSpace = ColorSpaces.DisplayP3,
    )

    val darkGlassPill = Color( // design-style: fixed-figma-color visionpro darkGlassPill=#FFFFFF24
        red = 255 / 255f,
        green = 255 / 255f,
        blue = 255 / 255f,
        alpha = 36 / 255f,
        colorSpace = ColorSpaces.DisplayP3,
    )

    val darkTextPrimary = Color( // design-style: fixed-figma-color visionpro darkTextPrimary=#F8FAFC
        red = 248 / 255f,
        green = 250 / 255f,
        blue = 252 / 255f,
        alpha = 255 / 255f,
        colorSpace = ColorSpaces.DisplayP3,
    )

    val darkTextSecondary = Color( // design-style: fixed-figma-color visionpro darkTextSecondary=#E2E8F0
        red = 226 / 255f,
        green = 232 / 255f,
        blue = 240 / 255f,
        alpha = 240 / 255f,
        colorSpace = ColorSpaces.DisplayP3,
    )

    val darkTextTertiary = Color( // design-style: fixed-figma-color visionpro darkTextTertiary=#94A3B8
        red = 148 / 255f,
        green = 163 / 255f,
        blue = 184 / 255f,
        alpha = 230 / 255f,
        colorSpace = ColorSpaces.DisplayP3,
    )

    val dotBorderLight = Color( // design-style: fixed-figma-color visionpro dotBorderLight=#FFFFFFD9
        red = 255 / 255f,
        green = 255 / 255f,
        blue = 255 / 255f,
        alpha = 217 / 255f,
        colorSpace = ColorSpaces.DisplayP3,
    )

    val dotBorderDark = Color( // design-style: fixed-figma-color visionpro dotBorderDark=#0B1020D9
        red = 11 / 255f,
        green = 16 / 255f,
        blue = 32 / 255f,
        alpha = 217 / 255f,
        colorSpace = ColorSpaces.DisplayP3,
    )
}
