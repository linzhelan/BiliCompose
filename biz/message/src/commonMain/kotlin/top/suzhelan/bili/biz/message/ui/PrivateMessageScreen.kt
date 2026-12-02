package top.suzhelan.bili.biz.message.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import top.suzhelan.bili.biz.message.entity.PrivateMessage
import top.suzhelan.bili.biz.message.viewmodel.PrivateMessageViewModel
import top.suzhelan.bili.shared.auth.config.LoginMapper
import top.suzhelan.bili.shared.common.ui.AppScaffold
import top.suzhelan.bili.shared.common.ui.TitleUI
import top.suzhelan.bili.shared.common.util.TimeUtils
import top.suzhelan.bili.shared.navigation.LocalNavigation
import top.suzhelan.bili.shared.navigation.SharedScreen
import top.suzhelan.bili.shared.navigation.currentOrThrow

@Composable
fun PrivateMessageScreen(conversation: SharedScreen.PrivateMessage) {
    val navigation = LocalNavigation.currentOrThrow
    val isLoggedIn by LoginMapper.isLoginState
    AppScaffold(topBar = { TitleUI(conversation.title, navigation::pop) }) {
        if (!isLoggedIn) {
            MessageLoginPrompt { navigation.push(SharedScreen.Login) }
        } else {
            val mid = LoginMapper.getMid()
            val viewModel =
                viewModel(key = mid.toString()) { PrivateMessageViewModel(conversation, mid) }
            LifecycleResumeEffect(viewModel) {
                viewModel.messages.load()
                onPauseOrDispose { }
            }
            MessageList(
                pager = viewModel.messages,
                reverseLayout = true,
                key = PrivateMessage::id
            ) { message ->
                PrivateMessageBubble(message, isMine = message.senderId == mid) { target ->
                    navigation.push(target)
                }
            }
        }
    }
}

@Composable
private fun PrivateMessageBubble(
    message: PrivateMessage,
    isMine: Boolean,
    onOpen: (SharedScreen) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val target = message.target
    val click = if (target != null) Modifier.clickable { onOpen(target) } else Modifier
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 320.dp),
            shape = RoundedCornerShape(12.dp),
            color = if (isMine) colors.primaryContainer else colors.surfaceContainer,
            contentColor = if (isMine) colors.onPrimaryContainer else colors.onSurface,
        ) {
            Column(
                modifier = click.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (message.image.isNotBlank()) {
                    AsyncImage(
                        message.image,
                        contentDescription = message.text,
                        modifier = Modifier.widthIn(max = 220.dp).heightIn(max = 220.dp),
                        contentScale = ContentScale.Fit,
                    )
                }
                Text(message.text, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (message.time > 0) {
            Text(
                TimeUtils.formatTime(message.time),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}
