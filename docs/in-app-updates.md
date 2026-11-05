# 应用内更新

正式构建仍使用 `ApiConstant.GITHUB_LATEST_URL` 指向本仓库的 GitHub 最新正式 Release。启动检查和设置里的手动检查共用 Activity 级更新状态；关闭自动提示后，手动检查仍可用。版本号按数字段与预发布后缀比较，不再按字符串比较。

选择 arm64 Release APK，交给 Android DownloadManager 下载到本应用外部私有目录 `Download/updates/`，页面显示进度，支持取消或后台下载。下载 ID 与候选文件元数据保存在独立偏好文件中，进程结束后重新打开可恢复检查；后台完成后不强行弹出安装器。

下载完成后检查文件长度、GitHub 提供的 SHA-256（若存在），以及 APK 包名、递增 versionCode 和签名是否与当前应用相符。不同包名、不同签名、降级、损坏文件不进入安装流程。更新专用 FileProvider 只共享 `Download/updates/`，不共享其他文件。下载不使用学校网络客户端、Cookie 或教室功能令牌。

用户首次安装需在系统页面允许当前应用安装其他应用，然后进入系统安装器确认；应用不会静默安装。取消安装后可重新点击安装。新版本启动会清理已经完成升级的下载记录。

## 真机验证用独立测试包

测试构建在隔离目录临时使用以下配置，不提交到正式构建配置中：

- 包名：`team.bjtuss.bjtuselfservice.updatetest`，与正式版及 `.debug` 包均不同。
- 名称：交大自由行·更新测试。
- 起始版本：`v0.0.1` / versionCode 1；目标版本：`v0.0.2` / versionCode 2。
- 正常调试签名，两个版本使用相同测试证书；启用代码及资源精简，保持可调试。
- 仅测试构建将更新检查地址改为独立 HTTPS 静态目录。正式源码、正式版本号 v1.9.0 / 12 和 GitHub 发布记录不变。

在手机安装起始测试包，选择稍后登录，按更新提示下载并安装。包名和签名校验只允许它升级自身，不会覆盖已装正式版或普通调试版。测试包无需学校登录即可验证更新。测试包从低版本升到高版本后，要再测一次低版本流程，可只卸载“更新测试”后重新安装起始包。

本轮已在隔离模拟器完整验证 HTTPS 下载、结束进程后恢复、安装权限跳转、系统安装器升级到 v0.0.2，并核对原正式版和普通调试版版本未变。物理设备上的最终体验由测试包继续验收。

临时测试服务的实际地址、二进制 SHA-256、Nginx 备份与清理信息保存在 BJTUfreec 工作区被忽略的 `var/deploy/updater-20261105/` 中。没有发布 GitHub 测试 Release，社区分支不会被这个测试版本提示更新。

参考：[Android DownloadManager](https://developer.android.com/reference/android/app/DownloadManager)、[安装来源授权](https://developer.android.com/reference/android/content/pm/PackageManager#canRequestPackageInstalls())。
