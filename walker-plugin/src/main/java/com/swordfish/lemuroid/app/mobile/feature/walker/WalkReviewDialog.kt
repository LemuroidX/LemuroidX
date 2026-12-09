package com.swordfish.lemuroid.app.mobile.feature.walker

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val Muted = Color(0xFFC0C8CE)
private val Panel = Color(0xFF242A30)
private val Ink = Color(0xFF1B241A)

@Composable
internal fun WalkReviewDialog(
    walk: Walk,
    save: Gen1Save,
    steps: Int,
    rom: BlueCartridge?,
    busy: Boolean,
    problem: String?,
    close: () -> Unit,
    apply: (List<Int>) -> Unit,
) {
    var answers by rememberSaveable(walk.id) { mutableStateOf(intArrayOf()) }
    val attempt =
        remember(save, steps, rom, answers) {
            runCatching { save.review(walk.slot, steps, rom, answers.toList()) }
        }
    val preview = attempt.getOrNull()
    val question = preview?.question
    val error = problem ?: attempt.exceptionOrNull()?.message

    fun answer(value: Int) {
        if (!busy) answers += value
    }
    Dialog(onDismissRequest = { if (!busy) close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(16.dp).widthIn(max = 440.dp).fillMaxWidth()
                .background(Panel, RoundedCornerShape(26.dp)).padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            key(answers.size, question) {
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val current = question?.level ?: preview?.progress?.level ?: walk.level
                    Text(
                        "${walk.name}   /   LV. $current",
                        color = Lime,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp,
                    )
                    val title =
                        when (question) {
                            is Decision.Replace -> "Learn ${question.incoming.name}?"
                            is Decision.Evolve -> "Evolve into ${question.into}?"
                            null -> "Walk summary"
                        }
                    Text(title, color = Color.White, fontSize = 26.sp, lineHeight = 31.sp, fontWeight = FontWeight.Bold)
                    when (question) {
                        is Decision.Replace -> {
                            Text(
                                "${question.species} has 4 moves. Replace one or skip (${question.incoming.pp} PP).",
                                color = Muted,
                            )
                            question.known.forEachIndexed { index, move ->
                                Choice(
                                    move.name,
                                    if (move.hm) "HM locked" else "Replace",
                                    !move.hm && !busy,
                                ) { answer(index) }
                            }
                            Choice("Skip ${question.incoming.name}", "", !busy) { answer(-1) }
                        }
                        is Decision.Evolve -> {
                            Text("Later levels will use the moves and stats of the form you choose.", color = Muted)
                            Choice("Evolve into ${question.into}", "", !busy, true) { answer(1) }
                            Choice("Keep ${question.species} this level", "", !busy) { answer(0) }
                            if (current < checkNotNull(preview).progress.level) {
                                Choice("Skip evolution for this walk", "", !busy) { answer(-1) }
                            }
                        }
                        null ->
                            if (preview != null) {
                                Summary(walk, steps, preview)
                            }
                    }
                    if (error != null) Text(error, color = Color(0xFFFFB8AC))
                }
            }
            if (preview?.updated != null) {
                Button(
                    onClick = { apply(answers.toList()) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Lime, contentColor = Ink),
                ) {
                    Text(
                        if (busy) "Saving…" else "Apply and return to PC",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = close, enabled = !busy) { Text("Back to walk", color = Muted) }
                if (answers.isNotEmpty()) {
                    TextButton(onClick = { answers = answers.copyOf(answers.size - 1) }, enabled = !busy) {
                        Text("Undo choice", color = Lime)
                    }
                }
            }
        }
    }
}

@Composable
private fun Choice(
    title: String,
    hint: String,
    enabled: Boolean,
    primary: Boolean = false,
    click: () -> Unit,
) {
    Button(
        onClick = click,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        shape = RoundedCornerShape(13.dp),
        colors =
            ButtonDefaults.buttonColors(
                containerColor = if (primary) Lime else Color(0xFF383F46),
                contentColor = if (primary) Ink else Color.White,
                disabledContentColor = Color(0xFFB0B7BC),
                disabledContainerColor = Color(0xFF2D3339),
            ),
    ) {
        Text(title, modifier = Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Bold)
        if (hint.isNotEmpty()) Text(hint, color = if (enabled) Lime else Muted, fontSize = 12.sp)
    }
}

@Composable
private fun Summary(
    walk: Walk,
    steps: Int,
    review: Review,
) {
    val xp = review.progress
    val next = if (xp.level == 100) "Level 100 reached" else "${xp.next} XP to level ${xp.level + 1}"
    Text("$steps steps   ·   +${xp.earned} XP\n$next", color = Muted, lineHeight = 22.sp)
    if (steps > xp.earned) {
        Text(
            "Blue caps XP at level 100. ${steps - xp.earned} extra steps won’t add XP.",
            color = Lime,
        )
    }
    if (review.levels.isEmpty()) {
        Text("All progress toward your next level will be saved.", color = Color.White)
        return
    }
    var detail by remember { mutableStateOf(false) }
    val last = review.levels.last()
    StatTable(walk.level, last.level, review.startStats, last.stats)
    for (entry in review.levels) {
        for (event in entry.events) {
            Text("Lv. ${entry.level}  ·  $event", color = Color.White, fontSize = 14.sp)
        }
    }
    if (review.levels.size > 1) {
        TextButton(onClick = { detail = !detail }) {
            Text(if (detail) "Hide level details" else "See stats for each level", color = Lime)
        }
        if (detail) {
            var previous = review.startStats
            for (level in review.levels) {
                StatTable(level.level - 1, level.level, previous, level.stats)
                previous = level.stats
            }
        }
    }
}

@Composable
private fun StatTable(
    from: Int,
    to: Int,
    old: List<Int>,
    new: List<Int>,
) {
    Column(
        Modifier.fillMaxWidth().background(Color(0xFFD1D9BD), RoundedCornerShape(13.dp)).padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        StatRow("Stat", "Lv.$from", "Lv.$to", "Gain")
        HorizontalDivider(color = Ink.copy(alpha = .25f))
        listOf("Max HP", "Attack", "Defense", "Speed", "Special").forEachIndexed { i, name ->
            val diff = new[i] - old[i]
            StatRow(name, old[i].toString(), new[i].toString(), if (diff > 0) "+$diff" else "$diff")
        }
    }
}

@Composable
private fun StatRow(
    label: String,
    old: String,
    new: String,
    gain: String,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1.6f), color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        for (number in listOf(old, new, gain)) {
            Text(
                number,
                Modifier.weight(1f),
                color = Ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                textAlign = TextAlign.End,
            )
        }
    }
}
