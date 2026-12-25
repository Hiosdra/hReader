package com.hiosdra.hreader.presentation.article

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hiosdra.hreader.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImageActionsDialog(
    imageUrl: String,
    isOnline: Boolean,
    onDismiss: () -> Unit,
    onView: () -> Unit,
    onCopy: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            Text(
                text = imageUrl,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.article_view_image)) },
                modifier = Modifier.clickable(role = Role.Button, onClick = onView)
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.article_copy_image_url)) },
                modifier = Modifier.clickable(role = Role.Button, onClick = onCopy)
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.article_download_image)) },
                modifier = Modifier.clickable(enabled = isOnline, role = Role.Button, onClick = onDownload)
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.article_share_image)) },
                modifier = Modifier.clickable(enabled = isOnline, role = Role.Button, onClick = onShare)
            )
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.action_close))
            }
        }
    }
}
