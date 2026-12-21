// 文件作用：设置页——语言切换（中文/English）与已登录时的个人资料入口。
// 关联入口：MainActivity 中 Screen.Settings 渲染；语言切换调用 LanguageManager.setLanguage 写 SharedPreferences 并触发全局重组。
package com.example.ble_app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.ble_app.data.Repository
import com.example.ble_app.i18n.AppLanguage
import com.example.ble_app.i18n.LanguageManager
import com.example.ble_app.i18n.LocalStrings

// SettingsScreen：读取当前语言与当前用户；onProfileClick 非空且已登录时显示个人资料卡片，点击进入 ProfileScreen。
// 语言卡片内两个选项点击即切换语言并持久化，RadioButton 显示当前选中项。
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, onProfileClick: (() -> Unit)? = null) {
    val strings = LocalStrings.current
    val language by LanguageManager.language.collectAsState()
    val user by Repository.currentUser.collectAsState()
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.settings) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(16.dp)
                .fillMaxSize()
        ) {
            if (user != null && onProfileClick != null) {
                Text(strings.profile, style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    modifier = Modifier.fillMaxWidth().clickable { onProfileClick() }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(avatarEmoji(user?.avatar), style = MaterialTheme.typography.headlineSmall)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(displayName(user?.name, user?.email ?: ""), style = MaterialTheme.typography.titleMedium)
                            Text(user?.email ?: "", style = MaterialTheme.typography.bodySmall)
                        }
                        Text("›", style = MaterialTheme.typography.titleLarge)
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
            }

            Text(strings.language, style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(4.dp))
            Text(strings.languageHint, style = MaterialTheme.typography.bodySmall)
            Spacer(modifier = Modifier.height(12.dp))

            Card(modifier = Modifier.fillMaxWidth()) {
                Column {
                    LanguageOption(
                        label = "中文",
                        selected = language == AppLanguage.CHINESE,
                        onClick = { LanguageManager.setLanguage(context, AppLanguage.CHINESE) }
                    )
                    HorizontalDivider()
                    LanguageOption(
                        label = "English",
                        selected = language == AppLanguage.ENGLISH,
                        onClick = { LanguageManager.setLanguage(context, AppLanguage.ENGLISH) }
                    )
                }
            }
        }
    }
}

// LanguageOption：单个语言选项行（单选圆点 + 语言名），整行可点击。
@Composable
private fun LanguageOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(modifier = Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}
