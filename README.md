# 拾光

> 把重要的日子，一一拾起。

一个轻量的 Android 倒数日 / 纪念日 App：纯本地、无广告、不联网。

![截图](docs/screenshots.jpg)

## 功能

- 倒数 / 正数自动切换，点卡片在 天 / 周 / 月 / 年 之间切换
- 每周 / 每月 / 每年重复，**农历每年重复**（1900–2100）
- 分类（倒数本）、置顶
- 周年与里程碑（第 100 / 520 / 1000 天…）自动计算
- 本地通知提醒（当天、提前 1 / 3 / 7 天，时刻可选 08:00 / 09:00 / 12:00 / 20:00，精确闹钟）
- 6 套卡片主题，或从相册选背景
- 桌面小部件：每个小部件可选不同日子，按宽度切换布局，每天 00:01 自动刷新

## 下载

每次推送 `main` 后由 GitHub Actions 自动构建，APK 在 [`apk` 分支](../../tree/apk)。

## 技术

Kotlin + Jetpack Compose，minSdk 26，无第三方运行时依赖。

| 文件 | 作用 |
| --- | --- |
| `Event.kt` | 数据模型、日期计算、JSON 存储 |
| `Lunar.kt` | 公历 ⇄ 农历换算 |
| `MainActivity.kt` | 首页、详情、编辑页 |
| `DaysWidget.kt` / `WidgetConfigActivity.kt` | 桌面小部件 |
| `Reminders.kt` | 提醒通知 |
| `Themes.kt` / `BgImage.kt` | 主题与相册背景 |

## 构建

```bash
./gradlew :app:assembleDebug   # 需要 JDK 17、Android SDK
```

`app/jirizi.jks` 是公开的调试签名，仅用于让各版本能覆盖安装，请勿用于正式发布。

## 待做

深色模式 · 列表小部件 · 月历视图

## 致谢

农历算法改编自 [ZZPBY/tickcount](https://github.com/ZZPBY/tickcount)（MIT）。

## 许可

[MIT](LICENSE)
