# Changelog

格式参考 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，版本号遵循
[语义化版本](https://semver.org/lang/zh-CN/)。2.3.x 及更早的记录见
[docs/CHANGELOG-archive.md](docs/CHANGELOG-archive.md)。

## [2.6.1] - 2026-12-09

### 变更

- 锁屏表盘改为后台直接拉起（不再走悬浮窗层），`SYSTEM_ALERT_WINDOW` 仅保留作后台启动豁免；
  全屏意图通知降为未授权时的兜底；开关默认关闭，表盘已显示时去重
- 锁屏表盘增加清单静态 `SCREEN_OFF` 接收器：桌面进程被系统回收后仍能拉起表盘，
  进程存活时自动让位避免重复触发

## [2.6.0] - 2026-12-09

### 新增

- 应用列表新增第六种布局「环形蜂窝」：第 1 个应用固定在屏幕正中，按 1 / 6 / 12 / 18 的
  环容量向外铺成同心晶格；配径向鱼眼（越靠外越小、越淡、越向心）。设计和取舍见
  [docs/design/hive-layout.md](docs/design/hive-layout.md)
- 环形蜂窝按「一张可拖的地图」交互：图标保持设置尺寸铺满整张盘，屏幕只显示其中
  一块。单指任意方向拖动、甩动带惯性（摩擦 0.55×）、越界只跟 34% 并自动弹回；
  表冠纵向平移 378ms，与普通列表同向同速；整张盘装得下时不接管任何滚动。
  左右边界为「内容边缘贴到视口边缘」，最外圈够不到屏心是预期行为。
- 环形蜂窝支持双指缩放（0.48× ~ 1.38×）：以两指中点为锚，捏合时盘面跟着手指原地
  放大、缩小，越界只跟 22% 并回弹；拖动与惯性在放大后仍与手指 1:1。
- 支持给单个应用设置自定义图标：长按应用 →「自定义图标」，可选本地图片（自动居中
  方形裁剪）或从已安装的 ADW 图标包里挑一个图标。图标在选择时固化成本地 PNG，之后
  与图标包是否卸载无关；「恢复默认图标」回到系统 / 图标包图标。目前只对普通应用生效，
  文件夹、快捷启动项、内置设置入口不在范围。

### 变更

- 原「蜂窝」更名「错位蜂窝」（`LayoutMode.Honeycomb` → `LayoutMode.StaggeredGrid`，
  `NativeHoneycomb*` → `NativeStaggeredGrid*`），与新布局在名称和代码上都区分开。
  落盘值 `"honeycomb"`（布局档案 JSON 的 `layoutMode`、`honeycomb_*` 偏好键）保持不变，
  旧配置照常读回

### 修复

- 设置页从顶部起步滑动时的明显卡顿：浮动标题原来在页面体里读折叠进度，和 `LazyColumn`
  的 item 登记同属一个重组作用域，滚动头 48dp 内每帧重启整页、重建全部 item 并重组
  可见行。改为把进度作为状态下传给标题层、只在其中读取一次，标题的位移、缩放与遮罩
  仍逐帧插值，观感不变

## [2.4.0] - 2026-11-06

仓库公开后的第一个版本。

### 变更

- 仓库以 GPL-3.0 开源，补充 `LICENSE`、`THIRD_PARTY_NOTICES.md`、`CONTRIBUTING.md`、`SECURITY.md`
- 发布签名不再进入版本库：`keystore.properties` 与密钥文件改为本地文件 + CI Secrets 注入
- 表盘市场的默认地址改为构建期可覆盖：`-PflulyWatchStoreBaseUrl=https://your-host/api`
- 关于页的交流群入口改为复制群号（原来的邀请链接带一次性 `authKey`，会失效）
- 接受外部 PR，补充贡献流程与改动前置讨论范围

### 移除

- 清理未使用的权限声明：`SYSTEM_ALERT_WINDOW`、`ACCESS_NOTIFICATION_POLICY`、`REQUEST_DELETE_PACKAGES`
- 从仓库移除内部工作目录与重复源码备份

### 修复

- 无障碍权限说明文案此前声称“Fluly 并不联网”，与实际行为不符，改为如实描述用途与能力边界

### 工程

- CI 增加 `:app:testDebugUnitTest` 任务；Release 构建改为 tag 触发并支持签名注入
- 新增 issue / PR 模板