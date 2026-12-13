package top.yxanm.blogdeck.data.security

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.annotation.RequiresApi

/**
 * 应用锁的解锁入口。
 *
 * 不用 androidx.biometric：它要求宿主是 `FragmentActivity`，而我们是纯 Compose 的 `ComponentActivity`，
 * 为一次解锁把 Activity 基类换掉不划算。这里按系统版本分三条路：
 *
 * - API 30+：`BiometricPrompt` + `BIOMETRIC_WEAK or DEVICE_CREDENTIAL`（指纹失败可回落 PIN）
 * - API 28–29：`BiometricPrompt` + `setDeviceCredentialAllowed(true)`
 * - API 26–27：只给「设备密码」确认页（`KeyguardManager`），没有指纹弹层
 *
 * 任何一条路失败都只回调 `onFailure`，绝不放行——「解不开就当没解锁」比「解不开也进去」安全。
 */
object DeviceLock {

    sealed interface Result {
        data object Success : Result
        data object Cancelled : Result
        data class Unavailable(val reason: String) : Result
    }

    /** 设备上到底有没有可用的锁（PIN / 图形 / 指纹任一都算；弹层里始终带设备密码回落） */
    fun available(context: Context): Boolean {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            ?: return false
        return km.isDeviceSecure
    }

    /** 给设置页显示的一句话，说明这台机器能用什么解锁 */
    fun describe(context: Context): String = when {
        !available(context) -> "这台设备没设锁屏密码/指纹，应用锁不可用"
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> "指纹 / 人脸，失败可回落设备密码"
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> "指纹，失败可回落设备密码"
        else -> "设备密码（系统版本较低，没有指纹弹层）"
    }

    fun request(activity: Activity, onResult: (Result) -> Unit) {
        if (!available(activity)) {
            onResult(Result.Unavailable("设备没有可用的锁屏凭据"))
            return
        }
        // 系统弹层会因为权限/厂商定制抛异常（真机上遇到过缺 USE_BIOMETRIC 直接 SecurityException），
        // 这里兜住，别让解锁按钮把整个 App 带走
        val ok = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                requestBiometric(activity, onResult)
            } else {
                requestDeviceCredential(activity, onResult)
            }
        }.isSuccess
        if (!ok) onResult(Result.Unavailable("系统拒绝调起解锁界面，请检查系统锁屏设置"))
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun requestBiometric(activity: Activity, onResult: (Result) -> Unit) {
        val builder = BiometricPrompt.Builder(activity)
            .setTitle("解锁 BlogDeck")
            .setSubtitle("用指纹或设备密码确认是你本人")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
        } else {
            @Suppress("DEPRECATION")
            builder.setDeviceCredentialAllowed(true)
        }
        val prompt = builder.build()
        prompt.authenticate(
            CancellationSignal(),
            activity.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                    onResult(Result.Success)
                }

                override fun onAuthenticationError(code: Int, message: CharSequence?) {
                    // 用户按返回 / 取消 / 屡次失败都会走到这里
                    onResult(Result.Cancelled)
                }
            }
        )
    }

    private fun requestDeviceCredential(activity: Activity, onResult: (Result) -> Unit) {
        val km = activity.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val intent: Intent? = km?.createConfirmDeviceCredentialIntent("解锁 BlogDeck", "用设备密码确认")
        if (intent == null) {
            onResult(Result.Unavailable("系统没有提供设备密码确认页"))
            return
        }
        activity.startActivityForResult(intent, REQ_CREDENTIAL)
        // 结果由 Activity 回传，这里没法直接拿到；调用方用 `pendingResult` 接一下
        pendingResult = onResult
    }

    private const val REQ_CREDENTIAL = 0x1D0C

    private var pendingResult: ((Result) -> Unit)? = null

    /** Activity 的 `onActivityResult` 里转一手，给 API 26–27 那条路用 */
    fun onActivityResult(requestCode: Int, resultCode: Int): Boolean {
        if (requestCode != REQ_CREDENTIAL) return false
        val cb = pendingResult ?: return true
        pendingResult = null
        cb(if (resultCode == Activity.RESULT_OK) Result.Success else Result.Cancelled)
        return true
    }
}