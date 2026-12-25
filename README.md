<p align="center"><img src="docs/images/icon.png" alt="影小星" width="88"></p>

# 影小星 · YingXiaoXing

面向 Android 手机、平板和电视的原生播放器。播放、片库和离线任务都在设备上运行，不需要自建服务。**联网播放仍需要可用且有权使用的内容源。**

基于 [静观 TV Android](https://github.com/wangshaojie/LibreTV-App/tree/android-v2.0.24) 修改，非上游官方版本。最低 Android 5.0 · Java 17 · Media3 · [AGPL-3.0-or-later](LICENSE)

<p align="center">
<img width="30%" alt="日间首页" src="docs/images/home.png">
<img width="30%" alt="夜间首页" src="docs/images/night.png">
<img width="30%" alt="我的" src="docs/images/mine.png">
</p>

以上为 Robolectric 使用模拟片名与绘制封面的界面预览，不是真机实拍或可播放内容清单。

## 2.0.0-rc6（versionCode 61）

本次仅发布源码。这个分支重做 Android 界面与交互，扩展离线缓存、片库和手机、平板、电视体验。星轨蓝提供日间和夜间两套本地背景，个人页将离线缓存、片库、历史和设置合并为四行。详见 [更新记录](CHANGELOG.md)。

| 想做什么 | 在哪里操作 |
| --- | --- |
| 找片、续播 | 首页支持中文、拼音和首字母匹配。片库或历史进入详情页后，可按上次位置续播。 |
| 控制播放 | 双击暂停或继续；左右长按默认分别回退和加速。播放页可调整片头片尾、倍率、线路及可用音轨。 |
| 断网观看 | 详情页可选集缓存；断网后从「我的 → 离线缓存」打开。限支持的非 DRM 点播。卸载会删除应用私有视频。 |
| 收看电视 | 按央视、卫视和地方台筛选。可选填获授权的 XMLTV 节目单；频道可用性取决于订阅和网络。 |
| 跨设备 | 在可信局域网使用 DLNA 投屏或扫码同步。同步记录不包含离线视频。 |

**公开配置**：不预置点播、直播或节目单源，也不自动导入上游源。首次使用可到「我的 → 设置 → 源管理」添加或导入获授权的 Apple CMS / M3U 地址；XMLTV 在直播页自填。覆盖升级保留原有本地配置，不为旧地址背书。首页仅从已启用的点播源加载片单；电视台官网入口仅在浏览器打开。应用不含影视正片。片单、搜索、图片、播放与更新检查会向相应服务发起请求。部分地址使用明文 HTTP。无痕模式不等于网络匿名。详见 [隐私与依赖](docs/PRIVACY-LICENSES.md) 和 [外部服务审查](docs/SOURCE-REVIEW.md)。请勿在 Issue 中分享订阅、令牌、个人备份或未脱敏日志。

## 从源码运行

准备 JDK 17、Android SDK Platform 35、Build Tools 34.0.0，配置 ANDROID_HOME 或通过 Android Studio 打开项目。首次构建需联网下载依赖。无需配置生产签名。

```powershell
# Windows PowerShell，在仓库根目录执行
.\gradlew.bat :app:assembleDebug
.\gradlew.bat -I planet.gradle :app:testDebugUnitTest
.\gradlew.bat :app:lintRelease :app:assembleRelease
```

Linux/macOS 将 `.\gradlew.bat` 换为 `./gradlew`。调试包在 `app/build/outputs/apk/debug/app-debug.apk`。建议在模拟器或独立测试设备安装。不要为解决签名冲突卸载已有版本。默认 Release 未签名，不能直接安装。

## 开发与许可

- [贡献指南与代码入口](CONTRIBUTING.md) · [安全问题](SECURITY.md) · [本地构建与发布](docs/RELEASE.md)
- [上游及第三方声明](NOTICE.md) · [随包许可清单](app/src/main/assets/THIRD-PARTY-NOTICES.txt) · [许可证全文](LICENSE)

分发修改版时保留原作者署名、许可和修改说明；发布 APK 时同时提供与其匹配的完整可构建源码。第三方内容、服务与商标不随本项目代码授权。
