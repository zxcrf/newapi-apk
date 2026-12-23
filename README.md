# New API 管理（Android）

一个面向 **管理员** 的原生 Android 客户端，用于管理自建的 [new-api](https://github.com/QuantumNous/new-api) LLM 网关。
它直接调用 new-api 的面板接口（`/api/*`），针对 **v1.0.0-rc.25** 的鉴权模型开发（Bearer 短期令牌 + HttpOnly 刷新 Cookie，或个人访问令牌 PAT）。

## 功能

| 页面 | 能力 |
| --- | --- |
| 登录 | 站点地址 + 账号密码（支持 2FA）、GitHub OAuth（应用内 WebView）、系统访问令牌（PAT）；密码经 Android Keystore 加密保存，会话过期自动续期 |
| 概览 | 今日消费 / RPM / TPM、渠道健康、账号余额、7/14/30 天消费趋势、模型与用户消费排行 |
| 渠道 | 搜索 / 状态 / 类型 / 分组筛选与排序；启用禁用、测试（可选模型）、更新余额、复制、删除、批量清理禁用渠道；新建与编辑（密钥、模型、分组、优先级、权重、标签、模型重定向、参数/请求头覆盖等），拉取上游模型列表，2FA 查看密钥 |
| 日志 | 类型 / 时间范围 / 用户 / 令牌 / 模型 / 渠道 / 分组 / 请求 ID 筛选，消费统计条，展开查看完整内容与附加信息 |
| 用户 | 搜索、增删、启用禁用、提升/降级管理员、调整额度（增加/扣减/覆盖）、编辑资料与重置密码 |
| 我关注的用户 | 在用户列表点星标关注；集中查看余额、今日与近 7 天消费、预计可用天数、最近使用时间、每日消费与常用模型，可直接充值。关注列表只保存在本机，按站点区分；7 天统计依赖站点开启数据看板 |
| 更多 | 我的令牌（创建 / 启停 / 删除 / 复制 Key）、兑换码（批量生成 / 启停 / 清理）、模型定价、系统设置（原始配置项，仅 root）、生成 PAT、退出登录 |

宽屏（≥720dp，平板或折叠屏展开）自动切换为侧边导航栏，手机使用底部导航。

## 构建

要求 JDK 17 与 Android SDK（compileSdk 35）。

```bash
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease      # 未配置正式签名时使用仓库内的开发密钥签名，可直接安装并覆盖升级
```

> 仓库内 `app/keystore/dev-signing.jks` 是一把公开的开发签名密钥，只用于保证每次 CI 构建的 APK 签名一致、
> 能互相覆盖安装。如果你会长期使用本应用，建议改用下方的私有签名并重新安装一次。

GitHub Actions（`.github/workflows/android.yml`）在每次推送时构建 debug 与 release APK 并作为构建产物上传；
推送 `v*` 标签会自动创建 Release 并附带 APK。CI 构建的 `versionCode` 为 `100 + 运行序号`，版本名形如 `1.0.2+build.N`，
因此任何较新的构建都可以直接覆盖安装较旧的构建。

### 服务端接口注意事项

- `PUT /api/channel/` 不接受 `status` 字段（会返回 "Invalid parameters"），启用/禁用走 `POST /api/channel/:id/status`；App 已按此处理。
- 查看渠道密钥需要登录会话加 2FA 动态码换取的 Security Proof，PAT 登录无法查看。

### 可选：正式签名

在仓库 Secrets 中配置 `KEYSTORE_BASE64`（keystore 文件的 base64）、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`，
或在本地放置 `keystore.properties`：

```properties
storeFile=/path/to/release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

## 鉴权说明

- **账号密码**：`POST /api/user/login` → 15 分钟有效的 Access Token + 30 天刷新 Cookie。应用在令牌快过期或收到 401 时自动调用
  `POST /api/user/auth/refresh`（携带 `X-Auth-Session` 与站点 Origin）；刷新失败且勾选了"记住密码"时会静默重新登录。
- **GitHub OAuth**：`POST /api/oauth/state` 获取 state → WebView 打开 GitHub 授权 → 拦截站点 `/oauth/github` 回调 →
  `GET /api/oauth/github?code&state` 换取会话。站点需已在后台启用 GitHub 登录，且 OAuth App 的回调地址指向站点本身。
- **访问令牌（PAT）**：网页端「个人设置」生成的系统访问令牌，`Authorization: Bearer <token>` 直接调用，长期有效。
  PAT 无法查看渠道密钥（该操作要求登录会话 + 2FA Security Proof）。

## 目录结构

```
app/src/main/java/com/newapi/admin
├── data/            模型、API 客户端（OkHttp + kotlinx.serialization）、会话与加密存储
└── ui/              Jetpack Compose 界面（Material 3），按功能分包
```
