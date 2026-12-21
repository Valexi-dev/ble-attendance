// 文件作用：Material3 主题配色常量（浅色/深色方案使用的紫色系主色、次色、第三色）。
// 关联入口：Theme.kt 中 DarkColorScheme / LightColorScheme 引用这些颜色；Android 12+ 默认改用系统动态取色。
package com.example.ble_app.ui.theme

import androidx.compose.ui.graphics.Color

// 深色主题用色（80 档较亮）：主色紫、灰紫、粉色。
val Purple80 = Color(0xFFD0BCFF)
val PurpleGrey80 = Color(0xFFCCC2DC)
val Pink80 = Color(0xFFEFB8C8)

// 浅色主题用色（40 档较深）。
val Purple40 = Color(0xFF6650a4)
val PurpleGrey40 = Color(0xFF625b71)
val Pink40 = Color(0xFF7D5260)