package com.me.focus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/*
 * Small input pieces shared by setup, plan, schedule and time entry.
 * Every typed number goes through safe parsing: blank or odd text becomes 0 or the nearest allowed value, never a crash.
 */

/**
 * Turns two typed fields into total minutes. Blank or non-numeric text counts as 0, extra characters are ignored,
 * and the result is kept between 0 and [max]. With [clock] the hours stop at 23 and the minutes at 59.
 */
fun combineTime(hours: String, minutes: String, clock: Boolean, max: Int): Int {
    val h = hours.filter { c -> c.isDigit() }.take(4).toIntOrNull() ?: 0
    val m = minutes.filter { c -> c.isDigit() }.take(4).toIntOrNull() ?: 0
    val total = if (clock) h.coerceIn(0, 23) * 60 + m.coerceIn(0, 59) else h.coerceIn(0, 99) * 60 + m.coerceIn(0, 9999)
    return total.coerceIn(0, max)
}

@Composable
private fun NumberBox(value: String, suffix: String, modifier: Modifier, onText: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { t -> onText(t.filter { c -> c.isDigit() }.take(4)) },
        singleLine = true,
        suffix = { Text(suffix) },
        textStyle = LocalTextStyle.current.copy(textAlign = TextAlign.End),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
        modifier = modifier
    )
}

/**
 * A time or duration that can be typed (hours and minutes boxes) or nudged with - and +.
 * [clock] makes it a time of day (wraps around midnight); otherwise it is a length from 0 to [maxMinutes].
 */
@Composable
fun TimeField(
    label: String,
    minutes: Int,
    maxMinutes: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    clock: Boolean = false,
    step: Int = 15
) {
    val safeMax = if (clock) 1439 else maxMinutes.coerceAtLeast(1)
    val shown = minutes.coerceIn(0, safeMax)
    var hText by remember { mutableStateOf((shown / 60).toString()) }
    var mText by remember { mutableStateOf((shown % 60).toString()) }

    // when the value changes from outside (the - and + buttons, a preset), the boxes follow it
    LaunchedEffect(shown) {
        if (combineTime(hText, mText, clock, safeMax) != shown) {
            hText = (shown / 60).toString()
            mText = (shown % 60).toString()
        }
    }

    fun nudge(delta: Int) {
        val next = if (clock) Math.floorMod(shown + delta, 1440) else (shown + delta).coerceIn(0, safeMax)
        onChange(next)
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            FilledTonalButton(onClick = { nudge(-step) }, contentPadding = PaddingValues(horizontal = Space.m)) { Text("-") }
            NumberBox(hText, "h", Modifier.weight(1f)) { t ->
                hText = t
                onChange(combineTime(t, mText, clock, safeMax))
            }
            NumberBox(mText, "m", Modifier.weight(1f)) { t ->
                mText = t
                onChange(combineTime(hText, t, clock, safeMax))
            }
            FilledTonalButton(onClick = { nudge(step) }, contentPadding = PaddingValues(horizontal = Space.m)) { Text("+") }
        }
    }
}

private val DAY_SHORT = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

/** seven toggles, Monday first; [mask] has bit 0 = Monday ... bit 6 = Sunday */
@Composable
fun DayChips(mask: Int, modifier: Modifier = Modifier, onChange: (Int) -> Unit) {
    fun toggle(i: Int) = onChange(mask xor (1 shl i))
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.s)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            for (i in 0..3) ChoiceChip(DAY_SHORT[i], ((mask shr i) and 1) == 1, Modifier.weight(1f)) { toggle(i) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            for (i in 4..6) ChoiceChip(DAY_SHORT[i], ((mask shr i) and 1) == 1, Modifier.weight(1f)) { toggle(i) }
            Spacer(Modifier.weight(1f))
        }
    }
}

/** one chip per factor in a sideways-scrolling row, so any number of factors fits */
@Composable
fun FactorChips(selected: String, modifier: Modifier = Modifier, onPick: (String) -> Unit) {
    Row(
        modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(Space.s)
    ) {
        FACTORS.forEach { f ->
            ChoiceChip(f, selected == f, Modifier.width(112.dp), categoryColor(f)) { onPick(f) }
        }
    }
}
