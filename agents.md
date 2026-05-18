# xxgkami-pro 项目 AI 文档

> 小小怪卡密验证系统 Pro — 面向 AI 助手的项目上下文文档

---

## 项目概述

卡密（激活码）生成、销售、验证的全栈管理系统，完全免费开源。适用于软件授权、在线教育、电商优惠券等场景。

- **当前版本**：v1.0.2
- **仓库地址**：https://github.com/xiaoxiaoguai-yyds/xxgkami-pro

---

## 技术栈

### 前端
| 项 | 值 |
|---|---|
| 框架 | Vue 3.5.21 |
| 构建 | Vite 7.1.6 |
| UI 库 | Element Plus 2.11.4 |
| 图标 | @element-plus/icons-vue 2.3.2 |
| 加密 | crypto-js 4.2.0 |
| 二维码 | qrcode 1.5.4 |
| 表格导出 | xlsx 0.18.5 |
| 开发端口 | 5173 |

### 后端
| 项 | 值 |
|---|---|
| 框架 | Spring Boot 3.5.6 |
| 语言 | Java 17 |
| 包名 | org.xxg.backend.backend |
| 服务端口 | 8080 |
| Context Path | /api |
| 数据库 | MySQL 8.0（库名：kami） |
| ORM | Spring Data JPA + MyBatis（Mapper） |
| 安全 | Spring Security + JWT（JJWT 0.11.5） |
| Session | Spring Session JDBC（超时 30 分钟） |
| 缓存/锁 | Redis + Redisson 3.30.0 |
| 加密 | BCrypt / Argon2id / AES-GCM / ECC（BouncyCastle 1.78.1） |
| 双因素认证 | TOTP（dev.samstevens.totp 1.7.1） |
| 邮件 | Spring Mail |

---

## 目录结构

