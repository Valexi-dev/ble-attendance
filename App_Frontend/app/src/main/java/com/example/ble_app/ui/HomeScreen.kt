// 文件作用：角色选择首页——教师模式、学生模式两个大按钮和设置入口。
// 关联入口：MainActivity 中 Screen.RoleSelection 分支渲染；回调分别切到 TeacherLogin / StudentLogin / Settings。
package com.example.ble_app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.ble_app.i18n.LocalStrings

// HomeScreen：居中纵向布局；两个按钮分别触发 onTeacherModeClick / onStudentModeClick，底部文字按钮触发 onSettingsClick。
@Composable
fun HomeScreen(
    onTeacherModeClick: () -> Unit,
    onStudentModeClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    val strings = LocalStrings.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = strings.appTitle,
            style = MaterialTheme.typography.headlineMedium
        )
        Spacer(modifier = Modifier.height(48.dp))
        Button(
            onClick = onTeacherModeClick,
            modifier = Modifier.fillMaxWidth().height(80.dp),
            shape = MaterialTheme.shapes.medium
        ) {
            Text(text = strings.teacherMode, style = MaterialTheme.typography.titleLarge)
        }
        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = onStudentModeClick,
            modifier = Modifier.fillMaxWidth().height(80.dp),
            shape = MaterialTheme.shapes.medium,
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
        ) {
            Text(text = strings.studentMode, style = MaterialTheme.typography.titleLarge)
        }
        Spacer(modifier = Modifier.height(24.dp))
        TextButton(onClick = onSettingsClick) {
            Text(text = strings.settings)
        }
    }
}
