package com.socialmediascraper.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socialmediascraper.data.Post

/** Tek bir kayıtlı gönderiyi gösterir; bildirime dokunulunca açılır. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostScreen(
    vm: MainViewModel,
    postId: String,
    onBack: () -> Unit,
    onShowReplies: (Post) -> Unit,
    onOpenMedia: (Post, Int) -> Unit,
) {
    val posts by vm.posts.collectAsStateWithLifecycle()
    val post = posts.firstOrNull { it.id == postId }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Gönderi") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") } },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (post == null) {
                Text(
                    "Gönderi artık cihazda kayıtlı değil (temizlenmiş ya da hesap kaldırılmış olabilir).",
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(24.dp),
                )
            } else {
                PostCard(post, onShowReplies = onShowReplies, onOpenMedia = onOpenMedia)
                OutlinedButton(onClick = { onShowReplies(post) }, modifier = Modifier.padding(16.dp)) {
                    Text(if (post.replyCount > 0) "Yanıtları göster (${formatCount(post.replyCount)})" else "Yanıtları göster")
                }
            }
        }
    }
}
