package com.kreader.knowledge.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kreader.AppContainer
import com.kreader.BookJump
import com.kreader.ui.theme.LocalReaderColors

/** A book's knowledge center reached from the library, with no need to open the book first. */
@Composable
fun KnowledgeScreen(
    container: AppContainer,
    bookId: String,
    onBack: () -> Unit,
    onOpenInReader: () -> Unit,
) {
    val vm: KnowledgeViewModel = viewModel(factory = KnowledgeViewModel.factory(container, bookId))
    val state by vm.state.collectAsStateWithLifecycle()
    val colors = LocalReaderColors.current

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.paper)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Row(
            Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar à biblioteca")
            }
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text("Central do livro", style = MaterialTheme.typography.titleMedium)
                Text(
                    state.book?.title.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        KnowledgePanel(
            state = state,
            vm = vm,
            pageNumber = { it.pageHint },
            isOrphan = { false },
            onOpen = { item ->
                container.pendingJump.value = BookJump(bookId, item.anchor)
                onOpenInReader()
            },
            title = null,
        )
    }
}

fun copyText(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("KReader", text))
    // Android 13+ shows its own confirmation for clipboard writes.
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, "Copiado", Toast.LENGTH_SHORT).show()
    }
}

fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(send, null))
}
