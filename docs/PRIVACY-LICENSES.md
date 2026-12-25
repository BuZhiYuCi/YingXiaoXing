# 隐私、依赖和授权边界

## 权限和数据流

- 片库自动更新默认启用，应用会向启用的点播源发送所收藏影片的 ID 查询详情。后台由系统 JobScheduler 限制在非计费网络，前台打开片库及手动检查可能使用移动数据。设置可关闭自动检查，无痕模式暂停自动检查。应用不上传观看进度，不申请开机广播或通知等额外权限。

- 搜索自动测源默认在前台非计费 Wi-Fi 下向当前片源和媒体服务请求首集样本；设置可关闭，无痕模式不自动抽检。手动检测不限制网络。最多 240 个结果片名暂留在主页活动内存，不加入持久化搜索历史；清理历史时一并清除。拼音提示在本机匹配。
- mandarin.dat：Unicode 17.0 Unihan kMandarin，U+3400–U+9FFF 范围取首个无声调读音。原始数据链接、摘要见 THIRD-PARTY-NOTICES.txt，随包保留 Unicode-3.0.txt。

- INTERNET、ACCESS_NETWORK_STATE：播放、片单、海报、节目单、缓存、测速、投屏和同步。第三方服务能看到请求来源及相应查询、链接或请求头。自定义源和部分直播支持 HTTP，明文链路不保密。不要在不可信网络使用含私有参数的地址。
- CAMERA：仅在选择扫码接收时申请，画面在本机识别。配对使用短时二维码、TLS 证书指纹和双端核对，不使用账号服务器。仅在可信 Wi-Fi 配对；不默认传片源，但播放路径仍可能携带隐私。
- FOREGROUND_SERVICE、FOREGROUND_SERVICE_DATA_SYNC、POST_NOTIFICATIONS：后台下载和任务通知。通知可能显示片名，锁屏可见性由系统控制。MODIFY_AUDIO_SETTINGS 用于播放音量。最终权限以合并后的 APK 清单为准。
- 历史、收藏、片源、测速、搜索词和偏好在应用私有目录中，不等于加密存储。配置导出由系统文件选择器指定位置，可能带地址、进度和敏感参数；请勿把备份提交到仓库。清理应用缓存不会清除下载、历史或收藏，分别到对应页面管理。
- 无痕模式不会清除已有数据，也不能阻止网络服务记录请求。投屏会向所选电视传送媒体 URL。临时播放清单和测速任务用私有缓存文件交接，异常中断可能留存。应用级崩溃记录只写异常类型与有限堆栈，不保存异常正文，读取后清除；旧格式不再显示。系统和第三方 SDK 的日志不在此保证内。
- 禁用应用备份，启动页为外部入口；各厂商的设备迁移行为仍需实机检查。不要公开未经脱敏的 logcat、测试报告、私人订阅、备份或录屏。

## 必须保留的文件

| 对象 | 核查来源及要求 |
|---|---|
| 静观 TV Android、相关 LibreTV 代码 | [android-v2.0.24](https://github.com/wangshaojie/LibreTV-App/tree/android-v2.0.24)、[LibreTV](https://github.com/LibreSpark/LibreTV)。保留上游版权、变更说明和 AGPL-3.0-or-later；分发 APK 时同时提供对应版本可构建源码、许可证和构建说明，修改版提供网络交互时注意 AGPL 第 13 条。 |
| AndroidX、Media3、Guava、Kotlin、JetBrains annotations | 1.8.0 releaseRuntimeClasspath 的 Maven POM 及 Guava 父 POM 标注 Apache-2.0。完整版本清单见 app/src/main/assets/THIRD-PARTY-NOTICES.txt；保留 Apache-2.0.txt 及相关声明。 |
| ZXing Core 3.5.3 | [原始 JAR](https://repo.maven.apache.org/maven2/com/google/zxing/core/3.5.3/core-3.5.3.jar)，保留 app/libs/ZXing-LICENSE.txt 及 APK 内同名声明。 |
| Mozilla CA 根证书 | certifi 的公开证书，不是签名私钥。保留 cacert.pem、ca-bundle-source.txt、certifi-LICENSE.txt 和 [MPL-2.0.txt](https://www.mozilla.org/MPL/2.0/)。 |
| Wrapper、测试与 CI | [Gradle 8.9](https://gradle.org/release-checksums/) Wrapper 与 Apache-2.0 声明一起保留。JUnit、Robolectric、Gitleaks 和 Actions 是开发或检查工具，不打入 APK。checkPlanet 内的短测试素材仅用于本地合成测试。 |
| 图标与素材 | sg_icon.xml 和 tv_banner.xml 是本分支使用的应用标识；公开版已移除未使用的上游旧图标。代码许可证不自动授予商标使用或第三方图片权利，发布前复核未使用素材和品牌。 |

## 仍需人工决定

公开订阅链接、片源接口、节目单、台标、封面及影视内容不因可访问而获得再分发授权。当前公开版无预置播放源。停用某个源不等于允许公开分发。公开发布前逐项核实使用条款，必要时移除未获授权的预置地址及相关示例，更新迁移逻辑并重测。模拟截图不得混用真实账号或受保护素材。本清单为工程核对，不是版权授权书或合规保证。

## 电视节目单与频道图标

选择并保存用户自填节目单后，设备直接访问所选服务，服务方可见网络地址。公开版不预置 XMLTV 订阅。订阅和图标需有权使用，权利归各自权利人。安装包不附带抓取的节目数据、频道图标或媒体内容。

## 1.9.9 备份边界

保留 allowBackup=false；Android 12 及以上显式排除云备份与设备迁移的私有文件、数据库、偏好和专属外部目录（含设备保护存储）。不改变应用内用户选择的同步与导出功能。换机前请主动核对要保留的记录，离线视频不随记录迁移。厂商自有迁移工具行为仍需实机核实。

星轨蓝：orbit_day.png、orbit_night.png 为本版使用 OpenAI 图像生成工具生成的背景图，不包含第三方片源、影视海报或用户素材。
