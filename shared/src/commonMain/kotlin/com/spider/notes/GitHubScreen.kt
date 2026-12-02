package com.spider.notes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
fun GitHubScreen(sync: NoteSync, settings: SyncSettings?, onBack: () -> Unit, onChanged: () -> Unit) {
    val scope = rememberCoroutineScope()
    var repository by remember { mutableStateOf(settings?.repository.orEmpty()) }
    var branch by remember { mutableStateOf(settings?.branch.orEmpty()) }
    var folder by remember { mutableStateOf(settings?.folder.orEmpty()) }
    var token by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp, bottom = 8.dp)) {
            IconButton(onClick = onBack) {
                Icon(NoteIcons.Back, contentDescription = "Back to notes", tint = Obsidian.Text)
            }
        }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("GitHub sync", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Obsidian.TextBright)
            Text(
                "Sync pulls notes changed on GitHub and pushes your edits as one commit. Only .md files are synced; hidden folders like .obsidian are skipped.",
                fontSize = 15.sp,
                lineHeight = 22.sp,
                color = Obsidian.TextMuted,
            )

            Field("Repository", repository, { repository = it }, placeholder = "owner/name")
            Field("Branch", branch, { branch = it }, placeholder = "Default branch")
            Field("Folder in repository", folder, { folder = it }, placeholder = "Whole repository")
            Field(
                label = "Personal access token",
                value = token,
                onValueChange = { token = it },
                placeholder = if (settings != null) "Saved. Leave empty to keep it" else "github_pat_…",
                secret = true,
            )
            Text(
                "Create one on github.com: Settings › Developer settings › Fine-grained tokens › Generate. Under Repository access pick only this repository, and under Permissions set Contents to Read and write.",
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = Obsidian.TextDim,
            )

            error?.let { Text(it, fontSize = 14.sp, lineHeight = 20.sp, color = Obsidian.AccentText) }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (checking) {
                    CircularProgressIndicator(Modifier.size(24.dp), color = Obsidian.AccentText, strokeWidth = 2.dp)
                } else {
                    PillButton("Save", NoteIcons.Check) {
                        checking = true
                        error = null
                        scope.launch {
                            try {
                                sync.connect(repository, branch, folder, token.ifBlank { null })
                                onChanged()
                            } catch (e: SyncException) {
                                error = e.message
                            } catch (e: Exception) {
                                error = "Couldn't connect: ${e.message ?: e::class.simpleName}"
                            } finally {
                                checking = false
                            }
                        }
                    }
                }
                if (settings != null && !checking) {
                    Spacer(Modifier.size(12.dp))
                    TextButton(onClick = {
                        sync.disconnect()
                        onChanged()
                    }) {
                        Text("Disconnect", fontSize = 15.sp, color = Obsidian.TextMuted)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    secret: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        placeholder = { Text(placeholder, color = Obsidian.TextFaint) },
        singleLine = true,
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = if (secret) KeyboardType.Password else KeyboardType.Uri,
        ),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Obsidian.Text,
            unfocusedTextColor = Obsidian.Text,
            focusedBorderColor = Obsidian.Accent,
            unfocusedBorderColor = Obsidian.Border,
            focusedLabelColor = Obsidian.AccentText,
            unfocusedLabelColor = Obsidian.TextMuted,
            cursorColor = Obsidian.AccentText,
        ),
    )
}
