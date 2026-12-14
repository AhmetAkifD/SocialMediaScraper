package com.socialmediascraper

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.flow.MutableStateFlow
import android.content.Context
import android.content.Intent
import com.socialmediascraper.notify.Notifier
import com.socialmediascraper.ui.FeedScreen
import com.socialmediascraper.ui.MainViewModel
import com.socialmediascraper.data.Post
import com.socialmediascraper.ui.DeepFetchScreen
import com.socialmediascraper.ui.MediaViewerScreen
import com.socialmediascraper.ui.PostScreen
import com.socialmediascraper.ui.RepliesScreen
import com.socialmediascraper.ui.SettingsScreen
import com.socialmediascraper.ui.XLoginScreen
import com.socialmediascraper.ui.theme.AppTheme

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    /** Bildirimden gelen, açılması bekleyen gönderi. */
    private val pendingPostId = MutableStateFlow<String?>(null)

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) vm.updateSettings { it.copy(notificationsEnabled = false) }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) pendingPostId.value = intent.getStringExtra(EXTRA_POST_ID)
        enableEdgeToEdge()

        if (savedInstanceState == null &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            vm.settings.value.notificationsEnabled &&
            !Notifier.canNotify(this)
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            AppTheme {
                val nav = rememberNavController()
                val snackbar = remember { SnackbarHostState() }

                LaunchedEffect(Unit) {
                    pendingPostId.collect { id ->
                        if (id != null) {
                            nav.navigate("post/$id") { launchSingleTop = true }
                            pendingPostId.value = null
                        }
                    }
                }
                LaunchedEffect(Unit) {
                    vm.refreshLoginState()
                    vm.refreshOnStart()
                    vm.messages.collect { snackbar.showSnackbar(it) }
                }

                NavHost(navController = nav, startDestination = "feed") {
                    // Yanıtlar için X girişi gerekir; giriş yoksa önce giriş ekranı açılır.
                    fun showReplies(post: Post) {
                        if (vm.xLoggedIn.value) {
                            nav.navigate("replies/${post.authorHandle}/${post.url.substringAfterLast('/')}")
                        } else {
                            vm.notify("Gönderilere gelen yanıtları görmek için X'e giriş yapın")
                            nav.navigate("login") { launchSingleTop = true }
                        }
                    }
                    fun openMedia(post: Post, index: Int) {
                        vm.openMedia(post, index)
                        nav.navigate("media") { launchSingleTop = true }
                    }
                    // Ekran kendini kapatmak istediğinde yalnızca hâlâ en üstteyse geri dön.
                    fun close(route: String) {
                        if (nav.currentDestination?.route == route) nav.popBackStack()
                    }
                    composable("feed") {
                        FeedScreen(
                            vm, snackbar,
                            onOpenSettings = { nav.navigate("settings") { launchSingleTop = true } },
                            onLogin = { nav.navigate("login") { launchSingleTop = true } },
                            onDeepFetch = { handle -> nav.navigate("deep/$handle") { launchSingleTop = true } },
                            onShowReplies = ::showReplies,
                            onOpenMedia = ::openMedia,
                        )
                    }
                    composable("settings") {
                        SettingsScreen(
                            vm, snackbar,
                            onBack = { close("settings") },
                            onLogin = { nav.navigate("login") { launchSingleTop = true } },
                        )
                    }
                    composable("login") {
                        XLoginScreen { loggedIn ->
                            vm.onLoginFinished(loggedIn)
                            close("login")
                        }
                    }
                    composable("replies/{handle}/{id}") { entry ->
                        val handle = entry.arguments?.getString("handle").orEmpty()
                        val id = entry.arguments?.getString("id").orEmpty()
                        RepliesScreen(
                            handle = handle,
                            tweetId = id,
                            initialPost = vm.posts.value.firstOrNull { it.url.endsWith("/status/$id") },
                            onBack = { nav.popBackStack() },
                            onShowReplies = ::showReplies,
                            onOpenMedia = ::openMedia,
                        )
                    }
                    composable("post/{id}") { entry ->
                        PostScreen(
                            vm = vm,
                            postId = entry.arguments?.getString("id").orEmpty(),
                            onBack = { close("post/{id}") },
                            onShowReplies = ::showReplies,
                            onOpenMedia = ::openMedia,
                        )
                    }
                    composable("media") {
                        MediaViewerScreen(vm, onBack = { close("media") })
                    }
                    composable("deep/{handle}") { entry ->
                        val handle = entry.arguments?.getString("handle").orEmpty()
                        DeepFetchScreen(vm, handle, onDone = { close("deep/{handle}") })
                    }
                }
            }
        }
    }

    // Uygulama açıkken bildirime dokunulursa (launchMode singleTop).
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_POST_ID)?.let { pendingPostId.value = it }
    }

    companion object {
        private const val EXTRA_POST_ID = "post_id"

        fun openPostIntent(context: Context, postId: String): Intent =
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_POST_ID, postId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}
