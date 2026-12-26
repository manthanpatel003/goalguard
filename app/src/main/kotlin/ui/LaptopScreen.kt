package com.goalguard.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import com.goalguard.app.*

/**
 * The phone's half of connecting to the laptop. Each step shows whether it is done, read from the phone's own switches,
 * so the owner never has to guess where they are.
 */
@Composable
fun LaptopScreen(state: AppState?, onBack: () -> Unit, onStep: (LinkStep) -> Unit) = DetailPage("Laptop control", onBack) {
    val link = state?.link ?: LaptopLink()
    val now = state?.now ?: 0L
    val talking = link.talking(now)
    StatusLine(
        when {
            state == null -> "Checking"
            talking -> "Your laptop is connected"
            link.debugging && link.cable -> "Plugged in. Open GoalGuard Control on your laptop"
            else -> "No laptop connected"
        },
        if (talking) Tone.GOOD else Tone.WORKING,
    )
    Supporting("Your limits can only be changed from your laptop, through the USB cable. Nothing travels over the internet, and there is no account.")
    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
        SectionHeader(if (talking) "Connected" else "Connect")
        GuideSteps(LinkStep.entries.map { step -> GuideStep(step.label, step.how, link.done(step, now), step.action) { onStep(step) } })
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
        SectionHeader("What your laptop can change")
        Fact("Your limits: minutes a day, minutes at a time, and the break.", GoalIcons.Timer)
        Fact("Your reminder, the words you see when time is up.", GoalIcons.Message)
        Fact("Website blocking, on or off.", GoalIcons.Globe)
        if (link.change != null) SettingRow("Last change", "${link.change}. ${formatMoment(link.changedAt)}")
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
        SectionHeader("Good to know")
        Fact("USB debugging lets a computer you approve control this phone. Only ever allow your own laptop.", GoalIcons.Shield)
        Fact("Switch USB debugging off when you're finished. Your limits keep working without it.")
    }
}
