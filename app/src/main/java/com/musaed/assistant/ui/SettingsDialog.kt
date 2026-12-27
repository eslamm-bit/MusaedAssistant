package com.musaed.assistant.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.musaed.assistant.model.AppInfo
import com.musaed.assistant.model.AssistantSettings
import com.musaed.assistant.model.BrainMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsBottomSheet(
    settings: AssistantSettings,
    installedApps: List<AppInfo>,
    localTracksCount: Int,
    hasAudioPermission: Boolean,
    ollamaTestStatus: String?,
    onDismiss: () -> Unit,
    onSaveSettings: (AssistantSettings) -> Unit,
    onTestOllama: (String, String) -> Unit,
    onAddAlias: (String, String) -> Unit,
    onRemoveAlias: (String) -> Unit,
    onRequestAudioPermission: () -> Unit,
    onRefreshInventory: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedMode by remember(settings) { mutableStateOf(settings.brainMode) }
    var geminiKey by remember(settings) { mutableStateOf(settings.geminiApiKey) }
    var showGeminiKey by remember { mutableStateOf(false) }
    var geminiModel by remember(settings) { mutableStateOf(settings.geminiModel) }
    var ollamaUrl by remember(settings) { mutableStateOf(settings.ollamaBaseUrl) }
    var ollamaModel by remember(settings) { mutableStateOf(settings.ollamaModel) }
    var speechLocale by remember(settings) { mutableStateOf(settings.speechLocale) }
    var speakReplies by remember(settings) { mutableStateOf(settings.speakRepliesAloud) }

    var newAliasName by remember { mutableStateOf("") }
    var newAliasTarget by remember { mutableStateOf("") }
    var appsMenuExpanded by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "إعدادات المساعد (بدون تكلفة)",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "إغلاق")
                    }
                }

                // Section 1: Brain Engine
                Text(
                    text = "طبقة العقل (Brain)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )

                BrainOptionCard(
                    title = "محلي ذكي (أوفلاين - 0 تكلفة)",
                    description = "بيفهم العامية المصرية والإنجليزي مباشرة على الموبايل بدون إنترنت أو مفاتيح API.",
                    selected = selectedMode == BrainMode.LOCAL_NLU,
                    onClick = { selectedMode = BrainMode.LOCAL_NLU }
                )

                BrainOptionCard(
                    title = "Gemini API (الباقة المجانية)",
                    description = "فهم أوسع للكلام الحر عبر Google AI Studio (مجاني لحد معين، ويرجع للمحلي تلقائياً لو مفيش نت).",
                    selected = selectedMode == BrainMode.GEMINI_FREE,
                    onClick = { selectedMode = BrainMode.GEMINI_FREE }
                )

                if (selectedMode == BrainMode.GEMINI_FREE) {
                    OutlinedTextField(
                        value = geminiKey,
                        onValueChange = { geminiKey = it },
                        label = { Text("مفتاح Gemini API المجاني") },
                        placeholder = { Text("AIza...") },
                        singleLine = true,
                        visualTransformation = if (showGeminiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            Text(
                                text = if (showGeminiKey) "إخفاء" else "إظهار",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clickable { showGeminiKey = !showGeminiKey }
                                    .padding(horizontal = 8.dp)
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = geminiModel,
                        onValueChange = { geminiModel = it },
                        label = { Text("اسم الموديل") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "💡 تقدر تجيب مفتاح مجاني من aistudio.google.com في دقيقة بدون فيزا.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                BrainOptionCard(
                    title = "Ollama محلي (0 تكلفة على جهازك)",
                    description = "لو مشغل موديل مفتوح المصدر (زي Qwen أو Gemma) على الكمبيوتر أو Termux على نفس الشبكة.",
                    selected = selectedMode == BrainMode.OLLAMA_LOCAL,
                    onClick = { selectedMode = BrainMode.OLLAMA_LOCAL }
                )

                if (selectedMode == BrainMode.OLLAMA_LOCAL) {
                    OutlinedTextField(
                        value = ollamaUrl,
                        onValueChange = { ollamaUrl = it },
                        label = { Text("رابط سيرفر Ollama") },
                        placeholder = { Text("http://192.168.1.10:11434") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = ollamaModel,
                        onValueChange = { ollamaModel = it },
                        label = { Text("اسم الموديل") },
                        placeholder = { Text("qwen2.5:3b") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(onClick = { onTestOllama(ollamaUrl, ollamaModel) }) {
                            Text("اختبار الاتصال")
                        }
                        if (!ollamaTestStatus.isNullOrBlank()) {
                            Text(
                                text = ollamaTestStatus,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                Button(
                    onClick = {
                        onSaveSettings(
                            settings.copy(
                                brainMode = selectedMode,
                                geminiApiKey = geminiKey.trim(),
                                geminiModel = geminiModel.trim().ifBlank { "gemini-2.5-flash" },
                                ollamaBaseUrl = ollamaUrl.trim(),
                                ollamaModel = ollamaModel.trim().ifBlank { "qwen2.5:3b" },
                                speechLocale = speechLocale,
                                speakRepliesAloud = speakReplies
                            )
                        )
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("حفظ الإعدادات")
                }

                HorizontalDivider()

                // Section 2: Voice & Language
                Text(
                    text = "الصوت واللغة (مجاني من أندرويد)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "ar-EG" to "مصري",
                        "ar" to "عربي",
                        "en-US" to "English"
                    ).forEach { (code, label) ->
                        val active = speechLocale == code
                        if (active) {
                            Button(
                                onClick = { speechLocale = code },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(label)
                            }
                        } else {
                            OutlinedButton(
                                onClick = { speechLocale = code },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(label)
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("نطق ردود المساعد بالصوت", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "بيستخدم TextToSpeech المدمج في أندرويد مجاناً",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = speakReplies,
                        onCheckedChange = { speakReplies = it }
                    )
                }

                HorizontalDivider()

                // Section 3: Custom App Aliases
                Text(
                    text = "اختصارات مخصصة للتطبيقات",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "اربط أي كلمة دلع أو لقب بتطبيق معين (مثلاً: \"شغلي\" -> Slack).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newAliasName,
                        onValueChange = { newAliasName = it },
                        label = { Text("اللقب") },
                        placeholder = { Text("مثلاً: المصحف") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )

                    ExposedDropdownMenuBox(
                        expanded = appsMenuExpanded,
                        onExpandedChange = { appsMenuExpanded = !appsMenuExpanded },
                        modifier = Modifier.weight(1.2f)
                    ) {
                        OutlinedTextField(
                            value = newAliasTarget,
                            onValueChange = { newAliasTarget = it },
                            label = { Text("التطبيق") },
                            singleLine = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = appsMenuExpanded) },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryEditable, enabled = true)
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = appsMenuExpanded,
                            onDismissRequest = { appsMenuExpanded = false }
                        ) {
                            installedApps.take(25).forEach { app ->
                                DropdownMenuItem(
                                    text = { Text(app.label) },
                                    onClick = {
                                        newAliasTarget = app.packageName
                                        appsMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = {
                            if (newAliasName.isNotBlank() && newAliasTarget.isNotBlank()) {
                                onAddAlias(newAliasName, newAliasTarget)
                                newAliasName = ""
                                newAliasTarget = ""
                            }
                        }
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "إضافة")
                    }
                }

                settings.customAliases.forEach { (alias, target) ->
                    val appLabel = installedApps.firstOrNull { it.packageName == target }?.label ?: target
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "\"$alias\" ← $appLabel",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { onRemoveAlias(alias) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "حذف", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }

                HorizontalDivider()

                // Section 4: Device Inventory & Permissions
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("حالة الجهاز والأذونات", fontWeight = FontWeight.SemiBold)
                            IconButton(onClick = onRefreshInventory) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "تحديث")
                            }
                        }
                        Text(
                            text = "• التطبيقات المكتشفة: ${installedApps.size} تطبيق",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = if (hasAudioPermission) {
                                "• الأغاني المحلية: $localTracksCount مقطع صوتي"
                            } else {
                                "• الأغاني المحلية: محتاجة إذن الوصول للصوتيات"
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (!hasAudioPermission) {
                            OutlinedButton(onClick = onRequestAudioPermission) {
                                Text("منح إذن الأغاني المحلية")
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun BrainOptionCard(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            RadioButton(selected = selected, onClick = onClick)
            Spacer(modifier = Modifier.width(6.dp))
            Column {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
