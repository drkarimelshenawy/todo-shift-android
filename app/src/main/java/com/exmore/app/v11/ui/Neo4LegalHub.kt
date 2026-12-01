package com.exmore.app.v11.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun Neo4LegalHub(onBack: () -> Unit) {
    val context = LocalContext.current
    val en = LocalNeoEnglish.current
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    fun back() { if (selected == null) onBack() else selected = null }
    BackHandler { back() }
    val documents = listOf(
        "privacy" to neoLabel("سياسة الخصوصية", "Privacy policy"),
        "terms" to neoLabel("شروط الاستخدام", "Terms of use"),
        "backup-sync" to neoLabel("النسخ الاحتياطي والمزامنة", "Backup & sync"),
        "google-data" to neoLabel("استخدام بيانات Google", "Google data usage"),
    )
    var document by remember(selected, en) { mutableStateOf<String?>(null) }
    LaunchedEffect(selected, en) {
        selected?.let { slug ->
            document = withContext(Dispatchers.IO) {
                runCatching { context.assets.open("legal/$slug.${if (en) "en" else "ar"}.txt").bufferedReader().use { it.readText() } }
                    .getOrDefault(if (en) "Document unavailable" else "المستند غير متاح")
            }
        }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp)) {
        NeoPageHeader(documents.firstOrNull { it.first == selected }?.second ?: neoLabel("الخصوصية والسياسات", "Privacy & policies"), { back() })
        key(selected) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (selected == null) {
                    Text(neoLabel("بياناتك وخصوصيتك", "Your data and privacy"), style = MaterialTheme.typography.titleMedium)
                    com.exmore.app.appcore.ExMoreConnectionPrivacySetting(arabic = !en)
                    HorizontalDivider()
                    documents.forEach { (slug, title) -> NeoSettingsRow(title) { selected = slug } }
                } else if (document == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                else Text(document.orEmpty(), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
