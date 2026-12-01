package com.exmore.app.v11.ui

import android.app.Activity
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.exmore.app.BuildConfig
import com.exmore.app.R

@Composable
fun ExMoreAboutPage(onBack: () -> Unit) {
    val activity = LocalContext.current as? Activity
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < .4f
    val gold = if (dark) Color(0xFFE1C68B) else Color(0xFF896521)
    Surface(Modifier.fillMaxSize(), color = colors.surface) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp)) {
            NeoPageHeader(neoLabel("حول التطبيق", "About"), onBack)
            Column(
                Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Image(painterResource(R.drawable.exmore_header_icon), contentDescription = "ExMore", modifier = Modifier.size(108.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("ExMore", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                    Text("Life Planner", color = gold, style = MaterialTheme.typography.titleMedium)
                }
                Surface(shape = RoundedCornerShape(24.dp), color = colors.surfaceVariant) {
                    Text(neoLabel("الإصدار", "Version") + " ${BuildConfig.VERSION_NAME}", Modifier.padding(horizontal = 16.dp, vertical = 7.dp), style = MaterialTheme.typography.labelLarge)
                }
                Text(neoLabel("يومك. عملك. أموالك.", "Your Day. Your Work. Your Money."), color = gold, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
                Text(neoLabel("نظّم حياتك، وأدر وقتك ومهامك وأموالك في مكان واحد.", "Organize your life, manage your time, tasks and finances in one place."), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                OutlinedButton(onClick = { activity?.let { com.exmore.app.appcore.AppCoreUpdatePrompt.check(it, manual = true) } }, enabled = activity != null, modifier = Modifier.widthIn(max = 300.dp).fillMaxWidth()) {
                    Text(neoLabel("التحقق من وجود تحديثات", "Check for updates"))
                }
                HorizontalDivider(color = colors.outlineVariant)
                Text(neoLabel("تطوير", "DEVELOPED BY"), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                Image(painterResource(if (dark) R.drawable.ka_dark else R.drawable.ka_light), contentDescription = "K.A", modifier = Modifier.size(154.dp))
                Text("K.A", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(neoLabel("© 2026 K.A — جميع الحقوق محفوظة.", "© 2026 K.A — All rights reserved."), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
    }
}
