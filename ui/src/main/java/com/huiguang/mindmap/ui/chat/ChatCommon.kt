package com.huiguang.mindmap.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.huiguang.mindmap.ui.glass.GlassSurface
import com.huiguang.mindmap.ui.glass.LocalPageBackdrop
import com.huiguang.mindmap.ui.glass.SurfaceKind
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalChePalette
import kotlinx.coroutines.launch

/** Who wrote a [ChatMessage]. */
enum class ChatRole { USER, ASSISTANT }

/**
 * One bubble. [text] is observable because the streaming reply mutates it in
 * place (one list element, updated per chunk) — rebuilding the list per token
 * would lose the scroll position and flicker.
 */
class ChatMessage(val role: ChatRole, initial: String = "") {
    var text by mutableStateOf(initial)

    /** Shown under an assistant bubble: model, backend, timings, length. */
    var meta by mutableStateOf<String?>(null)

    /** True when the user attached an image to this turn. */
    var hadImage by mutableStateOf(false)
}

/**
 * The conversation list.
 *
 * **Scrolling rule (1.3.81 bug fix):** while a reply streams, new chunks keep the
 * *newest* line visible only as long as the user is at the bottom. As soon as they
 * drag upwards, auto-follow stops — otherwise every chunk yanked the list back and
 * the newest text could never be read. A 「最新」 chip appears while detached and
 * jumps back to the live edge.
 */
@Composable
fun ChatTranscript(
    messages: List<ChatMessage>,
    streaming: Boolean,
    modifier: Modifier = Modifier,
    empty: @Composable BoxScope.() -> Unit,
) {
    val p = LocalChePalette.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var autoFollow by remember { mutableStateOf(true) }
    val lastLength = messages.lastOrNull()?.text?.length ?: 0

    val atBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            if (info.visibleItemsInfo.isEmpty()) return@derivedStateOf true
            val lastVisible = info.visibleItemsInfo.last()
            lastVisible.index == messages.lastIndex &&
                lastVisible.offset + lastVisible.size <= info.viewportEndOffset + 48
        }
    }

    // Scrolling up detaches; coming back to the bottom re-attaches. Programmatic
    // scrollToItem is not a user scroll, so this only reacts to gestures/flings.
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress to atBottom }.collect { (scrolling, bottom) ->
            if (scrolling && !bottom) autoFollow = false
            if (bottom) autoFollow = true
        }
    }
    // A new user message always means "show me what happens next".
    LaunchedEffect(messages.size) {
        if (messages.lastOrNull()?.role == ChatRole.USER) autoFollow = true
    }
    // Follow the stream only when attached. `Int.MAX_VALUE/2` makes the list clamp to
    // the END of the last item, i.e. the newest text — not the top of a long reply.
    LaunchedEffect(messages.size, lastLength, autoFollow) {
        if (!autoFollow || messages.isEmpty()) return@LaunchedEffect
        listState.scrollToItem(messages.lastIndex, Int.MAX_VALUE / 2)
    }

    Box(modifier = modifier.fillMaxWidth()) {
        if (messages.isEmpty()) {
            empty()
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(GlassTokens.Space.s),
            ) {
                itemsIndexed(messages) { index, message ->
                    MessageBubble(
                        message = message,
                        streaming = streaming && index == messages.lastIndex &&
                            message.role == ChatRole.ASSISTANT,
                    )
                }
            }
        }

        if (!autoFollow && messages.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = GlassTokens.Space.s)
                    .clip(RoundedCornerShape(GlassTokens.Radius.capsule))
                    .background(p.accent)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        autoFollow = true
                        scope.launch {
                            listState.scrollToItem(messages.lastIndex, Int.MAX_VALUE / 2)
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.ArrowDownward,
                    contentDescription = "回到最新",
                    tint = Color.White,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.size(4.dp))
                Text(
                    text = if (streaming) "最新内容" else "回到底部",
                    color = Color.White,
                    fontSize = GlassTokens.Font.micro,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage, streaming: Boolean) {
    val p = LocalChePalette.current
    val user = message.role == ChatRole.USER
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (user) Arrangement.End else Arrangement.Start,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = GlassTokens.Radius.card,
                        topEnd = GlassTokens.Radius.card,
                        bottomStart = if (user) GlassTokens.Radius.card else 6.dp,
                        bottomEnd = if (user) 6.dp else GlassTokens.Radius.card,
                    ),
                )
                .background(
                    if (user) {
                        p.accent.copy(alpha = 0.16f)
                    } else {
                        // A plain white bubble on the white panel disappears; a very light
                        // ink tint + hairline border keeps the answer readable as a bubble.
                        p.textPrimary.copy(alpha = 0.05f)
                    },
                )
                .border(
                    GlassTokens.StrokeWidth,
                    if (user) Color.Transparent else p.glassBorder,
                    RoundedCornerShape(GlassTokens.Radius.card),
                )
                .padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            val shown = if (streaming && message.text.isNotEmpty()) "${message.text}▌" else message.text
            SelectionContainer {
                Text(
                    text = shown.ifEmpty { "…" },
                    color = p.textPrimary,
                    fontSize = GlassTokens.Font.body,
                    lineHeight = GlassTokens.Font.body * 1.5f,
                )
            }
            if (message.hadImage) {
                Spacer(Modifier.size(4.dp))
                Text(
                    text = "已附加图片",
                    color = p.textTertiary,
                    fontSize = GlassTokens.Font.micro,
                )
            }
            message.meta?.let { meta ->
                Spacer(Modifier.size(4.dp))
                Text(text = meta, color = p.textTertiary, fontSize = GlassTokens.Font.micro)
            }
        }
    }
}

