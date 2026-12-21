package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.platform.ai.AiChannelProfile
import com.example.platform.ai.AiChannelState
import com.example.platform.ai.AiChannelTestResult
import com.example.platform.ai.AiEndpointValidator
import com.example.platform.ai.AiProtocol
import com.example.platform.ai.AiVendorPreset
import com.example.platform.ai.AiVendorPresets
import com.example.platform.ai.ExternalAiClient
import com.example.ui.theme.LocalStudioColors
import kotlinx.coroutines.launch
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiChannelSettingsSheet(
    channelState: AiChannelState,
    externalClient: ExternalAiClient,
    onSelectChannel: (String) -> Unit,
    onSaveChannel: (AiChannelProfile) -> Unit,
    onDeleteChannel: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val studioColors = LocalStudioColors.current

    var editingProfile by remember { mutableStateOf<AiChannelProfile?>(null) }
    var editingPreset by remember { mutableStateOf<AiVendorPreset?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .heightIn(max = 640.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Hub,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "AI 渠道与模型兼容",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "由你自由选择并配置 DeepSeek / OpenAI / Claude / OpenRouter / 硅基流动 / 通义千问 / 智谱 / Kimi / Gemini 直连或任意中转站。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "API Key 仅保存在本机隐私存储中，不会上传云端，也不会随 Defold 工程包导出。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item {
                Text(
                    text = "已配置渠道（点选立即切换）",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (channelState.allChannels.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, studioColors.borderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "尚未配置任何 AI 渠道。请在下方选择一个服务商预设或自定义中转，填入你的 API Key 与模型即可使用。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                        )
                    }
                }
            }

            items(channelState.allChannels, key = { it.id }) { channel ->
                val isSelected = channel.id == channelState.activeChannel.id
                Surface(
                    onClick = { onSelectChannel(channel.id) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    },
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else studioColors.borderSubtle
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_channel_card_${channel.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = channel.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Text(
                                        text = channel.protocol.shortBadge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            Text(
                                text = if (channel.isBuiltIn) {
                                    "官方免配置通道 · 自动流式推理与降级容灾"
                                } else {
                                    "${channel.modelName.ifBlank { "未指定模型" }} · ${channel.maskedApiKey}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!channel.isBuiltIn) {
                            IconButton(
                                onClick = {
                                    editingPreset = null
                                    editingProfile = channel
                                },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "编辑渠道",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = { onDeleteChannel(channel.id) },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = "删除渠道",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "一键添加主流厂商 / 第三方中转",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    AiVendorPresets.all.chunked(2).forEach { rowPresets ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowPresets.forEach { preset ->
                                Surface(
                                    onClick = {
                                        editingPreset = preset
                                        editingProfile = AiChannelProfile(
                                            id = "ch_${UUID.randomUUID().toString().take(8)}",
                                            name = preset.displayName,
                                            protocol = preset.protocol,
                                            baseUrl = preset.defaultBaseUrl,
                                            apiKey = "",
                                            modelName = preset.defaultModel,
                                            isBuiltIn = false
                                        )
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    border = BorderStroke(1.dp, studioColors.borderSubtle),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("ai_preset_${preset.id}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Add,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Text(
                                                text = preset.displayName,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = preset.subtitleZh,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            if (rowPresets.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }

    val draftTarget = editingProfile
    if (draftTarget != null) {
        AiChannelEditorDialog(
            initialProfile = draftTarget,
            preset = editingPreset,
            externalClient = externalClient,
            onSave = { saved ->
                onSaveChannel(saved)
                editingProfile = null
                editingPreset = null
            },
            onDismiss = {
                editingProfile = null
                editingPreset = null
            }
        )
    }
}

@Composable
private fun AiChannelEditorDialog(
    initialProfile: AiChannelProfile,
    preset: AiVendorPreset?,
    externalClient: ExternalAiClient,
    onSave: (AiChannelProfile) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var name by remember(initialProfile.id) { mutableStateOf(initialProfile.name) }
    var protocol by remember(initialProfile.id) { mutableStateOf(initialProfile.protocol) }
    var baseUrl by remember(initialProfile.id) { mutableStateOf(initialProfile.baseUrl) }
    var apiKey by remember(initialProfile.id) { mutableStateOf(initialProfile.apiKey) }
    var modelName by remember(initialProfile.id) { mutableStateOf(initialProfile.modelName) }
    var showApiKey by remember { mutableStateOf(false) }

    var isFetchingModels by remember { mutableStateOf(false) }
    var fetchedModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var fetchError by remember { mutableStateOf<String?>(null) }

    var isTesting by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<AiChannelTestResult?>(null) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val candidateModels = remember(fetchedModels, preset) {
        (fetchedModels + (preset?.recommendedModels ?: emptyList())).distinct()
    }

    fun buildCurrentDraft(): AiChannelProfile = initialProfile.copy(
        name = name.trim().ifBlank { protocol.shortBadge },
        protocol = protocol,
        baseUrl = AiEndpointValidator.normalizeBaseUrl(baseUrl),
        apiKey = apiKey.trim(),
        modelName = modelName.trim(),
        isBuiltIn = false
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (preset != null) "配置 ${preset.displayName} 渠道" else "编辑 AI 渠道") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("渠道名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "接口协议",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            AiProtocol.OPENAI_COMPATIBLE,
                            AiProtocol.ANTHROPIC_NATIVE,
                            AiProtocol.GEMINI_REST
                        ).forEach { proto ->
                            FilterChip(
                                selected = protocol == proto,
                                onClick = { protocol = proto },
                                label = { Text(proto.shortBadge, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = {
                        baseUrl = it
                        validationError = null
                    },
                    label = { Text("接口 Base URL") },
                    placeholder = { Text("https://api.deepseek.com/v1") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = apiKey,
                    onValueChange = {
                        apiKey = it
                        validationError = null
                    },
                    label = { Text("API Key（中转/本地可按需留空）") },
                    placeholder = { Text(preset?.keyHint ?: "sk-...") },
                    singleLine = true,
                    visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showApiKey = !showApiKey }) {
                            Icon(
                                imageVector = if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showApiKey) "隐藏密钥" else "显示密钥"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = modelName,
                        onValueChange = {
                            modelName = it
                            validationError = null
                        },
                        label = { Text("模型 ID") },
                        placeholder = { Text("deepseek-chat / gpt-4o") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(
                        onClick = {
                            val draft = buildCurrentDraft()
                            val urlCheck = AiEndpointValidator.validateBaseUrl(draft.baseUrl)
                            if (urlCheck.isFailure) {
                                fetchError = urlCheck.exceptionOrNull()?.message
                                return@FilledTonalButton
                            }
                            scope.launch {
                                isFetchingModels = true
                                fetchError = null
                                externalClient.fetchModels(draft)
                                    .onSuccess { list ->
                                        fetchedModels = list
                                        if (modelName.isBlank() && list.isNotEmpty()) {
                                            modelName = list.first()
                                        }
                                        if (list.isEmpty()) {
                                            fetchError = "接口未返回模型列表，请手动填写模型 ID"
                                        }
                                    }
                                    .onFailure { err ->
                                        fetchError = err.message ?: "拉取模型失败"
                                    }
                                isFetchingModels = false
                            }
                        },
                        enabled = !isFetchingModels,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier.height(52.dp)
                    ) {
                        if (isFetchingModels) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("拉取", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                if (fetchError != null) {
                    Text(
                        text = fetchError.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                if (candidateModels.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        candidateModels.take(16).forEach { id ->
                            SuggestionChip(
                                onClick = { modelName = id },
                                label = { Text(id, maxLines = 1) }
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        val draft = buildCurrentDraft()
                        val urlCheck = AiEndpointValidator.validateBaseUrl(draft.baseUrl)
                        if (urlCheck.isFailure) {
                            validationError = urlCheck.exceptionOrNull()?.message
                            return@OutlinedButton
                        }
                        if (draft.modelName.isBlank()) {
                            validationError = "请先选择或输入模型 ID"
                            return@OutlinedButton
                        }
                        scope.launch {
                            isTesting = true
                            testResult = null
                            validationError = null
                            testResult = externalClient.testConnection(draft)
                            isTesting = false
                        }
                    },
                    enabled = !isTesting,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("正在测试连通性...")
                    } else {
                        Icon(Icons.Default.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("一键测试连通性")
                    }
                }

                val tr = testResult
                if (tr != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (tr.ok) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (tr.ok) Icons.Default.CloudDone else Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = if (tr.ok) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = tr.message,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (tr.ok) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onErrorContainer
                                }
                            )
                        }
                    }
                }

                if (validationError != null) {
                    Text(
                        text = validationError.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val draft = buildCurrentDraft()
                    val urlCheck = AiEndpointValidator.validateBaseUrl(draft.baseUrl)
                    if (urlCheck.isFailure) {
                        validationError = urlCheck.exceptionOrNull()?.message
                        return@Button
                    }
                    if (draft.modelName.isBlank()) {
                        validationError = "请填写模型 ID"
                        return@Button
                    }
                    if ((draft.protocol == AiProtocol.ANTHROPIC_NATIVE || draft.protocol == AiProtocol.GEMINI_REST) &&
                        draft.apiKey.isBlank()
                    ) {
                        validationError = "${draft.protocol.shortBadge} 渠道需要填写 API Key"
                        return@Button
                    }
                    onSave(draft)
                }
            ) {
                Text("保存并启用")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
