package com.example.ble_app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ble_app.data.Classroom
import com.example.ble_app.data.Member
import com.example.ble_app.data.RandomRollCall
import com.example.ble_app.data.Repository
import com.example.ble_app.i18n.LocalStrings
import com.example.ble_app.i18n.fill
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RandomRollCallScreen(classroom: Classroom, onBack: () -> Unit) {
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()
    var members by remember { mutableStateOf<List<Member>>(emptyList()) }
    var rolling by remember { mutableStateOf(false) }
    var rollingIndex by remember { mutableStateOf(0) }
    var result by remember { mutableStateOf<RandomRollCall?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loadingMembers by remember { mutableStateOf(false) }

    fun startRoll() {
        if (rolling) return
        error = null
        result = null
        if (members.isEmpty()) {
            loadingMembers = true
            scope.launch {
                try {
                    members = Repository.getMembers(classroom.classId)
                    loadingMembers = false
                    if (members.isEmpty()) {
                        error = strings.emptyClassNoRollCall
                    } else {
                        rolling = true
                    }
                } catch (e: Exception) {
                    loadingMembers = false
                    error = e.message ?: strings.actionFailed
                }
            }
        } else {
            rolling = true
        }
    }

    fun stopRoll() {
        if (!rolling) return
        rolling = false
        scope.launch {
            try {
                result = Repository.randomStudent(classroom.classId)
                error = null
            } catch (e: Exception) {
                error = e.message ?: strings.actionFailed
            }
        }
    }

    LaunchedEffect(rolling, members) {
        while (rolling && members.isNotEmpty()) {
            delay(80)
            rollingIndex = (rollingIndex + 1) % members.size
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.randomRollCall) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.padding(padding).padding(16.dp).fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(classroom.name, style = MaterialTheme.typography.titleMedium)
            Text(strings.randomRollCall, style = MaterialTheme.typography.headlineSmall)

            Card(modifier = Modifier.fillMaxWidth().height(220.dp)) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    when {
                        loadingMembers -> CircularProgressIndicator()
                        error != null -> Text(error!!, color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center, modifier = Modifier.padding(16.dp))
                        result != null -> {
                            val r = result!!
                            Column(horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(avatarEmoji(r.avatar), style = MaterialTheme.typography.displaySmall)
                                Text(displayName(r.name, r.email ?: ""), style = MaterialTheme.typography.headlineMedium)
                                Text("${strings.studentNoLabel}: ${r.studentNo ?: "-"}",
                                    style = MaterialTheme.typography.bodyMedium)
                                Text(r.email ?: "", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        rolling && members.isNotEmpty() -> {
                            val candidate = members[rollingIndex % members.size]
                            Column(horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(avatarEmoji(candidate.avatar), style = MaterialTheme.typography.displaySmall)
                                Text(displayName(candidate.name, candidate.email),
                                    style = MaterialTheme.typography.headlineMedium)
                                Text(strings.rolling, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        else -> Text(strings.startRoll, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }

            if (rolling) {
                Button(
                    onClick = { stopRoll() },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text(strings.stopRoll) }
            } else {
                Button(
                    onClick = { startRoll() },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !loadingMembers
                ) { Text(if (result != null) strings.rollAgain else strings.startRoll) }
            }
        }
    }
}
