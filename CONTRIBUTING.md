# 开发与贡献

影小星是基于静观 TV Android 的独立分支。修改前请阅读 LICENSE、[隐私和许可说明](docs/PRIVACY-LICENSES.md)。不要提交真实用户备份、令牌、签名材料、截图中的播放地址或未经授权的素材。

## 首次构建

1. 准备 JDK 17、Android SDK Platform 35 和 Build Tools 34.0.0；设置 ANDROID_HOME、JAVA_HOME。也可让 Android Studio 写入仅本机的 local.properties。首次运行需联网下载 Gradle 8.9、AGP 8.7.3、Maven 依赖与 Robolectric API 35。Python 3.10+ 和 Git 用于发布检查。
2. 在仓库根目录执行下列命令。Windows 将 sh gradlew 换成 .\gradlew.bat，python3 可换成 py -3。不要把 SDK 路径写进项目文件。
3. 使用自己的测试设备或模拟器安装 app/build/outputs/apk/debug/app-debug.apk。调试签名不能覆盖正式版，请使用隔离的模拟器或测试用户，避免卸载导致离线缓存丢失。

    sh gradlew :app:assembleDebug
    sh gradlew -I planet.gradle :app:testDebugUnitTest
    sh gradlew :app:lintRelease :app:assembleRelease

## 代码入口

Java 代码位于 app/src/main/java/com/wangshaojie/libretv/，保持 Java 命名空间与安装 ID 分离。

| 模块 | 责任 |
|---|---|
| MainActivity、Ui、UiDialog | 页面导航、主题和弹窗，不在列表绑定时做网络请求或反复解析整份存储 |
| Catalog、Library、Store | 解析数据、按剧归并、SharedPreferences 持久化；升级逻辑要覆盖用户停用/删除的源 |
| Television、ChannelAdapter、TvGuide、TvRoute | 频道筛选、列表绑定、XMLTV、同台切线 |
| DetailActivity、Playback、PlayerActivity | 详情、播放清单交接、Media3 播放及手势 |
| Offline、PlanetService、DownloadPlan、OfflineActivity | 私有缓存、前台下载、选轨和任务管理 |
| CacheActivity、Images | 展示并清理缓存；新增类型必须让统计与清理共用范围 |
| Pairing、SyncActivity、SyncData、SyncCamera | TLS 配对、双端确认、字段白名单和本地扫码 |
| Net、TlsCompat、LivingRoom | 网络、旧系统证书兼容与局域网投屏 |

## 修改与验证

纯逻辑测试放在 app/src/test/；模拟界面、回环 HTTP 和合成媒体测试放在 checkPlanet/。planet.gradle 只用于主机测试，不会打入 APK。测试 XML 位于 app/build/test-results/testDebugUnitTest/；生成的模拟图在 renderPlanet/，不要作为真机截图。性能对照单独运行：

    sh gradlew -I planet.gradle :app:testDebugUnitTest --tests "*PerformanceTest" --rerun-tasks

同一 JVM 环境、相同数据量下比较 XML 的 VP_PERF：预热两轮、测五轮，记录首页创建至首次布局和 80 次复用行绑定的中位数。bytes 是当前线程累计分配字节，并非进程峰值内存。真机测量见发布说明。

提交前运行全量测试、Lint、构建和 python3 tools/release.py。提交说明写清行为变化、适用设备、兼容性、复现步骤与实测边界。新增依赖注明来源、版本和许可。涉及用户数据的变更要验证升级、旧数据兼容和取消路径。不要通过关闭检查或删除失败用例让 CI 变绿。

## 数据与贡献授权

本项目按 AGPL-3.0-or-later 接收代码贡献。提交前确认你有权贡献这些内容并保留第三方声明。请不要提交未经许可的片源列表或媒体。先在独立分支完成修改，说明关联问题、复现方式和未测试的设备。

验证拼音数据：将 [Unicode 17.0 Unihan.zip](https://www.unicode.org/Public/17.0.0/ucd/Unihan.zip) 下载到仓库外，运行 `python3 tools/check_mandarin.py /path/to/Unihan.zip`。只在内存中重建并逐字节核对，不覆盖原文件。
