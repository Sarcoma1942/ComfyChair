package sh.hnet.comfychair.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.StoryText
import sh.hnet.comfychair.model.TavernChat
import sh.hnet.comfychair.ui.components.cards.CardSheetFrame
import sh.hnet.comfychair.util.SillyTavern

/** As many of the last messages are chosen to begin with */
private const val LAST = 40

/** A chat picked from SillyTavern, and how much of it, as a story: given to [onPick] with a title. */
@Composable
fun TavernSheet(onPick: (title: String, text: String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var chats by remember { mutableStateOf<List<SillyTavern.Chat>?>(null) }
    var chat by remember { mutableStateOf<SillyTavern.Chat?>(null) }
    var messages by remember { mutableStateOf<List<TavernChat.Message>?>(null) }
    var trouble by remember { mutableStateOf<SillyTavern.Trouble?>(null) }
    var setting by remember { mutableStateOf(false) }
    var tries by remember { mutableIntStateOf(0) }
    LaunchedEffect(tries, chat) {
        trouble = null
        messages = null
        try {
            val picked = chat
            if (picked != null) messages = SillyTavern.messages(context, picked) else if (chats == null) chats = SillyTavern.chats(context)
        } catch (e: SillyTavern.Failed) {
            trouble = e.trouble
        }
    }
    val picked = chat
    CardSheetFrame(picked?.let { it.title.ifEmpty { it.who } } ?: stringResource(R.string.tavern_title), onDismiss = onDismiss) {
        val wrong = trouble
        val list = chats
        when {
            wrong != null || setting -> Address(wrong) {
                setting = false
                chats = null
                tries++
            }
            picked == null && list == null || picked != null && messages == null -> {
                Text(stringResource(R.string.tavern_loading), style = MaterialTheme.typography.bodyMedium)
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            picked == null -> {
                if (list.isNullOrEmpty()) Text(stringResource(R.string.tavern_none), style = MaterialTheme.typography.bodyMedium)
                else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp)) {
                    items(list, key = { "${it.group}/${it.avatar}/${it.file}" }) { one -> ChatRow(one) { chat = one } }
                }
                TextButton(onClick = { setting = true }) { Text(stringResource(R.string.tavern_change_address)) }
            }
            else -> Portion(messages.orEmpty(), onBack = { chat = null }) { me, some ->
                val names = some.map { if (it.mine) me else it.name }.distinct()
                onPick(picked.title.ifEmpty { if (names.size in 2..3) names.joinToString(" & ") else picked.who }, TavernChat.story(some, me))
            }
        }
    }
}

@Composable
private fun ChatRow(chat: SillyTavern.Chat, onClick: () -> Unit) {
    val picture by produceState<ImageBitmap?>(null, chat.avatar) {
        value = chat.avatar?.let { SillyTavern.picture(it) }?.let { bytes -> withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() } }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClick = onClick).padding(12.dp)
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
            picture?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize()) }
                ?: Icon(Icons.Rounded.Person, contentDescription = null)
        }
        Column(Modifier.weight(1f)) {
            Text(listOf(chat.who, chat.title).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(chat.last, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(pluralStringResource(R.plurals.tavern_messages, chat.count, chat.count), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** From which message to which, and what the user is called in the story. */
@Composable
private fun Portion(messages: List<TavernChat.Message>, onBack: () -> Unit, onPick: (String, List<TavernChat.Message>) -> Unit) {
    if (messages.isEmpty()) {
        Text(stringResource(R.string.tavern_empty), style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = onBack) { Text(stringResource(R.string.tavern_back)) }
        return
    }
    val end = messages.lastIndex
    var range by remember(messages) { mutableStateOf((end - LAST + 1).coerceAtLeast(0).toFloat()..end.toFloat()) }
    var me by remember(messages) { mutableStateOf(TavernChat.me(messages)) }
    val from = range.start.roundToInt().coerceIn(0, end)
    val to = range.endInclusive.roundToInt().coerceIn(from, end)
    val some = messages.subList(from, to + 1)
    Text(stringResource(R.string.tavern_how_much), style = MaterialTheme.typography.titleSmall)
    Peek(R.string.tavern_from, from + 1, messages[from])
    Peek(R.string.tavern_to, to + 1, messages[to])
    if (end > 0) RangeSlider(range, onValueChange = { range = it }, valueRange = 0f..end.toFloat(), steps = (end - 1).coerceAtLeast(0).takeIf { it <= 60 } ?: 0)
    val words = remember(some.size, from) { some.sumOf { StoryText.words(it.text) } }
    Text(
        pluralStringResource(R.plurals.tavern_messages, some.size, some.size) + " · " + pluralStringResource(R.plurals.tale_words, words, words),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    if (messages.any { it.mine }) OutlinedTextField(me, { me = it }, singleLine = true, label = { Text(stringResource(R.string.tavern_me)) }, modifier = Modifier.fillMaxWidth())
    Button(onClick = { onPick(me.trim(), some) }, enabled = me.isNotBlank() || messages.none { it.mine }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(20.dp))
        Text(stringResource(R.string.tavern_use), modifier = Modifier.padding(start = 8.dp))
    }
    TextButton(onClick = onBack) { Text(stringResource(R.string.tavern_back)) }
}

@Composable
private fun Peek(label: Int, number: Int, message: TavernChat.Message) = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(12.dp)
) {
    Text(stringResource(label, number, message.name), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    Text(message.text.replace("*", "").replace('\n', ' '), style = MaterialTheme.typography.bodySmall, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

/** Where SillyTavern is, after what went [wrong], with the sign-in if it wants one. */
@Composable
private fun Address(wrong: SillyTavern.Trouble?, onTry: () -> Unit) {
    val context = LocalContext.current
    val signIn = wrong == SillyTavern.Trouble.SIGN_IN || wrong == SillyTavern.Trouble.WRONG_SIGN_IN
    var address by remember { mutableStateOf(SillyTavern.address(context)) }
    var user by remember { mutableStateOf(SillyTavern.user(context)) }
    var password by remember { mutableStateOf("") }
    if (wrong != null) Text(
        stringResource(
            when (wrong) {
                SillyTavern.Trouble.NO_ANSWER -> R.string.tavern_no_answer
                SillyTavern.Trouble.REFUSED -> R.string.tavern_refused
                SillyTavern.Trouble.SIGN_IN -> R.string.tavern_sign_in
                SillyTavern.Trouble.WRONG_SIGN_IN -> R.string.tavern_wrong_sign_in
                SillyTavern.Trouble.NOT_TAVERN -> R.string.tavern_not_it
            }
        ), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error
    )
    OutlinedTextField(
        address, { address = it }, singleLine = true, label = { Text(stringResource(R.string.tavern_address)) }, placeholder = { Text("http://192.168.1.10:8000") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth()
    )
    if (signIn) {
        OutlinedTextField(user, { user = it }, singleLine = true, label = { Text(stringResource(R.string.tavern_user)) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            password, { password = it }, singleLine = true, label = { Text(stringResource(R.string.tavern_password)) }, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth()
        )
    }
    Button(onClick = {
        SillyTavern.setAddress(context, address)
        if (signIn) SillyTavern.setLogin(context, user, password)
        onTry()
    }, enabled = address.isNotBlank(), modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.tavern_connect)) }
}
