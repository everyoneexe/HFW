package dev.hfw.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.hfw.HfwViewModel
import dev.hfw.R
import dev.hfw.app.CalendarFamilies
import dev.hfw.app.IconPackRepo
import java.util.Calendar

/**
 * A page of the Change icon sheet: the day-by-day calendar icon series of the icon packs, each shown as today's picture.
 * Picking one puts today's picture on the app and keeps the day current from then on.
 */
@Composable
fun CalendarIconPage(
    vm: HfwViewModel,
    repo: IconPackRepo,
    onPick: (pack: String, format: String) -> Unit,
    onBack: () -> Unit,
) {
    val packs by produceState<List<HfwViewModel.CalendarPack>?>(null) { value = vm.calendarPacks() }
    val today = remember { Calendar.getInstance().get(Calendar.DAY_OF_MONTH) }
    SheetPage(stringResource(R.string.calendar_title), onBack, fill = true) {
        Text(
            stringResource(R.string.calendar_help),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 10.dp),
        )
        val list = packs
        when {
            list == null -> Unit
            list.isEmpty() -> Text(
                stringResource(R.string.calendar_none),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(24.dp),
            )
            else -> LazyColumn(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list, key = { it.pkg }) { p ->
                    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Column(Modifier.fillMaxWidth().padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                PackAppIcon(p.pkg, 32.dp)
                                Spacer(Modifier.width(12.dp))
                                Text(p.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                for (format in p.families) {
                                    Box(
                                        Modifier.size(68.dp).clip(RoundedCornerShape(16.dp)).clickable { onPick(p.pkg, format) },
                                        contentAlignment = Alignment.Center,
                                    ) { PackThumb(repo, p.pkg, CalendarFamilies.nameFor(format, today), 52.dp) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The calendar page for [ChangeIconPages], or null while no installed pack has a day-by-day calendar series. */
@Composable
fun rememberCalendarPage(vm: HfwViewModel, onPick: (pack: String, format: String) -> Unit): (@Composable (onBack: () -> Unit, onDone: () -> Unit) -> Unit)? {
    val has by produceState(false) { value = vm.calendarPacks().isNotEmpty() }
    val pick by androidx.compose.runtime.rememberUpdatedState(onPick)
    if (!has) return null
    val page: @Composable (onBack: () -> Unit, onDone: () -> Unit) -> Unit = { back, done ->
        CalendarIconPage(vm, vm.iconPackRepo, onPick = { p, f -> pick(p, f); done() }, onBack = back)
    }
    return page
}
