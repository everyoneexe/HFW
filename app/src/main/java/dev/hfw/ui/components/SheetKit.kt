package dev.hfw.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/*
 * The templates every bottom sheet is made from. A sheet is ONE bottom sheet that holds pages: going deeper (a chooser, an
 * editor, a manual add) slides the next page in inside the same sheet and the back arrow, Back button or back gesture slides
 * it out again. Nothing opens a second sheet on top of the first.
 */

/** The sheet itself: nothing but the frame and the padding. Put pages inside it. */
@Composable
fun SheetShell(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 24.dp, vertical = 8.dp), content = content)
    }
}

/** A sheet with a single page: [SheetShell] + [SheetPage]. */
@Composable
fun TitledSheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    SheetShell(onDismiss) { SheetPage(title, content = content) }
}

/** The title (with a back arrow when [onBack] is given) and the spaced column the page's rows go in. */
@Composable
fun SheetPage(title: String, onBack: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = androidx.compose.ui.res.stringResource(dev.hfw.R.string.pack_back))
            }
        }
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    }
    Spacer(Modifier.height(12.dp))
    CompositionLocalProvider(LocalSegments provides null) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
    Spacer(Modifier.height(8.dp))
}

/**
 * Shows [page] and slides to the next one when it changes: deeper pages (higher [depth]) come in from the right, going back
 * goes the other way. State that must survive a page change lives above this call.
 */
@Composable
fun <P> Paged(page: P, depth: (P) -> Int, modifier: Modifier = Modifier, content: @Composable (P) -> Unit) {
    AnimatedContent(
        targetState = page,
        modifier = modifier.fillMaxWidth(),
        transitionSpec = {
            val deeper = depth(targetState) > depth(initialState)
            (slideInHorizontally(tween(280)) { if (deeper) it else -it / 3 } + fadeIn(tween(220))) togetherWith
                (slideOutHorizontally(tween(280)) { if (deeper) -it / 3 else it } + fadeOut(tween(140))) using
                SizeTransform(clip = true)
        },
        label = "sheetPage",
    ) { Column(Modifier.fillMaxWidth()) { content(it) } }
}

/** The rounded search field of the Apps screen, for lists inside sheets. */
@Composable
fun SearchPill(query: String, onQuery: (String) -> Unit, hint: String, modifier: Modifier = Modifier) {
    TextField(
        value = query,
        onValueChange = onQuery,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        shape = CircleShape,
        placeholder = { Text(hint) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) { Icon(Icons.Rounded.Close, contentDescription = null) }
        },
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
            errorIndicatorColor = Color.Transparent,
        ),
    )
}
