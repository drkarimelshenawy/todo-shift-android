package com.exmore.app.v11

/** Only visual choices belong to an identity. Language, navigation, layout, motion and
 * workplace/shift colors remain shared, so changing the identity never changes behavior. */
data class NeoThemeVisuals(
    val brightness: NeoBrightness,
    val palette: NeoPalette,
    val accentHex: String,
    val intensity: Float,
    val cardStyle: NeoCardStyle,
    val cornerRadius: Int,
    val glass: Boolean,
    val glow: Boolean,
    val typeface: NeoTypeface,
    val iconStyle: NeoIconStyle,
    val background: NeoBackground,
    val imageTheme: NeoImageTheme,
    val customImageFile: String,
    val imagePositionX: Float,
    val imagePositionY: Float,
    val imageDim: Float,
    val cardOpacity: Float,
    val glassStrength: Float,
    val showEffects: Boolean,
    val todayColor: String,
) {
    fun applyTo(p: NeoAppearance) = p.copy(
        brightness=brightness, palette=palette, accentHex=accentHex, intensity=intensity,
        cardStyle=cardStyle, cornerRadius=cornerRadius, glass=glass, glow=glow,
        typeface=typeface, iconStyle=iconStyle, background=background, imageTheme=imageTheme,
        customImageFile=customImageFile, imagePositionX=imagePositionX, imagePositionY=imagePositionY,
        imageDim=imageDim, cardOpacity=cardOpacity, glassStrength=glassStrength,
        showEffects=showEffects, todayColor=todayColor,
    )
    companion object {
        val keys = listOf("brightness","palette","accentHex","intensity","cardStyle","cornerRadius",
            "glass","glow","typeface","iconStyle","background","imageTheme","customImageFile",
            "imagePositionX","imagePositionY","imageDim","cardOpacity","glassStrength","showEffects","todayColor")
        fun from(p: NeoAppearance) = NeoThemeVisuals(p.brightness,p.palette,p.accentHex,p.intensity,
            p.cardStyle,p.cornerRadius,p.glass,p.glow,p.typeface,p.iconStyle,p.background,p.imageTheme,
            p.customImageFile,p.imagePositionX,p.imagePositionY,p.imageDim,p.cardOpacity,p.glassStrength,
            p.showEffects,p.todayColor)
    }
}

fun neoThemeDefaults(theme: NeoInterfaceTheme): NeoAppearance = when(theme) {
    NeoInterfaceTheme.LEGACY -> NeoAppearance()
    NeoInterfaceTheme.MONO -> NeoAppearance(interfaceTheme=theme, palette=NeoPalette.MONOCHROME,
        cardStyle=NeoCardStyle.OUTLINED, cornerRadius=10, cardOpacity=1f,
        iconStyle=NeoIconStyle.OUTLINED, todayColor="#77818C")
    NeoInterfaceTheme.MIDNIGHT_GLASS -> NeoAppearance(interfaceTheme=theme, palette=NeoPalette.MIDNIGHT_BLUE,
        cardStyle=NeoCardStyle.LAYERED, cornerRadius=18, glass=true, glow=true,
        background=NeoBackground.GRADIENT, cardOpacity=.92f, glassStrength=.34f,
        showEffects=true, todayColor="#639CFF")
}

fun NeoAppearance.withInterfaceTheme(theme: NeoInterfaceTheme): NeoAppearance {
    if (theme == interfaceTheme) return this
    val snapshots = themeVisuals + (interfaceTheme to NeoThemeVisuals.from(this))
    val visual = snapshots[theme] ?: NeoThemeVisuals.from(neoThemeDefaults(theme))
    return visual.applyTo(copy(interfaceTheme=theme, themeVisuals=snapshots - theme))
}

fun NeoAppearance.themeImageFiles(): List<String> =
    (listOf(customImageFile) + themeVisuals.values.map { it.customImageFile }).filter { it.isNotBlank() }.distinct()
