package io.github.sophanitkeo.editingapp.feature.licenses

import android.content.res.AssetManager
import android.util.Log
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sophanitkeo.editingapp.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/** The fonts, songs, libraries and services the app is built with. Notices with bundled texts open in [onOpen], by id. */
@Composable
fun LicensesScreen(onBack: () -> Unit, onOpen: (noticeId: String) -> Unit) {
    val uriHandler = LocalUriHandler.current
    val resources = LocalResources.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    LicensesContent(
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onSelect = { notice ->
            val url = notice.url
            if (url == null) {
                onOpen(notice.id)
            } else {
                try {
                    uriHandler.openUri(url)
                } catch (_: IllegalArgumentException) {
                    // No browser on this phone.
                    scope.launch { snackbarHostState.showSnackbar(resources.getString(R.string.licenses_no_browser, url)) }
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicensesContent(snackbarHostState: SnackbarHostState, onBack: () -> Unit, onSelect: (Notice) -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.licenses_title)) },
                navigationIcon = { BackButton(onBack) },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            item {
                Text(
                    stringResource(R.string.licenses_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
            Notices.sections.forEach { section ->
                item(key = section.title) {
                    Text(
                        stringResource(section.title),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp)
                            .semantics { heading() },
                    )
                }
                items(section.notices, key = { it.id }) { notice ->
                    NoticeRow(notice, onClick = { onSelect(notice) })
                }
            }
        }
    }
}

@Composable
private fun NoticeRow(notice: Notice, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(noticeName(notice), style = MaterialTheme.typography.bodyLarge)
            val credit = when {
                notice.by != null && notice.license != null ->
                    stringResource(R.string.licenses_credit, notice.by, notice.license)
                else -> notice.by ?: notice.license
            }
            val secondary = MaterialTheme.colorScheme.onSurfaceVariant
            credit?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = secondary) }
            notice.about?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = secondary) }
        }
        if (notice.url != null) {
            Icon(
                Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = stringResource(R.string.licenses_opens_browser),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp),
            )
        }
    }
}

@Composable
private fun noticeName(notice: Notice): String = notice.name ?: stringResource(checkNotNull(notice.title))

@Composable
private fun BackButton(onBack: () -> Unit) {
    IconButton(onClick = onBack) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
    }
}

sealed interface LicenseTextState {
    data object Loading : LicenseTextState

    data class Ready(val blocks: List<LicenseBlock>) : LicenseTextState

    /** The notice is gone, which an update could do to one left open, or its text couldn't be read. */
    data object Unreadable : LicenseTextState
}

/** The texts of the notice [noticeId], one after the other. */
@Composable
fun LicenseScreen(noticeId: String, onBack: () -> Unit) {
    val notice = remember(noticeId) { Notices.find(noticeId) }
    val assets = LocalContext.current.assets
    val state by produceState<LicenseTextState>(LicenseTextState.Loading, notice) {
        value = if (notice == null || notice.texts.isEmpty()) LicenseTextState.Unreadable else readTexts(assets, notice)
    }
    LicenseContent(notice = notice, state = state, onBack = onBack)
}

private suspend fun readTexts(assets: AssetManager, notice: Notice): LicenseTextState = withContext(Dispatchers.IO) {
    try {
        val text = notice.texts.joinToString(TEXTS_APART) { name ->
            assets.open("${Notices.DIR}/$name").bufferedReader().use { it.readText() }
        }
        LicenseTextState.Ready(LicenseText.layOut(text))
    } catch (e: IOException) {
        Log.w(TAG, "Couldn't read the texts of ${notice.id}", e)
        LicenseTextState.Unreadable
    }
}

/** Between two texts of one notice: a rule, so a divider. */
private const val TEXTS_APART = "\n\n----------\n\n"
private const val TAG = "Licenses"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicenseContent(notice: Notice?, state: LicenseTextState, onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(notice?.let { noticeName(it) }.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { BackButton(onBack) },
            )
        },
    ) { padding ->
        val modifier = Modifier
            .fillMaxSize()
            .padding(padding)
        when (state) {
            LicenseTextState.Loading -> Box(modifier, contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            LicenseTextState.Unreadable -> Box(modifier.padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.license_unreadable),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
            }
            is LicenseTextState.Ready -> LazyColumn(modifier, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
                notice?.by?.let { by ->
                    item {
                        Text(
                            stringResource(R.string.licenses_by, by),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                }
                items(state.blocks, contentType = { it.javaClass }) { block -> Block(block) }
            }
        }
    }
}

@Composable
private fun Block(block: LicenseBlock) {
    when (block) {
        is LicenseBlock.Heading -> Text(
            block.text,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier
                .padding(top = 12.dp, bottom = 4.dp)
                .semantics { heading() },
        )
        is LicenseBlock.Paragraph -> SelectionContainer {
            Text(block.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 6.dp))
        }
        LicenseBlock.Divider -> HorizontalDivider(Modifier.padding(vertical = 12.dp))
    }
}
