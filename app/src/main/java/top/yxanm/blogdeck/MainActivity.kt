package top.yxanm.blogdeck

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import top.yxanm.blogdeck.data.security.DeviceLock
import top.yxanm.blogdeck.ui.nav.DeckApp
import top.yxanm.blogdeck.ui.theme.BlogDeckTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BlogDeckTheme {
                DeckApp()
            }
        }
    }

    /**
     * API 26–27 没有指纹弹层，解锁走系统的「设备密码确认」页，结果从这里回传。
     * 28+ 走 `BiometricPrompt`，不会进这个分支。
     */
    @Deprecated("API 26–27 的设备密码确认页只走这条旧通道")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (DeviceLock.onActivityResult(requestCode, resultCode)) return
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
    }
}