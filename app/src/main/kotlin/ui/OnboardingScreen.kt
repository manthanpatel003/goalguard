package com.goalguard.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.goalguard.app.Limits
import com.goalguard.app.SetupStep

/** The limit, the owner's own reason, then permissions one at a time. */
@Composable
fun OnboardingScreen(
    state: AppState?, message: String, tried: Set<SetupStep>,
    onSaveMessage: (String) -> Unit, onBegin: (SetupStep) -> Unit, onFinish: () -> Unit, startPage: Int = 0,
) {
    var page by rememberSaveable { mutableIntStateOf(startPage) }
    var draft by rememberSaveable { mutableStateOf(message) }
    BackHandler(page > 0) { page-- }
    AnimatedContent(
        page, label = "onboarding",
        transitionSpec = {
            val side = if (targetState > initialState) 1 else -1
            (slideInHorizontally(Motion.spatial()) { side * it / 4 } + fadeIn(Motion.effects())) togetherWith
                (slideOutHorizontally(Motion.spatial()) { -side * it / 4 } + fadeOut(Motion.effects()))
        },
    ) { current ->
        val missing = state?.missing ?: SetupStep.entries
        Page(
            footer = {
                when {
                    current == 0 -> PrimaryButton("Set my reminder", { page = 1 }, Modifier.fillMaxWidth())
                    current == 1 -> PrimaryButton("Use this reminder", { onSaveMessage(draft); page = 2 }, Modifier.fillMaxWidth(), draft.isNotBlank())
                    missing.isEmpty() -> PrimaryButton("Go to my time", onFinish, Modifier.fillMaxWidth())
                    else -> TextButton(onFinish, Modifier.fillMaxWidth().heightIn(min = Space.touch)) {
                        Text(if (SetupStep.USAGE in missing) "Do this later. The limit stays off." else "Finish the rest later")
                    }
                }
            },
        ) {
            when (current) {
                0 -> {
                    Spacer(Modifier.height(Space.xl))
                    MinuteBars(Limits().sessionMs)
                    Title("Five minutes of Instagram. Then a real break.")
                    Text(
                        "GoalGuard stops you after five minutes, and after one hour in a day. It reminds you what you're working for. At 3 AM the hour starts fresh.",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Supporting("No account and no server. GoalGuard itself has no internet access.")
                }
                1 -> {
                    Title("What should stop you?")
                    Supporting("You'll see these words when your time is up. Keep ours or write your own.")
                    MessageField(draft) { draft = it }
                }
                else -> {
                    Title(if (missing.isEmpty()) "You're protected" else "Turn on your protection")
                    Supporting(
                        if (missing.isEmpty()) "Your Instagram time is being counted from now."
                        else "Each step opens the right switch, then brings you back here.",
                    )
                    SetupSteps(missing, tried, onBegin)
                }
            }
        }
    }
}

@Composable
private fun Title(text: String) = Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
