package com.hiosdra.hreader.presentation.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.FlowRow
import com.hiosdra.hreader.presentation.components.ReadableWidth
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.hiosdra.hreader.R
import com.hiosdra.hreader.presentation.theme.sectionCardColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class OpenDocument(val component: String, val document: LicenseDocument)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicensesScreen(navController: NavController) {
    var selectedDocument by remember { mutableStateOf<OpenDocument?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.licenses_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }
    ) { paddingValues ->
        ReadableWidth(
            modifier = Modifier.fillMaxSize().padding(paddingValues),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
        ) { readablePadding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = readablePadding,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    Text(
                        text = stringResource(R.string.licenses_description),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
                items(LICENSED_COMPONENTS, key = { it.name }) { component ->
                    LicensedComponentCard(component) { selectedDocument = OpenDocument(component.name, it) }
                }
            }
        }
    }

    selectedDocument?.let { selected ->
        LicenseDocumentDialog(
            title = "${selected.component} · ${stringResource(selected.document.label)}",
            path = selected.document.path,
            onDismiss = { selectedDocument = null }
        )
    }
}

@Composable
private fun LicensedComponentCard(component: LicensedComponent, onOpen: (LicenseDocument) -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), colors = sectionCardColors()) {
        Text(
            text = component.name,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp)
        )
        FlowRow(modifier = Modifier.padding(horizontal = 4.dp)) {
            component.documents.forEach { document ->
                TextButton(onClick = { onOpen(document) }) { Text(stringResource(document.label)) }
            }
        }
    }
}

@Composable
private fun LicenseDocumentDialog(
    title: String,
    path: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var content by remember(path) { mutableStateOf<String?>(null) }
    var loadError by remember(path) { mutableStateOf(false) }

    LaunchedEffect(path) {
        runCatching {
            withContext(Dispatchers.IO) {
                context.openAssetDocument(path)
            }
        }.onSuccess { content = it }
            .onFailure { loadError = true }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 560.dp),
                contentAlignment = Alignment.Center
            ) {
                when {
                    loadError -> Text(stringResource(R.string.licenses_load_error))
                    content == null -> CircularProgressIndicator()
                    else -> {
                        val lines = remember(content) { content.orEmpty().lineSequence().toList() }
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            items(lines) { line ->
                                Text(
                                    text = line,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}

private fun Context.openAssetDocument(path: String): String =
    assets.open(path).bufferedReader().use { it.readText() }
