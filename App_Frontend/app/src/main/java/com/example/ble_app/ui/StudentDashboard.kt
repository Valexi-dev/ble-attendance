package com.example.ble_app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.ble_app.data.Classroom
import com.example.ble_app.data.Repository
import com.example.ble_app.i18n.LocalStrings
import com.example.ble_app.i18n.fill

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentDashboard(
    onClassroomClick: (Classroom) -> Unit,
    onJoinClassroom: () -> Unit,
    onSettingsClick: () -> Unit,
    onProfileClick: () -> Unit,
    onLogout: () -> Unit
) {
    val strings = LocalStrings.current
    val user by Repository.currentUser.collectAsState()
    val classrooms by Repository.classrooms.collectAsState()
    var loading by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }

    LaunchedEffect(reload) {
        loading = true
        loadError = null
        try {
            Repository.fetchClassrooms()
        } catch (e: Exception) {
            loadError = e.message ?: strings.actionFailed
        } finally {
            loading = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.studentDashboard) },
                actions = {
                    TextButton(onClick = onProfileClick) { Text(strings.profile) }
                    TextButton(onClick = onSettingsClick) { Text(strings.settings) }
                    TextButton(onClick = onLogout) { Text(strings.logout) }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onJoinClassroom) {
                Icon(Icons.Default.Add, contentDescription = strings.joinClassroomTitle)
            }
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).padding(16.dp).fillMaxSize()) {
            Text(
                strings.welcome.fill(displayName(user?.name, user?.email ?: strings.defaultStudent)),
                style = MaterialTheme.typography.headlineSmall
            )
            user?.studentNo?.takeIf { it.isNotBlank() }?.let {
                Text("${strings.studentNoLabel}: $it", style = MaterialTheme.typography.bodySmall)
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(strings.myClasses, style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { reload++ }) { Text(strings.refresh) }
            }
            Spacer(modifier = Modifier.height(8.dp))

            if (loading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (loadError != null && classrooms.isEmpty()) {
                Column {
                    Text(loadError!!, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { reload++ }) { Text(strings.retry) }
                }
            } else if (classrooms.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(strings.noJoinedClassrooms)
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(classrooms, key = { it.classId }) { classroom ->
                        Card(
                            onClick = { onClassroomClick(classroom) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(classroom.name, style = MaterialTheme.typography.titleLarge)
                                Text(strings.code.fill(classroom.code), style = MaterialTheme.typography.bodyMedium)
                                Text(strings.memberCount.fill(classroom.memberCount ?: 0), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
