package com.example.ble_app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.ble_app.data.Profile
import com.example.ble_app.data.Repository
import com.example.ble_app.data.UpdateProfileRequest
import com.example.ble_app.i18n.LocalStrings
import com.example.ble_app.i18n.fill
import kotlinx.coroutines.launch

data class BuiltinAvatar(val key: String, val emoji: String)
val BuiltinAvatars = listOf(
    BuiltinAvatar("cat", "🐱"), BuiltinAvatar("dog", "🐶"),
    BuiltinAvatar("panda", "🐼"), BuiltinAvatar("fox", "🦊"),
    BuiltinAvatar("koala", "🐨"), BuiltinAvatar("tiger", "🐯"),
    BuiltinAvatar("frog", "🐸"), BuiltinAvatar("monkey", "🐵")
)

fun avatarEmoji(key: String?): String =
    BuiltinAvatars.firstOrNull { it.key == key }?.emoji ?: "🙂"

fun displayName(name: String?, email: String): String =
    if (!name.isNullOrBlank()) name else email.substringBefore("@")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(onBack: () -> Unit) {
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()
    val user by Repository.currentUser.collectAsState()
    var profile by remember { mutableStateOf<Profile?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    var avatar by remember { mutableStateOf("") }
    var studentNo by remember { mutableStateOf("") }
    var major by remember { mutableStateOf("") }
    var adminClass by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var saveMessage by remember { mutableStateOf<String?>(null) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var oldPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var passwordBusy by remember { mutableStateOf(false) }
    var passwordMessage by remember { mutableStateOf<String?>(null) }
    var passwordError by remember { mutableStateOf<String?>(null) }

    fun applyProfile(p: Profile) {
        profile = p
        name = p.name ?: ""
        avatar = p.avatar ?: ""
        studentNo = p.studentNo ?: ""
        major = p.major ?: ""
        adminClass = p.adminClass ?: ""
    }

    fun load() {
        loading = true
        loadError = null
        scope.launch {
            try {
                applyProfile(Repository.getProfile())
            } catch (e: Exception) {
                loadError = e.message ?: strings.profileLoadFailed
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.profile) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back)
                    }
                }
            )
        }
    ) { padding ->
        if (loading) {
            Box(modifier = Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        if (loadError != null) {
            Column(modifier = Modifier.padding(padding).padding(16.dp)) {
                Text(loadError!!, color = MaterialTheme.colorScheme.error)
                Spacer(modifier = Modifier.height(8.dp))
                Button(onClick = { load() }) { Text(strings.retry) }
            }
            return@Scaffold
        }
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(16.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val p = profile
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Text(avatarEmoji(avatar), style = MaterialTheme.typography.headlineLarge)
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(displayName(p?.name ?: user?.name, p?.email ?: user?.email ?: ""),
                        style = MaterialTheme.typography.titleLarge)
                    Text(p?.email ?: user?.email ?: "", style = MaterialTheme.typography.bodySmall)
                    Text(p?.role ?: user?.role ?: "", style = MaterialTheme.typography.bodySmall)
                    Text(strings.classCountLine.fill(p?.classCount ?: 0), style = MaterialTheme.typography.bodyMedium)
                }
            }

            Text(strings.chooseAvatar, style = MaterialTheme.typography.titleMedium)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BuiltinAvatars.forEach { item ->
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(
                                if (avatar == item.key) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant
                            )
                            .border(
                                width = if (avatar == item.key) 2.dp else 0.dp,
                                color = if (avatar == item.key) MaterialTheme.colorScheme.primary else Color.Transparent,
                                shape = CircleShape
                            )
                            .clickable { avatar = item.key },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(item.emoji, style = MaterialTheme.typography.titleLarge)
                    }
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(strings.realName) },
                modifier = Modifier.fillMaxWidth(),
                enabled = !saving,
                singleLine = true
            )
            OutlinedTextField(
                value = studentNo,
                onValueChange = { studentNo = it },
                label = { Text(strings.studentNoLabel) },
                modifier = Modifier.fillMaxWidth(),
                enabled = !saving,
                singleLine = true
            )
            OutlinedTextField(
                value = major,
                onValueChange = { major = it },
                label = { Text(strings.major) },
                modifier = Modifier.fillMaxWidth(),
                enabled = !saving,
                singleLine = true
            )
            OutlinedTextField(
                value = adminClass,
                onValueChange = { adminClass = it },
                label = { Text(strings.adminClass) },
                modifier = Modifier.fillMaxWidth(),
                enabled = !saving,
                singleLine = true
            )
            saveError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            saveMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            Button(
                onClick = {
                    if (saving) return@Button
                    if (name.isBlank()) {
                        saveError = strings.emptyName
                        return@Button
                    }
                    saving = true
                    saveError = null
                    saveMessage = null
                    scope.launch {
                        try {
                            val updated = Repository.updateProfile(
                                UpdateProfileRequest(
                                    name = name.trim(),
                                    avatar = avatar.ifBlank { null },
                                    studentNo = studentNo.trim().ifBlank { null },
                                    major = major.trim().ifBlank { null },
                                    adminClass = adminClass.trim().ifBlank { null }
                                )
                            )
                            applyProfile(updated)
                            saveMessage = strings.saved
                        } catch (e: Exception) {
                            saveError = e.message ?: strings.actionFailed
                        } finally {
                            saving = false
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !saving
            ) {
                Text(if (saving) strings.submitting else strings.save)
            }

            HorizontalDivider()
            Text(strings.changePassword, style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = oldPassword,
                onValueChange = { oldPassword = it },
                label = { Text(strings.oldPassword) },
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
                enabled = !passwordBusy,
                singleLine = true
            )
            OutlinedTextField(
                value = newPassword,
                onValueChange = { newPassword = it },
                label = { Text(strings.newPassword) },
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
                enabled = !passwordBusy,
                singleLine = true
            )
            OutlinedTextField(
                value = confirmPassword,
                onValueChange = { confirmPassword = it },
                label = { Text(strings.confirmPassword) },
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
                enabled = !passwordBusy,
                singleLine = true
            )
            passwordError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            passwordMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            OutlinedButton(
                onClick = {
                    if (passwordBusy) return@OutlinedButton
                    passwordError = null
                    passwordMessage = null
                    if (oldPassword.isBlank() || newPassword.isBlank()) {
                        passwordError = strings.fillAllFields
                        return@OutlinedButton
                    }
                    if (newPassword != confirmPassword) {
                        passwordError = strings.passwordMismatch
                        return@OutlinedButton
                    }
                    if (newPassword.length !in 8..120 || newPassword.isBlank()) {
                        passwordError = strings.invalidNewPassword
                        return@OutlinedButton
                    }
                    passwordBusy = true
                    scope.launch {
                        try {
                            Repository.changePassword(oldPassword, newPassword)
                            passwordMessage = strings.passwordChanged
                            oldPassword = ""
                            newPassword = ""
                            confirmPassword = ""
                        } catch (e: Exception) {
                            passwordError = e.message ?: strings.actionFailed
                        } finally {
                            passwordBusy = false
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !passwordBusy
            ) {
                Text(if (passwordBusy) strings.submitting else strings.changePassword)
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
