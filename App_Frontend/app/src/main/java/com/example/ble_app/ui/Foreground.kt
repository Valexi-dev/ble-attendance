// 文件作用：判断当前 Activity 是否处于前台（Lifecycle 至少 STARTED）的 Compose 工具，供实时看板轮询、倒计时、动态二维码刷新使用。
// 关联入口：LiveSessionScreen 与 ClassroomDetailsScreen 调用 rememberIsForeground()；切后台/锁屏停止网络请求，回到前台恢复。
package com.example.ble_app.ui

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

// findComponentActivity：从 Compose 的 Context（可能是 ContextWrapper）逐层解包找到宿主 ComponentActivity，找不到返回 null。
private fun Context.findComponentActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.findComponentActivity()
    else -> null
}

/**
 * 返回当前页面是否处于前台（Lifecycle 至少 STARTED）。
 * 前台轮询/动态二维码刷新以此为准：切后台/锁屏停止请求，回到前台恢复；离开页面时观察者释放。
 */
@Composable
// rememberIsForeground：注册 LifecycleEventObserver 监听宿主生命周期，实时返回是否前台；
// 找不到宿主时保守返回 true；离开组合时 DisposableEffect 自动移除观察者防止泄漏。
fun rememberIsForeground(): Boolean {
    val context = LocalContext.current
    val owner = remember(context) { context.findComponentActivity() }
    var isForeground by remember(owner) {
        mutableStateOf(owner?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) ?: true)
    }
    DisposableEffect(owner) {
        if (owner == null) {
            isForeground = true
            onDispose { }
        } else {
            val observer = LifecycleEventObserver { _, _ ->
                isForeground = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            }
            owner.lifecycle.addObserver(observer)
            isForeground = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            onDispose { owner.lifecycle.removeObserver(observer) }
        }
    }
    return isForeground
}
