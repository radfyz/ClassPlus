package com.example.classplus

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.os.SystemClock
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

private const val MIN_LENGTH = 4
private const val GRACE = 60_000L   // the camera and file windows do not lock the app at once
private const val TRIES = 5
private const val WAIT = 30_000L

// The password lock. It is kept outside the database, so a backup never carries it to another phone.
// It keeps others out of the app's screens; it does not encrypt the data.
internal object AppLock {
    var locked by mutableStateOf(false)
    private var started = false
    private var leftAt = 0L
    private var wrong = 0
    private var waitUntil = 0L

    private fun prefs(c: Context) = c.getSharedPreferences("lock", Context.MODE_PRIVATE)
    fun enabled(c: Context) = prefs(c).contains("password")

    // Once per run of the app, so changing the look does not ask again
    fun start(c: Context) {
        if (!started) { started = true; locked = enabled(c) }
    }
    fun left() { leftAt = SystemClock.elapsedRealtime() }
    fun returned(c: Context) {
        if (leftAt != 0L && enabled(c) && SystemClock.elapsedRealtime() - leftAt > GRACE) locked = true
        leftAt = 0L
    }

    private fun clean(text: String) = latinDigits(text.trim())

    private fun hash(text: String, salt: ByteArray) = Base64.encodeToString(
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
            .generateSecret(PBEKeySpec(clean(text).toCharArray(), salt, 20000, 160)).encoded, Base64.NO_WRAP)

    fun set(c: Context, password: String, recovery: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs(c).edit().putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("password", hash(password, salt)).putString("recovery", hash(recovery, salt)).commit()
    }

    fun remove(c: Context) { prefs(c).edit().clear().commit() }

    private fun matches(c: Context, name: String, text: String): Boolean {
        val salt = Base64.decode(prefs(c).getString("salt", ""), Base64.NO_WRAP)
        return hash(text, salt) == prefs(c).getString(name, null)
    }

    // null when right, otherwise what to tell the person; too many mistakes make them wait
    fun check(c: Context, text: String, recovery: Boolean = false): String? {
        val now = SystemClock.elapsedRealtime()
        if (now < waitUntil) return "کمی صبر کنید و دوباره امتحان کنید."
        if (matches(c, if (recovery) "recovery" else "password", text)) { wrong = 0; return null }
        if (++wrong >= TRIES) { wrong = 0; waitUntil = now + WAIT }
        return if (recovery) "کد بازیابی درست نیست." else "رمز درست نیست."
    }

    fun newRecoveryCode() = SecureRandom().let { r -> (1..8).joinToString("") { r.nextInt(10).toString() } }
}

@Composable
private fun Secret(label: String, value: String, change: (String) -> Unit) = OutlinedTextField(
    value, change, Modifier.fillMaxWidth(), singleLine = true, label = { T(label, size = 12) },
    visualTransformation = PasswordVisualTransformation(),
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
)

// Covers the whole app, open dialogs included, without closing what is underneath
@Composable
internal fun LockScreen() {
    val context = LocalContext.current
    var password by remember { mutableStateOf("") }
    var recovery by remember { mutableStateOf("") }
    var forgot by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    // Forgetting ends by removing the password; a new one is set from the settings
    fun reset() { AppLock.remove(context); AppLock.locked = false }
    val phoneLock = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) reset()
    }
    val guard = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager

    Dialog({}, DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Surface(Modifier.fillMaxSize(), color = PageBg, contentColor = Ink) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(32.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(48.dp))
                    T("‎Class+‎", size = 22, color = Accent)
                    if (!forgot) {
                        Secret("رمز ورود", password) { password = it; error = "" }
                        Pill("ورود", Modifier.fillMaxWidth(), password.isNotEmpty()) {
                            val problem = AppLock.check(context, password)
                            if (problem == null) AppLock.locked = false else error = problem
                        }
                        TextButton({ forgot = true; error = "" }) { T("رمز را فراموش کرده‌ام", size = 13, color = Accent) }
                    } else {
                        if (guard.isDeviceSecure) Pill("باز کردن با قفل گوشی", Modifier.fillMaxWidth()) {
                            @Suppress("DEPRECATION")
                            val ask = guard.createConfirmDeviceCredentialIntent("ClassPlus", "برای برداشتن رمز برنامه")
                            if (ask != null) phoneLock.launch(ask)
                        }
                        Secret("کد بازیابی", recovery) { recovery = it; error = "" }
                        Pill("باز کردن با کد بازیابی", Modifier.fillMaxWidth(), recovery.isNotEmpty()) {
                            val problem = AppLock.check(context, recovery, recovery = true)
                            if (problem == null) reset() else error = problem
                        }
                        TextButton({ forgot = false; error = "" }) { T("بازگشت", size = 13, color = Accent) }
                    }
                    if (error.isNotEmpty()) T(error, size = 13, color = Accent)
                }
            }
        }
    }
}

// Turns the lock on, changes the password or turns it off
@Composable
internal fun LockDialog(close: () -> Unit) {
    val context = LocalContext.current
    val on = remember { AppLock.enabled(context) }
    var current by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }   // set once the new password is accepted
    var error by remember { mutableStateOf("") }
    fun allowed(): Boolean {
        if (on) AppLock.check(context, current)?.let { error = it; return false }
        return true
    }

    if (code.isNotEmpty()) AlertDialog(
        onDismissRequest = {},
        title = { T("کد بازیابی", size = 17) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                T("این کد را جایی بیرون از برنامه یادداشت کنید. فقط همین یک بار نشان داده می‌شود.")
                Text(code.chunked(4).joinToString(" "), Modifier.align(Alignment.CenterHorizontally),
                    style = MaterialTheme.typography.headlineMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr))
            }
        },
        confirmButton = { TextButton({ AppLock.set(context, password, code); close() }) { T("یادداشت کردم") } },
        dismissButton = { CancelButton(close) }
    ) else AlertDialog(
        onDismissRequest = close,
        title = { T("ورود با رمز", size = 17) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (on) Secret("رمز فعلی", current) { current = it; error = "" }
                Secret(if (on) "رمز تازه" else "رمز (دست‌کم ۴ نویسه)", password) { password = it; error = "" }
                Secret("تکرار رمز", again) { again = it; error = "" }
                if (error.isNotEmpty()) T(error, size = 13, color = Accent)
                if (on) TextButton({ if (allowed()) { AppLock.remove(context); close() } }) { T("برداشتن رمز") }
            }
        },
        confirmButton = {
            SaveButton(password.isNotEmpty() && again.isNotEmpty()) {
                if (password.trim().length < MIN_LENGTH) error = "رمز کوتاه است."
                else if (password != again) error = "دو رمز یکی نیستند."
                else if (allowed()) code = AppLock.newRecoveryCode()
            }
        },
        dismissButton = { CancelButton(close) }
    )
}
