package top.suzhelan.bili.biz.message.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import top.suzhelan.bili.biz.message.entity.InboxMessage
import top.suzhelan.bili.biz.message.entity.MessageTab
import top.suzhelan.bili.biz.message.viewmodel.MessageViewModel
import top.suzhelan.bili.shared.auth.config.LoginMapper
import top.suzhelan.bili.shared.common.ui.AppScaffold
import top.suzhelan.bili.shared.navigation.LocalNavigation
import top.suzhelan.bili.shared.navigation.SharedScreen
import top.suzhelan.bili.shared.navigation.currentOrThrow

@Composable
fun MessageNavigationIcon(icon: ImageVector, viewModel: MessageViewModel) {
    val isLoggedIn by LoginMapper.isLoginState
    val unread by viewModel.unread.collectAsStateWithLifecycle()
    val hasUnread = isLoggedIn && unread.values.any { it > 0 }
    LifecycleResumeEffect(isLoggedIn, viewModel) {
        viewModel.onResume()
        onPauseOrDispose { }
    }
    BadgedBox(badge = { if (hasUnread) Badge() }) {
        Icon(icon, contentDescription = if (hasUnread) "消息，有未读消息" else "消息")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessageContent(viewModel: MessageViewModel) {
    val navigation = LocalNavigation.currentOrThrow
    val isLoggedIn by LoginMapper.isLoginState
    val unread by viewModel.unread.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(MessageTab.Private) }
    val tabState = rememberSaveableStateHolder()

    AppScaffold(topBar = { TopAppBar(title = { Text("我的消息") }) }) {
        if (!isLoggedIn) {
            MessageLoginPrompt { navigation.push(SharedScreen.Login) }
        } else {
            LifecycleResumeEffect(tab, viewModel) {
                viewModel.openTab(tab)
                onPauseOrDispose { }
            }
            Column(Modifier.fillMaxSize()) {
                SecondaryScrollableTabRow(selectedTabIndex = tab.ordinal, edgePadding = 0.dp) {
                    MessageTab.entries.forEach { item ->
                        Tab(
                            selected = item == tab,
                            onClick = { tab = item },
                            text = {
                                val count = unread[item] ?: 0
                                BadgedBox(badge = {
                                    if (count > 0) Badge { Text(if (count > 99) "99+" else count.toString()) }
                                }) {
                                    Text(item.title, maxLines = 1)
                                }
                            },
                        )
                    }
                }
                tabState.SaveableStateProvider(tab.name) {
                    MessageList(
                        pager = viewModel.pages.getValue(tab),
                        modifier = Modifier.weight(1f),
                        key = InboxMessage::id,
                    ) { message ->
                        InboxRow(message, tab, message.target?.let { target ->
                            { navigation.push(target) }
                        })
                    }
                }
            }
        }
    }
}

@Composable
private fun InboxRow(message: InboxMessage, tab: MessageTab, onClick: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val click = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    Row(
        modifier = Modifier.fillMaxWidth().then(click)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        val avatar = Modifier.size(40.dp).clip(CircleShape)
        if (message.avatar.isBlank()) {
            Box(
                avatar.background(colors.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (tab == MessageTab.System) Icons.Outlined.NotificationsNone else Icons.Outlined.PersonOutline,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                )
            }
        } else {
            AsyncImage(
                message.avatar,
                contentDescription = null,
                modifier = avatar,
                contentScale = ContentScale.Crop
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    message.title,
                    modifier = Modifier.weight(1f),
                    style = typography.titleSmall,
                    fontWeight = if (message.unread > 0) FontWeight.Bold else null,
                    maxLines = if (tab == MessageTab.System) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (message.time.isNotBlank()) {
                    Text(
                        message.time,
                        style = typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }
            if (message.text.isNotBlank()) {
                Text(
                    message.text,
                    style = typography.bodyMedium,
                    maxLines = if (tab == MessageTab.Private) 1 else Int.MAX_VALUE,
                    overflow = TextOverflow.Ellipsis,
                    color = if (tab == MessageTab.Private) colors.onSurfaceVariant else colors.onSurface,
                )
            }
            if (message.reference.isNotBlank()) {
                Text(
                    message.reference,
                    style = typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        if (message.unread > 0) {
            Badge { Text(if (message.unread > 99) "99+" else message.unread.toString()) }
        }
        if (message.cover.isNotBlank()) {
            AsyncImage(
                message.cover,
                contentDescription = null,
                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)),
                contentScale = ContentScale.Crop,
            )
        }
    }
    HorizontalDivider(Modifier.padding(start = 68.dp, end = 16.dp), color = colors.outlineVariant)
}
