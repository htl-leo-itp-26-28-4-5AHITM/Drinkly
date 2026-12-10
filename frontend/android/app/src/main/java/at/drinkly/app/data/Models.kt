package at.drinkly.app.data

import java.time.Instant
import java.time.LocalDate

/** One drink as stored by the backend. */
data class DrinkEntry(
    val id: Long,
    val timestamp: Instant,
    val milliliters: Int,
)

/** How the current session signed in. The email can only be changed after signing in with email. */
enum class SignInMethod(val title: String) { EMAIL("Email"), GOOGLE("Google"), DISCORD("Discord"), FACEBOOK("Facebook"), GUEST("Guest") }

/** The signed-in user. [name] is null until onboarding asked for it. */
data class Account(
    val id: Long,
    val email: String?,
    val name: String?,
    val signInMethod: SignInMethod,
    val hasPassword: Boolean,
) {
    /** After Google, Discord or Facebook, the email is the one the provider confirmed. */
    val canChangeEmail: Boolean get() = signInMethod == SignInMethod.EMAIL

    /** Uses the app without an account: no email or password, and no way to sign in again. */
    val isGuest: Boolean get() = signInMethod == SignInMethod.GUEST

    /** Up to two letters for the avatar. */
    val initials: String
        get() {
            val words = name.orEmpty().split(' ').filter { it.isNotBlank() }
            return if (words.size > 1) "${words[0].first()}${words[1].first()}".uppercase()
            else (name ?: email).orEmpty().take(2).uppercase()
        }
}

enum class ReminderPlan(val title: String, val intervalHours: Int?) {
    OFF("Off", null),
    RELAXED("Relaxed", 3),
    BALANCED("Balanced", 2),
    STEADY("Steady", 1),
}

/** Light or dark colors, or whatever the system uses. */
enum class Appearance(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

data class AppSettings(
    val goalMl: Int = 2000,
    val weightKg: Int = 70,
    // 10.0.2.2 is the host machine as seen from the Android emulator
    val backendUrl: String = "http://10.0.2.2:8080",
    val reminderPlan: ReminderPlan = ReminderPlan.BALANCED,
    val wakeHour: Int = 7,
    val sleepHour: Int = 22,
    val onlyWhenBehind: Boolean = true,
    /** Start the day when you get up (first use of the app or bottle) instead of at [wakeHour]. */
    val startOnWakeUp: Boolean = true,
    val appearance: Appearance = Appearance.SYSTEM,
)

/** The daily goal from [day] on, so past days are judged by the goal that applied back then. */
data class GoalChange(val day: LocalDate, val goalMl: Int)

/** The headline on the Today screen: what's going on and what to do next. */
data class HydrationMessage(val status: HydrationStatus, val title: String, val detail: String)