```
xxgkami-pro/
├── src/                                    # 前端源码（Vue 3）
│   ├── main.js                             # 应用入口
│   ├── App.vue                             # 根组件（路由/页面切换逻辑在此）
│   ├── style.css                           # 全局样式
│   ├── components/                         # 所有页面组件（共 18 个）
│   │   ├── loginform.vue                   # 登录页
│   │   ├── NavigationBar.vue               # 顶部导航栏
│   │   ├── Dashboard.vue                   # 管理员仪表盘
│   │   ├── HomePage.vue                    # 用户首页
│   │   ├── UserPage.vue                    # 用户中心
│   │   ├── UserSettingsPage.vue            # 用户设置
│   │   ├── UserManagePage.vue              # 用户管理（管理员）
│   │   ├── KeysManagePage.vue              # 卡密管理
│   │   ├── OrdersManagePage.vue            # 订单管理
│   │   ├── PricingManagePage.vue           # 定价管理
│   │   ├── ApiManagePage.vue               # API 密钥管理
│   │   ├── SettingsPage.vue                # 系统设置
│   │   ├── MaintenanceAdmin.vue            # 维护模式管理
│   │   ├── SystemInfo.vue                  # 系统信息/更新检查
│   │   ├── OverviewPage.vue                # 数据概览
│   │   ├── NotificationPage.vue            # 通知页
│   │   └── HelloWorld.vue                  # 示例组件（可忽略）
│   ├── services/
│   │   └── api.js                          # HTTP 请求封装（含 JWT 自动刷新）
│   ├── utils/
│   │   └── clipboard.js                    # 剪贴板工具
│   └── data/
│       └── mockData.js                     # 本地模拟数据
│
├── backend/                                # 后端源码（Spring Boot）
│   ├── pom.xml                             # Maven 依赖
│   ├── keys/                               # 加密密钥（勿提交到公开仓库）
│   │   ├── aes.key                         # AES-GCM 密钥
│   │   ├── ecc_priv.key                    # ECC 私钥（签名）
│   │   ├── ecc_pub.key                     # ECC 公钥（验签）
│   │   └── pepper.key                      # 密码 Pepper
│   └── src/main/java/org/xxg/backend/backend/
│       ├── BackendApplication.java         # 主启动类
│       ├── config/
│       │   ├── DatabaseInitializer.java    # 启动时数据库初始化
│       │   ├── SecurityConfig.java         # Spring Security + JWT 白名单配置
│       │   └── WebConfig.java              # CORS / Session 配置
│       ├── controller/                     # REST 控制器（共 12 个）
│       │   ├── AuthController.java         # /api/auth/** 登录、注册、Token 刷新
│       │   ├── UserController.java         # /api/user/** 用户信息
│       │   ├── AdminUserController.java    # /api/admin/users/** 用户管理
│       │   ├── CardController.java         # /api/admin/cards/** 卡密 CRUD
│       │   ├── CardPricingController.java  # /api/admin/pricing/** 定价管理
│       │   ├── OrderController.java        # /api/orders/** 订单管理
│       │   ├── PaymentController.java      # /api/payment/** 支付回调
│       │   ├── ApiKeyController.java       # /api/admin/apikeys/** API 密钥
│       │   ├── OpenApiController.java      # /api/open/** 对外开放接口
│       │   ├── SettingsController.java     # /api/admin/settings/** 系统配置
│       │   ├── BackupController.java       # /api/admin/backup/** 备份还原
│       │   ├── MaintenanceController.java  # /api/admin/maintenance/** 维护模式
│       │   ├── StatsController.java        # /api/admin/stats/** 统计数据
│       │   ├── SystemMonitorController.java# /api/admin/monitor/** 系统监控
│       │   ├── OAuthController.java        # /api/oauth/** 社交登录
│       │   ├── OnlineUserController.java   # /api/admin/online/** 在线用户
│       │   ├── WebhookTestController.java  # /api/webhook/test Webhook 测试
│       │   └── CustomInterfaceController.java # 自定义接口
│       ├── service/                        # 业务逻辑层（共 13 个）
│       │   ├── AuthService.java            # 认证、Token 生命周期、TOTP
│       │   ├── UserService.java            # 用户信息、密码管理
│       │   ├── CardService.java            # 卡密生成、核销、加密存储
│       │   ├── CardPricingService.java     # 定价配置
│       │   ├── OrderService.java           # 订单业务
│       │   ├── PaymentService.java         # 支付处理
│       │   ├── ApiKeyService.java          # API 密钥管理
│       │   ├── WebhookService.java         # Webhook 回调
│       │   ├── BackupService.java          # 数据库备份/还原
│       │   ├── EmailService.java           # 邮件发送
│       │   ├── KeyManagerService.java      # 加密密钥加载管理
│       │   ├── MaintenanceService.java     # 维护模式开关
│       │   ├── OAuthService.java           # 社交登录
│       │   ├── OnlineUserService.java      # 在线用户统计（Redis）
│       │   ├── SettingsService.java        # 系统设置读写
│       │   ├── StatsService.java           # 数据统计
│       │   ├── SystemMonitorService.java   # 系统资源监控
│       │   ├── TotpService.java            # TOTP 双因素认证
│       │   └── UserService.java            # 用户管理
│       ├── entity/                         # JPA 实体（共 11 个，对应数据库表）
│       │   ├── User.java                   # users 表
│       │   ├── Admin.java                  # admins 表
│       │   ├── Card.java                   # cards 表
│       │   ├── CardCipher.java             # card_cipher 表（加密卡密）
│       │   ├── CardStatus.java             # card_status 表
│       │   ├── CardPricing.java            # card_pricing 表
│       │   ├── Order.java                  # orders 表
│       │   ├── ApiKey.java                 # api_keys 表
│       │   ├── Setting.java                # settings 表
│       │   ├── SocialUser.java             # social_users 表
│       │   ├── MaintenanceSettings.java    # 维护设置
│       │   └── VerificationCode.java       # verification_codes 表
│       ├── mapper/                         # MyBatis Mapper 接口（共 12 个）
│       ├── dto/                            # 请求/响应 DTO（共 7 个）
│       │   ├── LoginRequest.java
│       │   ├── LoginResponse.java
│       │   ├── RegisterRequest.java
│       │   ├── RegisterBindRequest.java
│       │   ├── CreateOrderRequest.java
│       │   ├── ResetPasswordRequest.java
│       │   └── TokenRefreshRequest.java
│       ├── filter/
│       │   ├── JwtRequestFilter.java       # JWT Token 解析过滤器
│       │   └── RequestMonitorFilter.java   # 请求流量监控
│       ├── exception/
│       │   └── GlobalExceptionHandler.java # 全局异常处理
│       └── util/
│           ├── JwtUtil.java                # JWT 生成/验证
│           ├── PasswordUtil.java           # BCrypt 密码加密
│           ├── AdvancedCryptoUtil.java     # AES-GCM / ECC / Argon2id
│           ├── CustomCardObfuscator.java   # 卡密格式混淆
│           └── PaymentUtil.java            # 支付签名验证
│
├── databaes/                               # 数据库脚本（注意目录名拼写）
│   ├── kami.sql                            # 完整建表脚本（11 张表）
│   └── add_machine_code.sql               # 机器码扩展字段
│
├── deployment/
│   ├── nginx.conf                          # Nginx 反向代理配置
│   └── README.md                           # 部署详细指南
│
├── templates/                              # 邮件 HTML 模板
├── public/                                 # 前端静态资源
├── index.html                              # HTML 入口
├── vite.config.js                          # Vite 配置
├── package.json                            # 前端依赖
├── .env.development                        # 开发环境变量（VITE_API_BASE_URL=/api）
├── .env.production                         # 生产环境变量（VITE_API_BASE_URL=/api）
├── install.sh                              # Linux 一键部署脚本（含已知 Bug，建议宝塔部署）
├── README.md                               # 用户文档
└── ANDROID_API_REFERENCE.md               # Android 客户端 API 参考
```

