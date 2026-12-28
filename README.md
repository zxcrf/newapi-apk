# New API 管理（Android）

一个面向 **管理员** 的原生 Android 客户端，用于管理自建的 [new-api](https://github.com/QuantumNous/new-api) LLM 网关。
它直接调用 new-api 的面板接口（`/api/*`），适配 **v1.0.0-rc.41** 及其 tokengo 二开分支（Bearer 短期令牌 + HttpOnly 刷新 Cookie，或 `nap_` 访问令牌；敏感操作需安全验证）。

## 功能

| 页面 | 能力 |
| --- | --- |
| 登录 | 站点地址 + 账号密码（支持 2FA）、GitHub OAuth（应用内 WebView）、系统访问令牌（PAT）；密码经 Android Keystore 加密保存，会话过期自动续期 |
| 概览 | 按运营者的口径打开即看：顶部“需要关注”自动列出上游余额不足、计费异常、被自动禁用或被健康路由暂停的渠道、故障分组、成功率偏低、利润不达标的渠道、余额为负 / 快用完 / 今日消费突增的用户、低于充值约定的关注用户，每一行写出前三个对象和其余还有几个，点进去就是只列这些对象、最严重排最前的页面（渠道 / 用户 / 上游对账 / 关注列表 / 错误日志），页面上有一个带数量的筛选标签，点 × 回到全部；并注明实际检查了哪些项和检查时间，从别的页面回来时超过 45 秒会自动重读；今日收入（对比昨日同时段）、上游今日花费与粗算毛利、近两小时真实请求成功率、最先用完的上游钱包还能撑多久；7/14/30 天收入趋势、模型与用户排行（点开即该模型 / 用户的日志）；服务端开启时显示用量统计（缓存读写、分组排行）与分组监控；站点没开数据看板时会说明 |
| 渠道 | 未筛选时把被自动禁用（附服务器给出的原因与时间）和真实流量失败率高、被健康路由暂停的渠道置顶；每个渠道三行、字段上下对齐：名称、类型与开关 / 测试，分组与模型，优先级 / 权重、并发、响应、已用；余额、成本、利润不达标以及近期失败数 / 总数、限流数与首字 P90（需站点为分组开启健康路由，仅 root）有数据才另起一行；颜色只用于响应快慢、并发接近上限、余额不足和故障，已禁用的渠道变淡；边输边搜，状态 / 分组 / 类型筛选与排序，“告警”筛选只看被自动禁用 / 被路由暂停（含刚恢复的）/ 失败率偏高 / 利润不达标的渠道；列表内直接启停、测试（可选模型）、调整优先级与权重、跳转该渠道日志；更新余额、复制、删除、批量清理禁用渠道；新建与编辑时模型和分组从列表勾选（上游模型 / 站内模型），密钥与地址一键粘贴，模型重定向、参数/请求头覆盖等，最大并发，安全验证后查看密钥；在途请求数、上游成本配置与利润判定 |
| 日志 | 所选时间范围内有错误时，顶部用一行给出错误条数以及集中在哪些渠道和模型（可左右滑动），点一下只看这些错误；时间、类型、用户、模型、渠道、令牌、分组均可点选筛选，也可在日志详情里点漏斗只看同一项；模型列表只列当前条件下日志里出现过的模型，没有条件时列本站启用渠道供应的模型；支持自定义时间与请求 ID；顶栏显示消费 / RPM / TPM；点眼睛图标隐藏用户、令牌、分组、渠道名、IP 与总消费，便于截图和投屏；每条日志三行：状态、模型、费用、时间；分组、渠道、首字（TTFT）与总耗时（E2E），非流式只有总耗时；用户与 token；错误另起一行显示原因；首字耗时 10 秒内绿、30 秒内黄、超过 30 秒红；点日志打开详情：先是错误原因、费用、TTFT、E2E 和速度，再是归属、token 构成、计费和可复制的编号，原始字段默认折叠；管理 / 登录 / 安全 / 访问令牌事件读取审计日志 |
| 用户 | 不用先关注谁：顶部自动列出余额为负、已用完、按近一周速度 3 天内用完、今日消费是平时 3 倍以上的用户，可直接充值或看日志；列表默认把今日消费多的排在前面并显示每人今日消费（依赖站点开启数据看板，否则按注册时间）；按备注 / 名称 / 邮箱 / ID 边输边搜，按分组、状态、余额筛选与排序，“告警”筛选只看余额为负 / 快用完或已用完 / 今日消费突增的用户；快捷金额充值 / 扣减 / 设定余额，点选分组，随机生成密码并复制，跳转该用户日志；增删、启用禁用、提升/降级管理员；按用户设置分组可见性 / 专属倍率 / 显示名；保留用户名占位账号折叠显示 |
| 我关注的用户 | 在用户列表点星标关注；集中查看余额、今日与近 7 天消费、预计可用天数、最近使用时间、每日消费与常用模型，可直接充值；可为每人记录“余额低于多少时充值多少”的约定，低于约定时置顶提醒，确认后按约定金额充值（不会自动充值）。关注列表和约定只保存在本机，按站点区分；7 天统计依赖站点开启数据看板 |
| 上游对账 | （tokengo 二开，仅 root）各上游钱包的余额、可用时长、花费、充值与账外变动；按密钥逐日核对上游账单与本站用量，点开看差异原因与各模型明细，可确认差异或采用价目比；后台定时检查，余额不足、计费异常或检查本身失效时发手机通知，每个钱包可单独设提醒线或关闭提醒 |
| 预警通知 | 管理员都可用，在概览右上角的铃铛里设置：渠道被服务器自动禁用（附原因）、分组探测故障、站点连续两次检查都连不上时发手机通知；root 另有上游余额与计费异常 |
| 更多 | 我的令牌（创建 / 启停 / 删除 / 复制 Key / 切换分组）、兑换码（批量生成 / 启停 / 清理）、模型定价（含我的分组倍率）、系统设置（原始配置项，仅 root）、访问令牌（生成 / 吊销 `nap_` 令牌）、退出登录 |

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
推送 `v*` 标签会自动创建 Release 并附带 APK。CI 构建的 `versionCode` 为 `200 + 运行序号`，版本名形如 `1.0.2+build.N`，
因此任何较新的构建都可以直接覆盖安装较旧的构建。

### 服务端接口注意事项

- `PUT /api/channel/` 不接受 `status` 字段（会返回 "Invalid parameters"），启用/禁用走 `POST /api/channel/:id/status`；App 已按此处理。
- **安全验证（rc.41）**：启用/禁用/升降级/删除用户、重置密码、创建管理员、查看渠道密钥、生成/吊销访问令牌，都需要先 `POST /api/verify`
  （`scope` + 与操作绑定的 `context`，两步验证码；账号没有 2FA 时可用密码）换取一次性 `X-Security-Proof`，1 分钟内有效、只能用一次。
  App 会先不带凭证请求，服务端返回 `SECURITY_PROOF_REQUIRED` 时弹出验证框再重试。只绑定了 Passkey 的账号无法在 App 内完成验证。
- `GET /api/user/token` 已移除，访问令牌改由 `/api/user/access_tokens` 管理（仅限账号密码 / GitHub 登录会话）。旧版 32 位令牌在服务器升级后 30 天停用，且不能做安全验证。
- 管理 / 登录类日志已迁到 `/api/audit`；`PUT /api/user/` 会忽略 `quota`，余额修改走 `add_quota`；兑换码额度必须大于 0。
- 服务端开启 `PASSWORD_LOGIN_ENCRYPTION_ENABLED` 时，App 会从 `/api/user/login/encryption-key` 取公钥，用 v2 信封（RSA-OAEP-SHA256 + AES-GCM）加密密码。
- tokengo 二开接口：`/api/user/:id/group_overrides`、`/api/group/details`、`/api/channel/:id/upstream_rate`、`/api/channel/upstream_rate`、
  `/api/analytics/summary/all`、`/api/group-monitor/status`、`/api/group-monitor/channel-health`、`/api/upstream-billing/*`；保存 `GroupRatio` / `GroupGroupRatio` 或用户专属倍率时如返回 `MARGIN_BELOW_FLOOR`，确认后带 `?force=1` 重存。

- 成功率来自 `/api/perf-metrics/summary`（真实请求在重试之后的最终结果）；按用户的用量来自 `/api/data/users`，因为 `/api/data/` 不按用户分组。两者都依赖站点开启相应的统计。
- 错误日志只有站点开启了错误日志记录才会有；成功率低于 100% 而错误日志为 0 时，概览会提示站点没有记录错误日志。

### 预警通知

- 预警由手机定时（默认 30 分钟，最短 15 分钟）读取站点判断，没有推送服务器；系统省电策略可能推迟检查。root 读取 `/api/upstream-billing/overview`，所有管理员读取禁用渠道列表与分组监控。
- 点通知会直接打开它说的那些对象：余额不足的钱包、计费异常的密钥、被自动禁用的渠道、故障分组下的渠道。
- 渠道被自动禁用、分组故障各在出现时提醒一次；安装或打开开关后的第一次检查只记录现状，不提醒已有的问题（它们已经在概览顶部）。
- 一次检查失败不提醒，连续两次都连不上站点才提醒，恢复后重新计数。
- 站点要先开启上游对账，且只覆盖服务器能读账单的 new-api / sub2api 类上游。提醒线默认跟随站点设置，按钱包单独设置的值只存在本机。
- 同一钱包变低时提醒一次，用完时再提醒一次，持续不足每 12 小时提醒一次；计费异常要连续两次检查都存在才提醒。
- 立即同步、确认差异、采用价目比、改名只能用账号密码 / GitHub 登录，访问令牌登录时隐藏。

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
- **访问令牌**：`nap_` 开头、按权限范围（scope）授权的令牌，`Authorization: Bearer <token>` 直接调用。用于本应用时需勾选：
  `profile:read`、`channel:read/operate/write/sensitive_write`、`group:read`、`log:read`、`user:read/write`、`api_key:read/write/reveal`、
  `redemption:read/write`，root 另加 `option:read/write`，上游对账加 `ops:read`，查看渠道密钥加 `channel:secret_view`，审计日志加 `audit:read`。
  「更多 → 访问令牌」生成时已按此预选。

## 目录结构

```
app/src/main/java/com/newapi/admin
├── data/            模型、API 客户端（OkHttp + kotlinx.serialization）、会话与加密存储
└── ui/              Jetpack Compose 界面（Material 3），按功能分包
```
