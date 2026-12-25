# 本地发布流程（不会自动公开）

## 1. 版本与检查

在独立 Git 工作副本更新 app/build.gradle 中的 versionCode（递增）和 versionName，同时更新 README 的版本标题、变更记录、依赖与署名。不要将用户工作区历史直接推到公开仓库。首次从源码 ZIP 开始时，先在空目录解压，git init 后逐项审查 git status --short，再将确认过的文件加入暂存区。发布包要求工作树干净且已在本地提交。

    python3 tools/release.py
    gitleaks dir --redact --no-banner .
    sh gradlew --no-daemon -I planet.gradle :app:testDebugUnitTest
    sh gradlew --no-daemon :app:lintRelease :app:assembleRelease
    python3 tools/release.py --bundle

使用 Python 3.10+。在新的工作副本中运行，不设置 ANDROID_KEYSTORE_FILE 或 ANDROID_KEYSTORE_PASSWORD。默认输出未签名，不可直接安装。脚本检查跟踪文件名、常见密钥模式、Wrapper 和 ZXing 哈希、版本、许可证、测试与 Lint 报告，在 dist/版本号/ 下写入源码、未签名 APK、SHA256SUMS 和 REVISION。不会覆盖旧输出。该检查不代替审查本地 Git 历史；公开现有历史前另做 gitleaks git --redact 扫描。不要把生产签名材料放进项目目录。

.github/workflows/android.yml 只对拉取请求及手动触发运行，权限为 contents: read。下载并校验固定版本的 [Gitleaks](https://github.com/gitleaks/gitleaks/releases/tag/v8.30.1)，在运行器内检查和打包，无签名密钥、上传、发版和推送步骤。未配置定时任务。流水线日志中禁止输出配置内容或私密地址。

## 2. 真机验收

使用专门的测试设备，关闭私密通知。覆盖升级前导出配置并单独保留离线视频，配置备份不含视频。分别测试新装、同签名升级、旋转/后台恢复、详情续播、选集缓存和离线播放、清理应用缓存、扫码、投屏、直播切线。手机与平板各记录版本、网络环境与失败项。

性能复测：仅在自有测试机、无下载播放任务时执行。以下 -S 会停止目标应用，但不会清空数据。固定同一设备、相同数据、版本构建模式、网络与屏幕刷新率。冷启动各测 5 次取 TotalTime 中位数；进入直播页后重置绘帧统计，以相同节奏上下滑动 30 秒，再记录总帧数、慢帧占比、PSS。不得把主机 JVM 分配量当作手机 PSS。

    adb shell am start -W -S -n app.shiguang.cinema/com.wangshaojie.libretv.MainActivity
    adb shell dumpsys gfxinfo app.shiguang.cinema reset
    adb shell dumpsys gfxinfo app.shiguang.cinema
    adb shell dumpsys meminfo app.shiguang.cinema

## 3. 签名、审查与发布门槛

签名负责人在离线受控环境使用 Android SDK Build Tools 的 zipalign、apksigner 和原有升级密钥，凭据通过交互提示或受控密钥服务提供。用 apksigner verify --verbose --print-certs 核对签名与旧版一致，用 zipalign -c 4 检查对齐，用 aapt2 dump badging 核对应用 ID、版本和权限。对最终签名包另生成 SHA-256，勿复用未签名摘要。存档相同提交的源码、许可证和用户可读的变更说明。

**停止条件**：签名变化、凭据命中、未取得分发权、功能回归、真机验收缺失或未获项目所有者明确许可时，不公开发布。本项目不会自动创建远端、标签或 GitHub Release。如需回退，优先以旧版源码修复并使用更高 versionCode 重新构建，保留签名和用户数据，不要求先卸载。

## 1.9.9 发布前复核

tools/release.py 检查主清单权限、导出组件和备份排除项。依赖合并可能增加声明，仍应使用 Android SDK 的 aapt dump permissions 和 aapt dump xmltree 检查最终 APK。性能回归可运行 sh gradlew -I planet.gradle :app:testDebugUnitTest --tests "*PerformanceTest"，从测试 XML 搜索 VP_PERF。测量为预热两轮后五轮中位数，分配量不等于驻留内存，模拟环境不能替代真机冷启动和帧耗时。