---

## 数据库设计（11 张表）

数据库名：`kami`，脚本路径：`databaes/kami.sql`

| 表名 | 说明 | 关键字段 |
|---|---|---|
| `users` | 普通用户 | id, username, email, password(BCrypt), balance, reg_time |
| `admins` | 管理员 | id, username, password(BCrypt), totp_secret, totp_enabled |
| `cards` | 卡密主表 | id, card_key, card_type, price, status, create_time |
| `card_cipher` | 加密卡密 | id, card_hash(Argon2id), cipher_data(AES-GCM), sign_data(ECC), salt, iv |
| `card_status` | 卡密状态 | id, card_hash, remain_count, total_count, expire_time |
| `card_pricing` | 定价配置 | id, type, value, price, description |
| `orders` | 订单 | id, order_id, user_id, card_id, amount, status, pay_time |
| `api_keys` | API 密钥 | id, key_name, api_key, key_value, status, webhook_config |
| `settings` | 系统配置 | id, setting_key, setting_value |
| `social_users` | 社交账号绑定 | id, user_id, platform, platform_user_id |
| `verification_codes` | 邮件验证码 | id, email, code, expire_time |

---

## 加密体系

卡密采用多层加密存储：

1. **Argon2id**：对卡密明文进行哈希，结果存入 `card_hash`（用于快速查询定位）
2. **AES-GCM**：对卡密数据加密，密文存入 `cipher_data`，IV 单独存储
3. **ECC 签名**：对加密数据进行签名，签名存入 `sign_data`（防篡改）
4. **BCrypt**：用户/管理员密码存储
5. **Pepper**：额外密码加盐（`backend/keys/pepper.key`）

密钥文件统一存放在 `backend/keys/`，由 `KeyManagerService` 在启动时加载。

---

## API 路由规范

- 后端统一前缀：`/api`（由 `server.servlet.context-path=/api` 设定）
- 前端开发代理：Vite 将 `/api/*` 转发到 `http://localhost:8080`
- Nginx 生产代理：`location /api` → `proxy_pass http://localhost:8080`（**不加末尾斜杠**，否则截断 `/api` 前缀）

### 主要路由分组

| 前缀 | 认证 | 说明 |
|---|---|---|
| `/api/auth/**` | 无 | 登录、注册、Token 刷新 |
| `/api/open/**` | API Key | 对外开放接口（卡密验证） |
| `/api/user/**` | JWT（普通用户） | 用户信息、订单、钱包 |
| `/api/admin/**` | JWT（管理员） | 后台管理全部功能 |
| `/api/oauth/**` | 无 | 社交登录回调 |
| `/api/payment/**` | 签名验证 | 支付平台回调 |

