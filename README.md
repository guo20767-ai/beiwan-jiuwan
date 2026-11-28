# <img src="docs/screenshots/app-icon.png" alt="背完就玩应用图标" width="44"> 背完就玩

**先把单词背好，再放心玩。** 背完就玩是一款 Android 个人专注工具。你选出容易分心的应用，开始专注后，Android 会暂时阻止这些应用打开。墨墨开放 API 确认达到当天目标后，背完就玩会请求系统恢复访问。

## 软件介绍

- **今日学习**：查看墨墨同步的已完成数、今日目标、学习时长，以及待复习与待选词估算。
- **自选限制名单**：只暂停你选择的应用。墨墨、电话、输入法、桌面和必要的系统组件受保护。
- **系统级暂停**：0.2.28 通过你授权的本机无线调试请求 Android 暂停应用。点击受限应用时，由 Android 显示暂停提示。只需安装一个 APK，首次在通知栏输入一次配对码，两个端口自动查找。
- **达标解锁和应急退出**：正常解锁依据墨墨接口的完成进度。你也可以在设置中确认应急退出。
- **凭据保存在本机**：墨墨 Token 通过 Android Keystore 支持的 AES-GCM 加密保存，用于请求墨墨官方 HTTPS 接口。

这是独立项目，与墨墨官方无隶属关系。

### 应用画面

| 专注首页 | 应用选择 | 设置与绑定 |
| :---: | :---: | :---: |
| <img src="docs/screenshots/focus-home.png" alt="专注首页：今日进度、待复习与开始专注" width="230"> | <img src="docs/screenshots/app-selection.png" alt="应用选择：搜索和勾选想暂停的应用" width="230"> | <img src="docs/screenshots/settings.png" alt="设置页：外观和墨墨 Token 绑定入口" width="230"> |

画面来自 0.2.25 的演示环境。学习进度和勾选状态为示例，应用选择展示的是公开应用的真实名称和图标。

## 下载与使用

- [GitHub Releases 下载 APK](https://github.com/guo20767-ai/beiwan-jiuwan/releases/tag/v0.2.28)
- [从安装到完成一次专注](docs/使用教程.md)
- **0.2.28 单 APK 版**无需另装 Shizuku。系统级暂停要求 Android 11 或更高版本，并且专注期间无线调试连接可用。
- **已实测**荣耀 Magic7 Pro（Android 16）的通知栏配对、重连、连续两次系统拦截和恢复。其他品牌尚未纳入真机验证。这版尚未重新实测墨墨达标触发的自动恢复。
- **0.2.25 旧版**仍需独立安装并启动 Shizuku。
- 本仓库软件源码依据 [PolyForm Noncommercial 1.0.0](LICENSE) 提供，仅按许可证条款用于非商业目的。第三方依赖分别遵循各自许可证。
- [第三方许可与库的替换方法](docs/第三方许可.md)

### 从源码构建

准备 JDK 17、Android SDK 35 和 Build Tools 35.0.0。Windows 在项目根目录运行：

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

macOS / Linux 使用 `sh ./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug`。测试包位于 `app/build/outputs/apk/debug/`。自己的 Debug 签名可能与旧测试包不同。如需替换不同签名的版本，先结束专注并确认原来的应用都已恢复。

## 反馈

报告问题时请提供机型、Android 版本、应用版本和复现步骤。截图或日志中的账号信息、Token 和无线调试配对信息请先遮盖。
