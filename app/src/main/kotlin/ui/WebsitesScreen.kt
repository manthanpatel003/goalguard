package com.goalguard.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.goalguard.app.DomainRules
import com.goalguard.app.SetupStep

/** Which websites are refused, how, and what that does and doesn't cover. */
@Composable
fun WebsitesScreen(
    state: AppState?, tried: Boolean, onTurnOn: () -> Unit, onTest: () -> Unit, onAppInfo: () -> Unit, onOpen: (String) -> Unit = {},
) = Page {
    PageTitle("Websites")
    if (state == null) {
        StatusLine("Checking website blocking", Tone.WORKING)
        return@Page
    }
    AnimatedContent(state.filterOn, transitionSpec = { fadeIn(Motion.effects()) togetherWith fadeOut(Motion.effects()) }, label = "filter") { on ->
        Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
            if (on) {
                StatusLine("Blocking is on", Tone.GOOD)
                if (state.fullLock) {
                    Supporting("Chrome and Brave refuse to open blocked websites themselves. GoalGuard doesn't look at your screen.")
                    SecondaryButton("Test it", onTest)
                } else if (state.filtered) {
                    Supporting("Your phone refuses adult websites in nearly every browser and app, using Android's own Private DNS setting. GoalGuard doesn't look at your screen, and switches the filter back on if it is turned off.")
                } else {
                    Supporting("Open a blocked website in Chrome or Brave and its tab closes and your screen locks. Your reminder is waiting when you unlock.")
                    SecondaryButton("Test it. My screen will lock", onTest)
                }
            } else {
                StatusLine("Blocking is off", Tone.ATTENTION)
                Supporting("Turn it on from your laptop. In GoalGuard Control, under Websites, choose Turn blocking on. It uses Android's own Private DNS setting, and GoalGuard never looks at your screen.")
                RowGroup { GroupRow("Laptop control", "How to connect your laptop", GoalIcons.Laptop) { onOpen(Routes.LAPTOP) } }
                Supporting("No laptop? Accessibility access does it on this phone. It closes a blocked website in Chrome or Brave and locks your screen. Android shows a strong warning, because it lets an app read the screen. GoalGuard only uses it in Instagram, Chrome and Brave, and saves nothing. Some banking and payment apps won't work while it is on.")
                if (tried) Text("Still off. ${SetupStep.WEBSITES.without}", style = MaterialTheme.typography.bodyMedium, color = statusColors.warning)
                SecondaryButton(if (tried) "Try again" else SetupStep.WEBSITES.action, onTurnOn)
                if (tried) {
                    Supporting("Is the switch grey? Open App info, tap the three dots at the top, choose Allow restricted settings, then try again.")
                    SecondaryButton("Open App info", onAppInfo)
                }
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        SectionHeader("Blocked")
        RowGroup {
            if (state.filtered) GroupRow("Adult websites", "The list is kept by the filter service, Cloudflare for Families", GoalIcons.Lock)
            else for (site in DomainRules.blocked) GroupRow(site, "Always, with every page on it", GoalIcons.Lock)
            if (state.filtered) GroupRow("Switching it off", "Only from your laptop", GoalIcons.Laptop) { onOpen(Routes.LAPTOP) }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
        SectionHeader("Good to know")
        if (state.filtered) {
            Fact("The filter service sees the names of websites your phone looks up, but not the pages. GoalGuard itself has no internet access.")
            Fact("Instagram's website isn't blocked this way. A VPN, or a browser's own secure DNS, can get around the filter.")
            Fact("If a network doesn't work with the filter, it pauses there so you keep your internet.")
            return@Column
        }
        Fact(if (state.fullLock) "No website address is read, and GoalGuard has no internet access." else "Only the website address is read. Nothing is saved, and GoalGuard has no internet access.")
        Fact("It works in the background without a VPN, so you can use any VPN app you like.")
        Fact("Other browsers, and web pages opened inside other apps, aren't covered.")
        if (!state.fullLock) Fact("During a phone call your screen doesn't lock. You only see your reminder.")
    }
}