/**
 * Input row: optional leading slot (image attach), growing text field, send / stop.
 * Kept in this package so every chat surface has the same keyboard behaviour.
 */
@Composable
fun ChatComposer(
    value: String,
    enabled: Boolean,
    running: Boolean,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "输入消息…",
    leading: (@Composable () -> Unit)? = null,
) {
    val p = LocalChePalette.current
    val bd = LocalPageBackdrop.current
    val shape = RoundedCornerShape(GlassTokens.Radius.capsule)
    val container = modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
    val inputRow: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leading?.invoke()
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 6.dp),
            enabled = enabled,
            textStyle = TextStyle(
                color = p.textPrimary,
                fontSize = GlassTokens.Font.body,
                lineHeight = GlassTokens.Font.body * 1.4f,
            ),
            cursorBrush = SolidColor(p.accent),
            maxLines = 5,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { if (enabled && value.isNotBlank()) onSend() }),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            color = p.textTertiary,
                            fontSize = GlassTokens.Font.body,
                        )
                    }
                    inner()
                }
            },
        )
        Spacer(Modifier.size(6.dp))
        if (running) {
            Box(
                modifier = Modifier
                    .heightIn(min = 36.dp)
                    .clip(RoundedCornerShape(GlassTokens.Radius.capsule))
                    .background(p.accent.copy(alpha = 0.16f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onStop,
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "停止",
                    color = p.accent,
                    fontSize = GlassTokens.Font.caption,
                    fontWeight = FontWeight.Medium,
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(if (enabled && value.isNotBlank()) p.accent else p.accent.copy(alpha = 0.30f))
                    .clickable(
                        enabled = enabled && value.isNotBlank(),
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onSend,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Send,
                    contentDescription = "发送",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
    }
    // 1.3.86: a real, visible input box — material edge when a page backdrop exists,
    // otherwise a solid card + hairline (glassFill/glassBorder was invisible on light).
    if (bd != null) {
        GlassSurface(
            backdrop = bd,
            modifier = container,
            corner = GlassTokens.Radius.capsule,
            kind = SurfaceKind.ELEVATED,
            edgeColor = p.textPrimary.copy(alpha = 0.14f),
            content = inputRow,
        )
    } else {
        Box(
            modifier = container
                .clip(shape)
                .background(p.cardSurface)
                .border(GlassTokens.StrokeWidth, p.textPrimary.copy(alpha = 0.14f), shape),
            content = inputRow,
        )
    }
}
