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
fun TeacherDashboard(
    onClassroomClick: (Classroom) -> Unit,
    onCreateClassroom: () -> Unit,
    onSettingsClick: () -> Unit,
    onLogout: () -> Unit
) {
    val strings = LocalStrings.current
    val user by Repository.currentUser.collectAsState()
    val classrooms by Repository.classrooms.collectAsState()
    var loading by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        loading = true
        try {
            Repository.fetchClassrooms()
        } catch (e: Exception) {
            // handle error
        } finally {
            loading = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.teacherDashboard) },
                actions = {
                    TextButton(onClick = onSettingsClick) {
                        Text(strings.settings)
                    }
                    TextButton(onClick = onLogout) {
                        Text(strings.logout)
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onCreateClassroom) {
                Icon(Icons.Default.Add, contentDescription = strings.createClassroomTitle)
            }
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).padding(16.dp).fillMaxSize()) {
            Text(
                strings.welcome.fill(user?.email?.substringBefore("@") ?: strings.defaultTeacher),
                style = MaterialTheme.typography.headlineSmall
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(strings.myClasses, style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))

            if (loading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (classrooms.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(strings.noClassrooms)
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(classrooms) { classroom ->
                        Card(
                            onClick = { onClassroomClick(classroom) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(classroom.name, style = MaterialTheme.typography.titleLarge)
                                Text(strings.code.fill(classroom.code), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
