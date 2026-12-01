# 锁屏自习（FocusLock）· Android App

把 HTML 原型落成的真实 Android 应用（Kotlin）。装到手机、开完权限即可使用。

## 功能（当前版本 = 锁机核心 Phase 1）

- **待办自动锁机**：新建待办选开始/截止时间，到开始时间手机自动进入全屏锁机
- **锁机**：全屏倒计时，HOME 键/切换应用会被 1 秒内拉回锁屏，非白名单 App 打不开
- **白名单**：锁机期间只能打开勾选的 App；锁屏上有"打开白名单应用"入口
- **音乐/听书退后台即关**：白名单条目长按可标记为"音乐类"，锁机期间退到后台立即关闭并拉回锁屏
- **防绕过**：设备管理员防卸载；开机自动恢复闹钟
- **带代价的逃生口**：锁机期间可提前结束，但必须填理由 + 可选附成果截图 + 输入解锁密码（首次用时设置 4-6 位）；所有逃生留痕在"权限"页的"逃生记录"里，密码在"权限"页可设置/更换
- 深夜/锁屏状态也能正常锁（showWhenLocked）

**未包含（Phase 2）**：按 App 限流量。需要自建 VPN 防火墙服务（VpnService），代码量大，建议先验证 Phase 1 锁机是否好用再做。

## 打包 APK（两条路，选一条）

### 路线 A：GitHub Actions 自动打包（推荐，本机不用装任何东西）
1. 在 GitHub 新建一个仓库（Private 即可）
2. 把 `FocusLockApp` 整个文件夹里的内容上传到仓库根目录
3. 仓库 → Actions → 等待 "Build APK" 跑完（约 3 分钟）
4. 在该次运行页面下载 artifact `FocusLock-debug-apk`，得到 `app-debug.apk`
5. 传到手机安装

### 路线 B：Android Studio（本机已装过 SDK）
1. 用 Android Studio 打开 `FocusLockApp` 文件夹，等 Gradle Sync 完成
2. Build → Build Bundle(s)/APK(s) → Build APK(s)
3. APK 在 `app/build/outputs/apk/debug/`
4. 手机用 USB 连接后可直接 Run 到手机上

## 安装后的权限开通（重要，按顺序）

打开 App → 底部"权限"页，逐项点"去开启"：

1. **悬浮窗（显示在其他应用上层）** ← 最关键，没有它锁屏弹不出来
2. **使用情况访问** ← 没有它 App 不知道你当前在用哪个应用
3. **设备管理员** → 激活（防卸载）
4. **精确闹钟** → 允许
5. **电池优化** → 忽略（否则后台服务可能被系统杀）
6. **通知** → 允许

全部开完后再创建待办/点"锁 25 分钟"测试。

## 使用流程

1. "白名单"页勾选锁机时允许用的 App（如背单词、词典）
2. 长按音乐/听书类 App，标记为音乐类
3. "待办"页新建：任务 + 开始时间 + 截止时间 → 保存
4. 到开始时间自动锁机；或者顶部直接点"锁 25 分钟"

## 技术结构

```
Store.kt          数据（待办/白名单/音乐标记/锁机状态，SharedPreferences）
MainActivity.kt   主界面：待办、白名单、权限自检、快捷锁机
LockActivity.kt   全屏锁屏：倒计时、白名单入口、长按放弃
LockService.kt    前台守护服务：每秒查前台应用，非白名单拉回锁屏；音乐退后台即杀
AlarmReceiver.kt  待办开始时间闹钟 → 自动锁机
BootReceiver.kt   开机恢复闹钟
AdminReceiver.kt  设备管理员
```

设计 token 与 `focus-lock-prototype.html` 一致：墨绿 #2C5F4F 主色、暖橙 #E8833A 紧迫感、暖纸 #F6F5F1 底色。
