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