---

## 认证流程

```
登录 → 返回 accessToken + refreshToken
     ↓
每次请求携带 Authorization: Bearer <accessToken>
     ↓
accessToken 过期（401）→ 前端自动调用 /api/auth/refresh 换取新 Token
     ↓
refreshToken 过期 → 重新登录
```

前端实现：`src/services/api.js` 中的请求队列机制防止并发刷新。

管理员额外支持 TOTP 双因素认证（可选开启）。

---

## 开发常用命令

### 前端

```bash
# 安装依赖
npm install

# 开发模式（访问 http://localhost:5173）
npm run dev

# 生产构建（输出到 dist/）
npm run build
```

### 后端

```bash
# 在 backend/ 目录下
cd backend

# 开发运行
mvn spring-boot:run

# 生产打包（跳过测试）
mvn clean package -DskipTests
# 产物：backend/target/backend-0.0.1-SNAPSHOT.jar

# 启动 jar
nohup java -jar target/backend-0.0.1-SNAPSHOT.jar > output.log 2>&1 &
```

---

## 环境依赖

| 服务 | 版本要求 | 说明 |
|---|---|---|
| JDK | 17+ | 必须 |
| MySQL | 8.0+ | 必须，库名 kami |
| Redis | 6.0+ | 必须（Session + 分布式锁） |
| Node.js | 18+ | 前端构建 |
| Nginx | 1.18+ | 生产环境反向代理 |

### 关键配置

```properties
# backend/src/main/resources/application.properties
spring.datasource.url=jdbc:mysql://localhost:3306/kami
spring.datasource.username=root
spring.datasource.password=xxgyyds    # 注意：生产环境需修改
server.port=8080
server.servlet.context-path=/api
spring.data.redis.host=localhost
spring.data.redis.port=6379
spring.session.store-type=jdbc
spring.session.timeout=30m
```

---

## 注意事项

1. **`databaes/` 目录名拼写错误**（非 `database`），属于已知历史遗留，勿修改
2. `backend/keys/` 下的密钥文件不应提交到公开仓库
3. `install.sh` 存在已知 Bug，生产部署推荐使用宝塔面板或手动部署
4. Nginx 配置中 `proxy_pass` 末尾**不能**加 `/`，否则 Spring Boot 无法识别 `/api` 前缀
5. `spring.jpa.hibernate.ddl-auto=none`，数据库表结构需手动执行 `databaes/kami.sql` 初始化
6. `AdminMapper` 未在 Glob 中出现，实际存在，路径：`backend/src/main/java/org/xxg/backend/backend/mapper/AdminMapper.java`

---

## Phone SMS Portal 实施约束

1. 不修改或破坏现有公共 API 的路径、请求体、响应结构和既有行为；本功能只允许新增接码相关接口。
2. 保持项目现有风格：后端使用 Spring Boot + JdbcTemplate/Mapper 风格，前端使用当前 Vue 单文件组件与 `src/services/api.js` 封装方式。
3. 优先小步提交式修改：先落约束，再落数据库与后端，再落前端，最后补测试和验证。
4. d1jiema Token 只能服务端保存，前端与消费者页面不得暴露；一次性链接明文只在生成时返回，数据库只保存 token hash。
5. 接码流程采用短请求启动后台任务、前端轮询本系统状态；禁止在公开请求线程中阻塞轮询 120 秒。
6. 新增或更新测试后再做验证；执行并报告 `mvn test`、`npm run build`，若 lint/typecheck 脚本不存在必须如实说明。
7. 如果发现最终架构不可行或会破坏现有公共 API，先停止并说明原因，不硬写。

---

## HeroSMS 官方 API 参考

用户提供的 HeroSMS 官方 API 内容已整理到 `docs/herosms-official-api-reference.md`。

之后凡是涉及 HeroSMS 协议、接口参数、字段名、单位、错误码、返回结构、租号、续租、重发、状态轮询、active-list fallback、history/getHistory、getAllSms、Webhook 等问题，必须先查该文档，再查代码和事件日志。该文档没有覆盖或与线上实际返回冲突时，优先以 HeroSMS 官方文档或线上脱敏原始返回为准，并同步更新该文档。
