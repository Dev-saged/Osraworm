package com.osraworm.data.device

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.provider.Settings
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import com.osraworm.domain.model.AgentAction
import com.osraworm.domain.model.ExecutionResult
import com.osraworm.service.AccessibilityController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Maps an [AgentAction] chosen by the LLM to a real device operation.
 *
 * Safety rules baked in:
 *  - SMS is only sent when the SEND_SMS permission is granted; the result
 *    tells the orchestrator to ask the user otherwise.
 *  - Nothing here can be triggered without a voice command that went
 *    through the wake word, so no background trigger can fire actions.
 */
class CommandExecutor(private val context: Context) {

    suspend fun execute(action: AgentAction): ExecutionResult = withContext(Dispatchers.Default) {
        runCatching { dispatch(action) }.getOrElse { failure ->
            ExecutionResult(false, "Sorry, that failed: ${failure.message ?: "unknown error"}")
        }
    }

    private fun dispatch(action: AgentAction): ExecutionResult = when (action) {
        is AgentAction.OpenApp -> openApp(action.appName)
        is AgentAction.SendSms -> sendSms(action.number, action.body)
        is AgentAction.Click -> click(action.target)
        is AgentAction.Type -> type(action.text)
        is AgentAction.Scroll -> scroll(action.direction)
        is AgentAction.SetVolume -> setVolume(action.percent)
        is AgentAction.SetBrightness -> setBrightness(action.percent)
        AgentAction.GoHome -> goHome()
        AgentAction.GoBack -> goBack()
        AgentAction.None -> ExecutionResult(true, "")
    }

    private fun openApp(name: String): ExecutionResult {
        val pm = context.packageManager
        // Match by app label first ("whatsapp"), then treat the input as a package name.
        val match = pm.getInstalledApplications(PackageManager.GET_META_DATA).firstOrNull {
            it.loadLabel(pm).toString().equals(name, ignoreCase = true) ||
                it.loadLabel(pm).toString().contains(name, ignoreCase = true)
        } ?: pm.getLaunchIntentForPackage(name.lowercase())?.let {
            return launchAndReport(it, "Opening $name")
        }
        val intent = pm.getLaunchIntentForPackage(match.packageName)
            ?: return ExecutionResult(false, "I found $name but it cannot be opened")
        return launchAndReport(intent, "Opening ${match.loadLabel(pm)}")
    }

    private fun launchAndReport(intent: Intent, spoken: String): ExecutionResult {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return ExecutionResult(true, spoken)
    }

    private fun sendSms(number: String, body: String): ExecutionResult {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return ExecutionResult(false, "I need SMS permission to send that message")
        }
        val number = number.filter { it.isDigit() || it == '+' }
        if (number.isBlank() || body.isBlank()) {
            return ExecutionResult(false, "The message needs a number and some text")
        }
        // deliver via default SMS app path; on API 31+ SmsManager handles multipart itself
        val sm = if (android.os.Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(SmsManager::class.java)
        } else {
            @Suppress("DEPRECATION") SmsManager.getDefault()
        }
        sm.sendTextMessage(number, null, body, null, null)
        return ExecutionResult(true, "Message sent to $number")
    }

    private fun click(target: String): ExecutionResult =
        if (AccessibilityController.click(target)) ExecutionResult(true, "Done")
        else ExecutionResult(false, "I could not find \"$target\" on the screen")

    private fun type(text: String): ExecutionResult =
        if (AccessibilityController.type(text)) ExecutionResult(true, "Typed")
        else ExecutionResult(false, "There is no text field focused right now")

    private fun scroll(direction: AgentAction.Direction): ExecutionResult {
        val (from, to) = when (direction) {
            AgentAction.Direction.DOWN -> 0.7f to 0.3f
            AgentAction.Direction.UP -> 0.3f to 0.7f
            AgentAction.Direction.TOP -> 0.2f to 0.9f
            AgentAction.Direction.BOTTOM -> 0.8f to 0.1f
        }
        return if (AccessibilityController.scroll(from, to)) ExecutionResult(true, "Scrolled")
        else ExecutionResult(false, "Scrolling needs the accessibility service to be enabled")
    }

    private fun setVolume(percent: Int): ExecutionResult {
        val audio = context.getSystemService(AudioManager::class.java)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (max * percent) / 100, 0)
        return ExecutionResult(true, "Volume at $percent percent")
    }

    private fun setBrightness(percent: Int): ExecutionResult {
        if (!Settings.System.canWrite(context)) {
            return ExecutionResult(false, "I need permission to change system settings")
        }
        val max = Settings.System.getInt(
            context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MAXIMUM, 255,
        )
        Settings.System.putInt(
            context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, (max * percent) / 100,
        )
        return ExecutionResult(true, "Brightness at $percent percent")
    }

    private fun goHome(): ExecutionResult {
        val ok = AccessibilityController.globalAction(
            android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME,
        )
        return ExecutionResult(ok, if (ok) "Going home" else "Could not go home")
    }

    private fun goBack(): ExecutionResult {
        val ok = AccessibilityController.globalAction(
            android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK,
        )
        return ExecutionResult(ok, if (ok) "Back" else "Could not go back")
    }
}
