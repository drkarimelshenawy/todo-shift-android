package com.exmore.app.v11.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.exmore.app.v11.*

enum class NeoStudioSection {
    THEMES,
    COLORS,
    BACKGROUND,
    TYPE,
    LAYOUT,
    MOTION,
    CALENDAR,
    PAINT,
    DASHBOARD,
    PROFILES,
    PREFERENCES,
}

@Composable
fun NeoAppearanceStudio(
    onBack: () -> Unit,
    initialSection: NeoStudioSection = NeoStudioSection.THEMES,
) {
    val saved = LocalNeoAppearance.current
    val update = LocalNeoOnChange.current
    var draft by
        rememberSaveable(
            saved,
            stateSaver =
                androidx.compose.runtime.saveable.Saver<NeoAppearance, String>(
                    save = { Neo4AppearanceCodec.encode(it).toString() },
                    restore = { Neo4AppearanceCodec.decode(org.json.JSONObject(it)) },
                ),
        ) {
            mutableStateOf(saved)
        }
    var section by rememberSaveable { mutableStateOf<NeoStudioSection?>(initialSection) }
    // Old saved navigation targets still open the combined section.
    val activeSection = if (section == NeoStudioSection.COLORS) NeoStudioSection.THEMES else section
    var accent by rememberSaveable(saved.accentHex) { mutableStateOf(saved.accentHex) }
    var discard by remember { mutableStateOf(false) }
    var previewVisible by rememberSaveable {mutableStateOf(true)}
    val valid = accent.isEmpty() || accent.matches(Regex("#[0-9a-fA-F]{6}"))
    var pendingLeave by remember { mutableStateOf<(() -> Unit)?>(null) }
    val commitAppearance = LocalNeoAppearanceCommit.current
    val dirty = draft != saved || accent != saved.accentHex
    fun requestLeave(next: () -> Unit) {
        if (dirty) {
            pendingLeave = next
            discard = true
        } else next()
    }
    fun leave() = requestLeave(onBack)
    NeoRegisterLeaveGuard { requestLeave(it) }
    fun apply(next: () -> Unit = {}) {
        if (!valid) return
        if (commitAppearance != null) commitAppearance(draft, next)
        else {
            update(draft)
            next()
        }
    }
    BackHandler { leave() }
    if (discard)
        AlertDialog(
            onDismissRequest = {
                discard = false
                pendingLeave = null
            },
            title = { Text(neoLabel("تجاهل المعاينة؟", "Discard preview changes?")) },
            confirmButton = {
                Column {
                    TextButton(
                        onClick = {
                            draft = saved
                            accent = saved.accentHex
                            discard = false
                            (pendingLeave ?: onBack).invoke()
                            pendingLeave = null
                        }
                    ) {
                        Text(neoLabel("تجاهل", "Discard"))
                    }
                    TextButton(
                        enabled = valid,
                        onClick = {
                            apply {
                                discard = false
                                (pendingLeave ?: onBack).invoke()
                                pendingLeave = null
                            }
                        },
                    ) {
                        Text(neoLabel("تطبيق ومغادرة", "Apply and leave"))
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        discard = false
                        pendingLeave = null
                    }
                ) {
                    Text(neoLabel("متابعة", "Keep editing"))
                }
            },
        )
    Column(Modifier.fillMaxSize()) {
        NeoPageHeader(neoLabel("استوديو المظهر", "Appearance Studio"), { leave() })
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextButton(onClick={previewVisible=!previewVisible}) {Text(if(previewVisible) neoLabel("إخفاء المعاينة","Hide preview") else neoLabel("إظهار المعاينة","Show preview"))}
            if(previewVisible) Neo4ThemePreview(draft, saved.fontScale)
            val sections = listOf(
                    NeoStudioSection.THEMES to studioBilingual("الإضاءة والألوان", "Lighting & Colors"),
                    NeoStudioSection.BACKGROUND to neoLabel("الخلفية", "Background"),
                    NeoStudioSection.TYPE to neoLabel("الخط", "Type"),
                    NeoStudioSection.MOTION to
                        neoLabel("الحركة", "Motion"),
                    NeoStudioSection.PROFILES to
                        neoLabel("المحفوظة", "Saved"),
                )
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                sections.forEach { (id, title) ->
                    FilterChip(selected = activeSection == id, onClick = { section = id }, label = { Text(title) },leadingIcon={Icon(when(id){NeoStudioSection.THEMES->Icons.Rounded.Palette;NeoStudioSection.BACKGROUND->Icons.Rounded.Image;NeoStudioSection.TYPE->Icons.Rounded.TextFields;NeoStudioSection.MOTION->Icons.Rounded.Animation;else->Icons.Rounded.Bookmarks},null,Modifier.size(16.dp))})
                }
            }
            if(activeSection!=NeoStudioSection.PROFILES) TextButton(onClick={draft=resetStudioSection(draft,activeSection ?: NeoStudioSection.THEMES);accent=draft.accentHex}) {Text(neoLabel("استعادة افتراضي القسم","Reset this section"))}
            sections.filter { it.first == activeSection }.forEach { (id, _) ->
                    if (activeSection == id)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            when (id) {
                                NeoStudioSection.THEMES, NeoStudioSection.COLORS -> {
                                    NeoChoice(
                                        neoLabel("ثيم الواجهة", "Interface theme"),
                                        NeoInterfaceTheme.entries,
                                        draft.interfaceTheme,
                                        { identity -> when(identity) {
                                            NeoInterfaceTheme.LEGACY -> neoLabel("ثيمات ExMore الحالية", "Existing ExMore themes")
                                            NeoInterfaceTheme.MONO -> "Mono"
                                            NeoInterfaceTheme.MIDNIGHT_GLASS -> "Midnight Glass"
                                        } },
                                    ) { identity ->
                                        draft = draft.withInterfaceTheme(identity)
                                        accent = draft.accentHex
                                    }
                                    NeoChoice(
                                        studioBilingual("الإضاءة", "Lighting"),
                                        listOf(NeoBrightness.SYSTEM, NeoBrightness.LIGHT, NeoBrightness.DARK, NeoBrightness.AMOLED),
                                        draft.brightness,
                                        { if (draft.interfaceTheme != NeoInterfaceTheme.LEGACY && it == NeoBrightness.DARK) studioBilingual("داكن", "Dark") else studioLightingLabel(it) },
                                        { draft = draft.copy(brightness = it) },
                                    )
                                    if (draft.interfaceTheme == NeoInterfaceTheme.LEGACY && draft.brightness == NeoBrightness.LIGHT) {
                                        NeoChoice(
                                            studioBilingual("ألوان الوضع الفاتح", "Light colors"),
                                            StudioLightColor.entries,
                                            StudioLightColor.fromPalette(draft.palette),
                                            { studioBilingual(it.ar, it.en) },
                                        ) { color ->
                                            draft = draft.copy(
                                                palette = color.palette,
                                                accentHex = "",
                                                background = if (draft.background == NeoBackground.IMAGE) draft.background
                                                    else if (color == StudioLightColor.EYE) NeoBackground.GRADIENT else NeoBackground.CLASSIC,
                                            )
                                            accent = ""
                                        }
                                    }
                                    if (draft.interfaceTheme != NeoInterfaceTheme.LEGACY) {
                                        OutlinedTextField(
                                            value = accent, onValueChange = { value ->
                                                accent = value
                                                if (value.isEmpty() || value.matches(Regex("#[0-9a-fA-F]{6}"))) draft = draft.copy(accentHex = value)
                                            },
                                            label = { Text(neoLabel("لون التمييز (اختياري)", "Accent color (optional)")) },
                                            placeholder = { Text("#639CFF") },
                                            isError = !valid, singleLine = true, modifier = Modifier.fillMaxWidth(),
                                        )
                                        NeoSlider(neoLabel("شدة اللون", "Color intensity"), draft.intensity, 0f..1f) { draft = draft.copy(intensity = it) }
                                    }
                                }
                                NeoStudioSection.BACKGROUND -> {
                                    Neo4BackgroundControls(draft) { draft = it }
                                }
                                NeoStudioSection.TYPE -> {
                                    NeoChoice(
                                        neoLabel("نمط التخطيط", "Layout preset"),
                                        NeoLayoutPreset.entries,
                                        draft.layoutPreset,
                                        { neo4Label(it) },
                                        { draft = draft.withPreset(it) },
                                    )
                                    NeoChoice(
                                        neoLabel("الخط", "Typeface"),
                                        NeoTypeface.entries,
                                        draft.typeface,
                                        { neoEnumLabel(it) },
                                        { draft = draft.copy(typeface = it) },
                                    )
                                    NeoSlider(
                                        neoLabel("حجم الخط", "Text size"),
                                        draft.fontScale,
                                        .85f..1.3f,
                                    ) {
                                        draft = draft.copy(fontScale = it)
                                    }
                                    NeoChoice(
                                        neoLabel("الكثافة", "Density"),
                                        NeoDensity.entries,
                                        draft.density,
                                        { neoEnumLabel(it) },
                                        { draft = draft.copy(density = it) },
                                    )
                                    NeoChoice(
                                        neoLabel("الأسطح", "Surfaces"),
                                        NeoCardStyle.entries,
                                        draft.cardStyle,
                                        { neoEnumLabel(it) },
                                        { draft = draft.copy(cardStyle = it) },
                                    )
                                    NeoSlider(
                                        neoLabel("استدارة الزوايا", "Corner radius"),
                                        draft.cornerRadius.toFloat(),
                                        8f..24f,
                                    ) {
                                        draft = draft.copy(cornerRadius = it.toInt())
                                    }
                                    NeoChoice(
                                        neoLabel("الأيقونات", "Icons"),
                                        NeoIconStyle.entries,
                                        draft.iconStyle,
                                        { neoEnumLabel(it) },
                                        { draft = draft.copy(iconStyle = it) },
                                    )
                                    NeoSwitch(
                                        neoLabel("مؤثرات اختيارية", "Optional visual effects"),
                                        draft.showEffects,
                                    ) {
                                        draft = draft.copy(showEffects = it)
                                    }
                                    NeoSwitch(
                                        neoLabel("أسطح شفافة", "Translucent surfaces"),
                                        draft.glass,
                                    ) {
                                        draft = draft.copy(glass = it)
                                    }
                                    NeoSwitch(neoLabel("ظلال خفيفة", "Soft shadows"), draft.glow) {
                                        draft = draft.copy(glow = it)
                                    }
                                    NeoSwitch(
                                        neoLabel("تفاصيل توضيحية", "Descriptions"),
                                        draft.showDescriptions,
                                    ) {
                                        draft = draft.copy(showDescriptions = it)
                                    }
                                    NeoSwitch(
                                        neoLabel("هوية الرأس", "Header branding"),
                                        draft.showBrand,
                                    ) {
                                        draft = draft.copy(showBrand = it)
                                    }
                                }
                                NeoStudioSection.MOTION -> {
                                    NeoChoice(
                                        neoLabel("الانتقال", "Transition"),
                                        NeoTransition.entries,
                                        draft.transition,
                                        { neoEnumLabel(it) },
                                        {
                                            draft =
                                                draft.copy(
                                                    transition = it,
                                                    optionalTransitions = true,
                                                )
                                        },
                                    )
                                    NeoChoice(
                                        neoLabel("السرعة", "Speed"),
                                        NeoSpeed.entries,
                                        draft.transitionSpeed,
                                        { neoEnumLabel(it) },
                                        { draft = draft.copy(transitionSpeed = it) },
                                    )
                                    NeoSwitch(
                                        neoLabel("تفعيل الانتقالات", "Enable transitions"),
                                        draft.optionalTransitions,
                                    ) {
                                        draft = draft.copy(optionalTransitions = it)
                                    }
                                    NeoChoice(
                                        neoLabel("مستوى الحركة", "Motion level"),
                                        listOf(0, 1, 2),
                                        draft.motion,
                                        {
                                            when (it) {
                                                0 -> neoLabel("بدون", "Off")
                                                1 -> neoLabel("خفيف", "Subtle")
                                                else -> neoLabel("سلس", "Expressive")
                                            }
                                        },
                                        { draft = draft.copy(motion = it) },
                                    )
                                    NeoSwitch(
                                        neoLabel("تقليل الحركة", "Reduce Motion"),
                                        draft.reduceMotion,
                                    ) {
                                        draft = draft.copy(reduceMotion = it)
                                    }
                                    NeoMotionPreview(draft)
                                }
                                NeoStudioSection.PROFILES ->
                                    Neo4ProfilesStudio(draft) { profile ->
                                        val remembered = draft.themeVisuals + (draft.interfaceTheme to NeoThemeVisuals.from(draft))
                                        draft = profile.copy(themeVisuals = (remembered + profile.themeVisuals) - profile.interfaceTheme)
                                        accent = profile.accentHex
                                    }
                                else -> Unit
                            }
                        }
                }
            TextButton(
                onClick = {
                    draft = if (draft.interfaceTheme == NeoInterfaceTheme.LEGACY)
                        NeoAppearance().preservingLocaleOf(saved).copy(themeVisuals=draft.themeVisuals)
                    else NeoThemeVisuals.from(neoThemeDefaults(draft.interfaceTheme)).applyTo(draft)
                    accent = draft.accentHex
                }
            ) {
                Text(neoLabel("معاينة المظهر الافتراضي", "Preview default appearance"))
            }
        }
        Surface {
            Row(
                Modifier.fillMaxWidth().padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        draft = saved
                        accent = saved.accentHex
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(neoLabel("تجاهل", "Discard"))
                }
                Button(
                    enabled = valid && draft != saved,
                    onClick = { apply() },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(neoLabel("تطبيق", "Apply"))
                }
            }
        }
    }
}

