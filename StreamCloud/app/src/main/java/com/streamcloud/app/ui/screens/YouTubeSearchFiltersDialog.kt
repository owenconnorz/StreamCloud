package com.streamcloud.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.streamcloud.app.data.youtube.YouTubeSearchFilters

@Composable
internal fun YouTubeSearchFiltersDialog(
    filters: YouTubeSearchFilters,
    onDismiss: () -> Unit,
    onApply: (YouTubeSearchFilters) -> Unit,
) {
    var draft = androidx.compose.runtime.remember(filters) {
        androidx.compose.runtime.mutableStateOf(filters)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Search filters") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FilterGroup(
                    "Type",
                    listOf("All", "Videos", "Channels", "Playlists", "Movies", "Shorts"),
                    draft.value.type.label(),
                ) { choice ->
                    draft.value = draft.value.copy(
                        type = when (choice) {
                            "Videos" -> YouTubeSearchFilters.Type.Videos
                            "Channels" -> YouTubeSearchFilters.Type.Channels
                            "Playlists" -> YouTubeSearchFilters.Type.Playlists
                            "Movies" -> YouTubeSearchFilters.Type.Movies
                            "Shorts" -> YouTubeSearchFilters.Type.Shorts
                            else -> YouTubeSearchFilters.Type.All
                        },
                    )
                }
                FilterGroup(
                    "Duration",
                    listOf("Any", "Under 3 min", "3–20 min", "Over 20 min"),
                    draft.value.duration.label(),
                ) { choice ->
                    draft.value = draft.value.copy(
                        duration = when (choice) {
                            "Under 3 min" -> YouTubeSearchFilters.Duration.UnderThreeMinutes
                            "3–20 min" -> YouTubeSearchFilters.Duration.ThreeToTwentyMinutes
                            "Over 20 min" -> YouTubeSearchFilters.Duration.OverTwentyMinutes
                            else -> YouTubeSearchFilters.Duration.Any
                        },
                    )
                }
                FilterGroup(
                    "Upload date",
                    listOf("Any", "Today", "This week", "This month", "This year"),
                    draft.value.uploadDate.label(),
                ) { choice ->
                    draft.value = draft.value.copy(
                        uploadDate = when (choice) {
                            "Today" -> YouTubeSearchFilters.UploadDate.Today
                            "This week" -> YouTubeSearchFilters.UploadDate.ThisWeek
                            "This month" -> YouTubeSearchFilters.UploadDate.ThisMonth
                            "This year" -> YouTubeSearchFilters.UploadDate.ThisYear
                            else -> YouTubeSearchFilters.UploadDate.Any
                        },
                    )
                }
                FilterGroup(
                    "Sort by",
                    listOf("Relevance", "Most viewed"),
                    if (draft.value.sortByViews) "Most viewed" else "Relevance",
                ) { choice ->
                    draft.value = draft.value.copy(sortByViews = choice == "Most viewed")
                }
                Text("Features", style = MaterialTheme.typography.titleSmall)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FeatureChip("Live", draft.value.live) {
                        draft.value = draft.value.copy(live = !draft.value.live)
                    }
                    FeatureChip("HD", draft.value.hd) {
                        draft.value = draft.value.copy(hd = !draft.value.hd)
                    }
                    FeatureChip("Subtitles", draft.value.subtitles) {
                        draft.value = draft.value.copy(subtitles = !draft.value.subtitles)
                    }
                    FeatureChip("CC", draft.value.creativeCommons) {
                        draft.value = draft.value.copy(creativeCommons = !draft.value.creativeCommons)
                    }
                    FeatureChip("3D", draft.value.threeD) {
                        draft.value = draft.value.copy(threeD = !draft.value.threeD)
                    }
                    FeatureChip("Purchased", draft.value.purchased) {
                        draft.value = draft.value.copy(purchased = !draft.value.purchased)
                    }
                    FeatureChip("4K", draft.value.fourK) {
                        draft.value = draft.value.copy(fourK = !draft.value.fourK)
                    }
                    FeatureChip("360°", draft.value.threeSixty) {
                        draft.value = draft.value.copy(threeSixty = !draft.value.threeSixty)
                    }
                    FeatureChip("Location", draft.value.location) {
                        draft.value = draft.value.copy(location = !draft.value.location)
                    }
                    FeatureChip("HDR", draft.value.hdr) {
                        draft.value = draft.value.copy(hdr = !draft.value.hdr)
                    }
                    FeatureChip("VR180", draft.value.vr180) {
                        draft.value = draft.value.copy(vr180 = !draft.value.vr180)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(draft.value) }) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun FilterGroup(
    title: String,
    choices: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    Column {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Row(
            Modifier
                .padding(top = 3.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            choices.forEach { choice ->
                FilterChip(
                    selected = selected == choice,
                    onClick = { onSelect(choice) },
                    label = { Text(choice) },
                )
            }
        }
    }
}

@Composable
private fun FeatureChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(label) })
}

private fun YouTubeSearchFilters.Type.label(): String = when (this) {
    YouTubeSearchFilters.Type.All -> "All"
    YouTubeSearchFilters.Type.Videos -> "Videos"
    YouTubeSearchFilters.Type.Channels -> "Channels"
    YouTubeSearchFilters.Type.Playlists -> "Playlists"
    YouTubeSearchFilters.Type.Movies -> "Movies"
    YouTubeSearchFilters.Type.Shorts -> "Shorts"
}

private fun YouTubeSearchFilters.Duration.label(): String = when (this) {
    YouTubeSearchFilters.Duration.Any -> "Any"
    YouTubeSearchFilters.Duration.UnderThreeMinutes -> "Under 3 min"
    YouTubeSearchFilters.Duration.ThreeToTwentyMinutes -> "3–20 min"
    YouTubeSearchFilters.Duration.OverTwentyMinutes -> "Over 20 min"
}

private fun YouTubeSearchFilters.UploadDate.label(): String = when (this) {
    YouTubeSearchFilters.UploadDate.Any -> "Any"
    YouTubeSearchFilters.UploadDate.Today -> "Today"
    YouTubeSearchFilters.UploadDate.ThisWeek -> "This week"
    YouTubeSearchFilters.UploadDate.ThisMonth -> "This month"
    YouTubeSearchFilters.UploadDate.ThisYear -> "This year"
}
