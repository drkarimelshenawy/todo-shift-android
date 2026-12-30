package com.exmore.app.v11.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import com.exmore.app.v11.*

internal class NotesHeaderSlot {
    var actions by mutableStateOf<(@Composable () -> Unit)?>(null)
}

internal val LocalNotesHeader = staticCompositionLocalOf<NotesHeaderSlot?> { null }

@Composable
fun Neo4CompactHeader(
    title: String,
    calendar: Boolean,
    showMoney: Boolean,
    moneyVisible: Boolean,
    onMoney: () -> Unit,
    onToday: () -> Unit,
    onAdd: () -> Unit,
    onManage: () -> Unit,
    overview: Boolean,
    onOverview: () -> Unit,
    destination: String = "",
    onBack: (() -> Unit)? = null,
) {
    val p = LocalNeoAppearance.current
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shadowElevation = 3.dp,
    ) {
        Row(
            Modifier.fillMaxWidth()
                .background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.surface)))
                .statusBarsPadding()
                .heightIn(min = 48.dp)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null)
                IconButton(onClick = onBack) {
                    Icon(
                        androidx.compose.material.icons.Icons.AutoMirrored.Rounded.ArrowBack,
                        neoLabel("رجوع", "Back"),
                    )
                }
            val configuration = androidx.compose.ui.platform.LocalConfiguration.current
            val constrained =
                configuration.screenWidthDp < 360 ||
                    androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
            val page = when (destination) {
                "Cash Book" -> "Cashbook"
                "Calendar", "Tasks", "Notes", "Settings" -> destination
                else -> ""
            }
            if (p.showBrand && !(constrained && page.isNotEmpty())) {
                androidx.compose.foundation.Image(
                    painter = androidx.compose.ui.res.painterResource(com.exmore.app.R.drawable.exmore_header_icon),
                    contentDescription = null,
                    modifier = Modifier.size(if (constrained) 26.dp else 32.dp),
                )
                Spacer(Modifier.width(8.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                if (p.showBrand && onBack == null) {
                    Text(
                        buildAnnotatedString {
                            withStyle(SpanStyle(color = MaterialTheme.colorScheme.onPrimaryContainer)) { append("Ex") }
                            withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary)) { append("More") }
                            if (page.isNotEmpty()) {
                                withStyle(SpanStyle(fontWeight = FontWeight.Medium)) { append("  $page") }
                            }
                        },
                        style = if (constrained) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "Life Planner",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Text(
                        page.ifEmpty { title },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (calendar) {
                IconButton(onClick = onManage, modifier = Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)) {
                    Icon(
                        Icons.Rounded.CalendarMonth,
                        neoLabel("إدارة التقاويم", "Manage calendars"),
                    )
                }
            }
            if (overview)
                IconButton(onClick = onOverview, modifier = Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)) {
                    Icon(Icons.Rounded.Search, neoLabel("بحث", "Search"))
                }
            if (destination == "Notes" && com.exmore.app.BuildConfig.VAULT_PREVIEW_ENABLED) {
                val context=androidx.compose.ui.platform.LocalContext.current
                val prefs=remember{context.getSharedPreferences("exmore_vault_ui",0)}
                var hidden by remember{mutableStateOf(prefs.getBoolean("hidden",false))}
                DisposableEffect(prefs){
                    val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener{_,name->if(name=="hidden")hidden=prefs.getBoolean("hidden",false)}
                    prefs.registerOnSharedPreferenceChangeListener(listener)
                    onDispose{prefs.unregisterOnSharedPreferenceChangeListener(listener)}
                }
                if(!hidden) IconButton(onClick={
                    val intent = android.content.Intent(context, com.exmore.app.vault.VaultActivity::class.java)
                        .putExtra(com.exmore.app.vault.VaultActivity.EXTRA_NOTES_GLYPH_ENTRY, true)
                    val options = android.app.ActivityOptions.makeCustomAnimation(context, com.exmore.app.R.anim.exmore_vault_fade_in, 0)
                    context.startActivity(intent, options.toBundle())
                },modifier=Modifier.size(48.dp)) {
                    Icon(androidx.compose.ui.res.painterResource(com.exmore.app.R.drawable.exmore_vault_glyph),
                        neoLabel("الخزنة السرية","ExMore Vault"),Modifier.size(32.dp),tint=androidx.compose.ui.graphics.Color.Unspecified)
                }
            }
            if (destination == "Notes") {
                LocalNotesHeader.current?.actions?.invoke()
            }
            if (neoHasHeaderContextActions(destination))
                NeoContextActions(destination)
            if (showMoney)
                IconButton(onClick = onMoney) {
                    Icon(
                        if (moneyVisible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                        neoLabel("إظهار أو إخفاء المبالغ", "Show or hide amounts"),
                    )
                }
        }
    }
}
}