private enum class StudioLightColor(val ar: String, val en: String, val palette: NeoPalette) {
    LUXURY("نيو لاكشري", "NeoLuxury", NeoPalette.CHAMPAGNE_GOLD),
    MINIMAL("مينيمال لايت", "Minimal Light", NeoPalette.ARCTIC_WHITE),
    EYE("راحة العين", "Eye Comfort", NeoPalette.NILE_JADE);

    companion object {
        fun fromPalette(palette: NeoPalette) = entries.firstOrNull { it.palette == palette } ?: LUXURY
    }
}

@Composable
private fun studioBilingual(ar: String, en: String): String =
    if (LocalNeoEnglish.current) en else "$ar · \u2066$en\u2069"

@Composable
private fun studioLightingLabel(mode: NeoBrightness): String = when (mode) {
    NeoBrightness.SYSTEM -> studioBilingual("تلقائي", "Auto")
    NeoBrightness.LIGHT -> studioBilingual("فاتح", "Light")
    NeoBrightness.DARK -> studioBilingual("أزرق داكن", "Dark Blue")
    NeoBrightness.AMOLED -> studioBilingual("أسود أموليد", "AMOLED Black")
}

@Composable
fun <T> NeoChoice(
    title: String,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelected: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
        )
        Box(Modifier.widthIn(max = 180.dp)) {
            TextButton(onClick = { expanded = true }, modifier = Modifier.testTag("studio-choice-$title")) {
                if (selected is NeoPalette) PaletteSwatch(selected)
                Text(label(selected), maxLines = 2)
                Icon(Icons.Rounded.KeyboardArrowDown, null)
            }
            NeoLocalizedMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { option ->
                    val icon = when (option) {
                        is NeoCalendarView -> when (option) {
                            NeoCalendarView.MONTH -> Icons.Rounded.CalendarMonth
                            NeoCalendarView.WEEK -> Icons.Rounded.ViewWeek
                            NeoCalendarView.DAY -> Icons.Rounded.Today
                        }
                        is NeoLanguage -> Icons.Rounded.Language
                        is NeoBrightness -> Icons.Rounded.Brightness6
                        is NeoDirection -> Icons.Rounded.SwapHoriz
                        is NeoTypeface -> Icons.Rounded.TextFields
                        is NeoPerformance -> Icons.Rounded.Speed
                        is NeoDensity -> Icons.Rounded.Tune
                        else -> Icons.Rounded.Tune
                    }
                    val optionLabel = label(option)
                    DropdownMenuItem(
                        modifier = Modifier.testTag("studio-option-$title-$optionLabel"),
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (option is NeoPalette) PaletteSwatch(option)
                                Text(optionLabel)
                            }
                        },
                        leadingIcon = if (option is NeoPalette) null else {
                            { Icon(icon, null) }
                        },
                        trailingIcon = if (option == selected) {
                            { Icon(Icons.Rounded.Check, neoLabel("محدد", "Selected"), Modifier.size(18.dp)) }
                        } else null,
                        onClick = {
                            onSelected(option)
                            expanded = false
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PaletteSwatch(palette: NeoPalette) {
    Box(Modifier.size(16.dp).background(neoAccent(palette), androidx.compose.foundation.shape.CircleShape))
    Spacer(Modifier.width(8.dp))
}

@Composable
fun NeoSwitch(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(
                value = checked,
                role = androidx.compose.ui.semantics.Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun NeoSlider(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column {
        Text(title, style = MaterialTheme.typography.labelLarge)
        Slider(value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.testTag("studio-slider-$title"))
    }
}

@Composable
fun neoEnumLabel(value: Any): String =
    when (value) {
        NeoDirection.AUTO -> neoLabel("تلقائي", "Auto")
        NeoDirection.RTL -> neoLabel("يمين إلى يسار", "Right to left")
        NeoDirection.LTR -> neoLabel("يسار إلى يمين", "Left to right")
        NeoTransition.FADE -> neoLabel("تلاشي", "Fade")
        NeoTransition.SLIDE -> neoLabel("انزلاق", "Slide")
        NeoTransition.FLIP -> neoLabel("قلب", "Flip")
        NeoTransition.ZOOM -> neoLabel("تكبير", "Zoom")
        NeoTransition.STACK -> neoLabel("تكديس", "Stack")
        NeoTransition.VERTICAL -> neoLabel("انزلاق رأسي", "Vertical slide")
        NeoSpeed.SLOW -> neoLabel("بطيء", "Slow")
        NeoSpeed.NORMAL -> neoLabel("عادي", "Normal")
        NeoSpeed.FAST -> neoLabel("سريع", "Fast")
        NeoPerformance.AUTO -> neoLabel("تلقائي", "Automatic")
        NeoPerformance.NORMAL -> neoLabel("عادي", "Normal")
        NeoPerformance.LIGHTWEIGHT -> neoLabel("خفيف", "Lightweight")
        NeoTodayStyle.NONE -> neoLabel("بدون", "None")
        NeoTodayStyle.CIRCLE -> neoLabel("دائرة", "Circle")
        NeoTodayStyle.GLOW -> neoLabel("حد مضيء", "Glow outline")
        NeoTodayStyle.PULSE -> neoLabel("نبض", "Pulse")
        NeoTodayStyle.BACKGROUND -> neoLabel("خلفية", "Background")
        NeoTodayStyle.UNDERLINE -> neoLabel("خط سفلي", "Underline")
        NeoTodayStyle.DOTS -> neoLabel("نقاط", "Dots")
        NeoTodayStyle.LABEL -> neoLabel("كلمة اليوم", "Today label")
        NeoCellSize.COMPACT -> neoLabel("صغير", "Compact")
        NeoCellSize.COMFORTABLE -> neoLabel("مريح", "Comfortable")
        NeoCellSize.LARGE -> neoLabel("كبير", "Large")
        NeoBrightness.SYSTEM,
        NeoLanguage.SYSTEM -> neoLabel("حسب النظام", "Follow system")
        NeoBrightness.DARK -> neoLabel("داكن", "Dark")
        NeoBrightness.LIGHT -> neoLabel("فاتح", "Light")
        NeoBrightness.AMOLED -> "AMOLED Black"
        NeoDensity.COMPACT -> neoLabel("مضغوط", "Compact")
        NeoDensity.BALANCED -> neoLabel("متوازن", "Balanced")
        NeoDensity.COMFORTABLE -> neoLabel("مريح", "Comfortable")
        NeoCardStyle.LAYERED -> neoLabel("متعددة الطبقات", "Layered")
        NeoCardStyle.OUTLINED -> neoLabel("بإطار", "Outlined")
        NeoCardStyle.FLAT -> neoLabel("مسطحة", "Flat")
        NeoTypeface.SYSTEM -> neoLabel("Sans • نظام الهاتف", "System Sans")
        NeoTypeface.GEOMETRIC -> neoLabel("Condensed • هندسي", "Geometric Condensed")
        NeoTypeface.EDITORIAL -> neoLabel("Serif • عناوين مميزة", "Editorial Display")
        NeoIconStyle.ROUNDED -> neoLabel("مستديرة", "Rounded")
        NeoIconStyle.OUTLINED -> neoLabel("مفرغة", "Outlined")
        NeoCalendarView.MONTH -> neoLabel("شهر", "Month")
        NeoCalendarView.WEEK -> neoLabel("أسبوع", "Week")
        NeoCalendarView.DAY -> neoLabel("يوم", "Day")
        NeoLanguage.ARABIC -> "العربية"
        NeoLanguage.ENGLISH -> "English"
        NeoTimelineFilter.ALL -> neoLabel("الكل", "All")
        NeoTimelineFilter.CURRENT -> neoLabel("الجارية", "Current")
        NeoTimelineFilter.UPCOMING -> neoLabel("القادمة", "Upcoming")
        NeoTimelineFilter.PAST -> neoLabel("السابقة", "Past")
        NeoPalette.MINT_AURA -> neoLabel("نسيم النعناع", "Mint Aura")
        NeoPalette.OCEAN_DEPTH -> neoLabel("أعماق المحيط", "Ocean Depth")
        NeoPalette.LAVENDER_GLOW -> neoLabel("وهج اللافندر", "Lavender Glow")
        NeoPalette.PEACH_BLOOM -> neoLabel("زهر الخوخ", "Peach Bloom")
        NeoPalette.EMERALD_NIGHT -> neoLabel("ليل الزمرد", "Emerald Night")
        NeoPalette.ARCTIC_BLUE -> neoLabel("أزرق قطبي", "Arctic Blue")
        NeoPalette.GOLDEN_HOUR -> neoLabel("الساعة الذهبية", "Golden Hour")
        NeoPalette.ROSE_MIST -> neoLabel("ضباب وردي", "Rose Mist")
        NeoPalette.MIDNIGHT_TEAL -> neoLabel("فيروز منتصف الليل", "Midnight Teal")
        NeoPalette.SUNSET_CORAL -> neoLabel("مرجان الغروب", "Sunset Coral")
        NeoPalette.FOREST_SAGE -> neoLabel("مريمية الغابة", "Forest Sage")
        NeoPalette.GRAPHITE_BLUE -> neoLabel("أزرق غرافيتي", "Graphite Blue")
        NeoPalette.NEO_CYAN -> neoLabel("سماوي نيو", "Neo Cyan")
        NeoPalette.ROYAL_VIOLET -> neoLabel("بنفسجي ملكي", "Royal Violet")
        NeoPalette.MIDNIGHT_BLUE -> neoLabel("أزرق منتصف الليل", "Midnight Blue")
        NeoPalette.EMERALD_LUXURY -> neoLabel("زمرد فاخر", "Emerald Luxury")
        NeoPalette.CHAMPAGNE_GOLD -> neoLabel("ذهبي شمبانيا", "Champagne Gold")
        NeoPalette.TITANIUM_SILVER -> neoLabel("فضي تيتانيوم", "Titanium Silver")
        NeoPalette.ROSE_QUARTZ -> neoLabel("كوارتز وردي", "Rose Quartz")
        NeoPalette.ARCTIC_WHITE -> neoLabel("أبيض قطبي", "Arctic White")
        NeoPalette.SUNSET_COPPER -> neoLabel("نحاس الغروب", "Sunset Copper")
        NeoPalette.MONOCHROME -> neoLabel("أحادي اللون", "Monochrome")
        NeoPalette.CASHBOOK_BLUE -> neoLabel("كاش بوك • أزرق هادئ", "Cash Book • Calm Blue")
        NeoPalette.NILE_JADE -> neoLabel("راحة العين", "Eye Comfort")
        else -> value.toString()
    }

internal fun resetStudioSection(p:NeoAppearance,section:NeoStudioSection):NeoAppearance {
    val keys=when(section) {
        NeoStudioSection.THEMES, NeoStudioSection.COLORS -> listOf("brightness","palette","accentHex","intensity")
        NeoStudioSection.BACKGROUND->listOf("background","imageTheme","customImageFile","imagePositionX","imagePositionY","imageDim","cardOpacity","glassStrength")
        NeoStudioSection.TYPE->listOf("layoutPreset","typeface","fontScale","density","cardStyle","cornerRadius","iconStyle","glass","glow","showEffects","showDescriptions","showBrand")
        NeoStudioSection.MOTION->listOf("transition","transitionSpeed","motion","reduceMotion","optionalTransitions")
        else->emptyList()
    }
    val baseline = if (section == NeoStudioSection.TYPE) p.withPreset(NeoAppearance().layoutPreset) else p
    val result=Neo4AppearanceCodec.encode(baseline);val defaults=Neo4AppearanceCodec.encode(neoThemeDefaults(p.interfaceTheme))
    keys.forEach {result.put(it,defaults.get(it))}
    return Neo4AppearanceCodec.decode(result,p)
}
