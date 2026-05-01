# Phone SMS Portal Architecture Proposal

> 号码卡密一次性接码门户系统

---

## 1. Background

运营方持有在 d1jiema.com 平台上的一批虚拟手机号，通过这些号码向消费者出售流媒体/应用会员服务。

**业务流程**：
1. 运营方在 d1jiema.com 上「占用」一个手机号，接收验证码，完成会员充值
2. 运营方将对应的「卡密」卖给消费者（含会员天数信息）
3. 消费者使用卡密中的专属一次性链接，自助接收该手机号上的验证码（用于登录/验证会员身份）
4. 链接使用一次后自动失效

**痛点**：
- 手工管理号码、链接、卡密，成本高、易出错
- 消费者退款后需复用号码，没有系统支撑
- 缺少库存/消耗统计，无法掌握经营数据

---

## 2. Current Architecture

xxgkami-pro 现有模块：
- 通用卡密（`cards` 表）：激活码生成、核销、加密存储
- 订单系统（`orders` 表）：消费记录
- 用户系统（`users` / `admins` 表）：权限管理
- API Key 体系（`api_keys` 表）：对外开放接口

**现有卡密与本需求的差异**：

| 维度 | 现有卡密 | 本需求 |
|---|---|---|
| 绑定对象 | 无绑定 | 绑定具体手机号 |
| 核销方式 | 兑换码验证 | 触发第三方 API 接码 |
| 使用次数 | 可配置多次 | 严格一次 |
| 第三方依赖 | 无 | d1jiema.com API |

结论：**独立建模**，不复用现有 `cards` 表，通过共用管理员认证体系集成到 xxgkami-pro。

---

## 3. Goals

- G1：管理员可批量导入手机号，系统自动生成绑定卡密和一次性接码链接
- G2：消费者通过专属链接自助接码，链接一次性失效
- G3：支持号码复用（消费者退款后，为同一手机号重新生成新卡密+新链接）
- G4：管理员后台提供完整统计：接码次数、号码总量、已消耗、未使用、复用次数
- G5：与 d1jiema.com API 可靠集成，处理「尚未收到」的轮询场景
- G6：接码页面无需登录，安全由一次性 Token 保障

---

## 4. Non-goals

- 不自动在 d1jiema.com 平台充值会员（会员充值仍由运营方手动完成）
- 不支持随机接码（必须使用预设号码库）
- 不提供 C 端账号注册体系
- 不支持多个 d1jiema.com 账号并联
- 不实现自动退款检测（退款触发复用仍由运营方手动操作）

---

## 5. Proposed Design

### 5.1 整体架构图

```
管理员
  │
  ├─ 导入手机号 ──→ [PhoneNumber 库]
  │                      │ 自动触发
  │                      ↓
  │              [CardKey 生成] + [OneTimeLink 生成]
  │                      │
  │              运营方手动在 d1jiema 充值会员
  │                      │
  └─ 将卡密/链接 ──→ 消费者
                          │
                          ↓ 访问一次性链接
                   [SmsPortal 公开页面]
                          │
                          ↓ 后端代理调用
                   [d1jiema.com API]
                    getPhone(指定号码)
                    轮询 getMsg(最多120s)
                    release(号码)
                          │
                          ↓
                   返回验证码给消费者
                   标记链接为「已使用」
```

### 5.2 状态机

**手机号状态**
```
imported ──[生成卡密]──→ card_generated ──[卖出卡密]──→ in_use
                                                            │
                              ↑ 复用                        ├─[接码成功]──→ consumed
                              │                             │
                         [revoke卡密]                       └─[退款复用]──→ revokable
```

**卡密状态**
```
active ──[卖出]──→ sold ──[接码成功]──→ consumed
   └──[管理员撤销]──→ revoked
```

**一次性链接状态**
```
pending ──[接码成功]──→ used
    ├──[超时过期]──→ expired
    └──[卡密撤销]──→ revoked
```

### 5.3 d1jiema API 调用时序

```
Consumer                Backend               d1jiema API
   │                       │                       │
   │── GET /sms/{token} ──→│                       │
   │                       │ 校验token有效          │
   │                       │── getPhone(phone) ───→│
   │                       │←── 手机号确认 ─────────│
   │                       │                       │
   │                       │ ←──── 轮询(3s间隔) ────│
   │                       │── getMsg(phone,kw) ──→│
   │                       │←── [尚未收到] / 短信 ──│
   │                       │ (最多重试40次 = 120s)  │
   │                       │── release(phone) ────→│
   │                       │                       │
   │←── 验证码 / 超时错误 ──│                       │
   │                       │ 标记 link.status=used  │
```

### 5.4 关键设计决策

**决策1：接码由后端代理，而非前端直调 d1jiema**
- 理由：保护 d1jiema Token 不暴露给消费者；统一控制轮询逻辑；记录完整日志

**决策2：Token 使用 UUID v4，不含可推导信息**
- 理由：防止遍历攻击；Token 本身即权限凭证

**决策3：轮询超时设为 120 秒**
- 理由：短信到达有延迟；d1jiema 文档未说明典型到达时间；120s 是用户体验的合理上限

**决策4：链接追加 IP 绑定（可选配置）**
- 理由：防止 Token 泄露后被他人抢先使用；但国内 NAT 网络下 IP 可能变化，默认不强制绑定

---

## 6. Alternatives Considered

### 方案A：复用现有 `cards` 表

- 优点：改动量小
- 缺点：现有 cards 表无手机号字段、无 d1jiema 集成逻辑；混用导致表语义混乱；后续维护困难
- **结论：否决**

### 方案B：前端直接调用 d1jiema API

- 优点：后端不需要代理逻辑
- 缺点：d1jiema Token 暴露在前端，任何人可用 Token 调用所有号码；无法做访问控制
- **结论：否决**

### 方案C：SSE/WebSocket 推送接码结果

- 优点：实时推送，用户无需等待
- 缺点：增加连接管理复杂度；d1jiema 接口本身是轮询拉取，无推送能力
- **结论：可后续优化，初版用轮询即可**

### 方案D：消费者端轮询（前端每隔3s调用一次接口）

- 优点：实现最简单；后端接口幂等
- 缺点：多次请求增加并发压力；需要前端处理「接码中」状态
- **结论：与方案C一样作为备选，初版采用后端阻塞轮询返回**

---

## 7. Data Model Changes

### 新增表

```sql
-- 手机号库
CREATE TABLE phone_numbers (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    phone           VARCHAR(20) NOT NULL UNIQUE COMMENT '手机号',
    keyword         VARCHAR(100) NOT NULL COMMENT 'd1jiema关键词（短信黑括号内的名称）',
    status          ENUM('available','card_generated','in_use','consumed','blacklisted') 
                    NOT NULL DEFAULT 'available',
    total_cards     INT NOT NULL DEFAULT 0 COMMENT '累计生成卡密次数（用于统计复用）',
    current_card_id BIGINT NULL COMMENT '当前关联的卡密ID',
    notes           VARCHAR(255) NULL COMMENT '备注（如：适用服务名称）',
    imported_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_used_at    DATETIME NULL,
    INDEX idx_status (status),
    INDEX idx_phone (phone)
) COMMENT='手机号码库';

-- 手机号专属卡密
CREATE TABLE phone_cards (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    card_key        VARCHAR(64) NOT NULL UNIQUE COMMENT '卡密（随机字符串，展示给消费者）',
    phone_number_id BIGINT NOT NULL COMMENT '绑定的手机号ID',
    membership_days INT NOT NULL DEFAULT 0 COMMENT '对应会员天数（仅记录，不影响系统逻辑）',
    status          ENUM('active','sold','consumed','revoked') NOT NULL DEFAULT 'active',
    created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    sold_at         DATETIME NULL,
    consumed_at     DATETIME NULL,
    revoked_at      DATETIME NULL,
    notes           VARCHAR(255) NULL COMMENT '备注（如：消费者标识）',
    INDEX idx_phone_number_id (phone_number_id),
    INDEX idx_card_key (card_key),
    INDEX idx_status (status),
    FOREIGN KEY (phone_number_id) REFERENCES phone_numbers(id)
) COMMENT='手机号绑定卡密';

-- 一次性接码链接
CREATE TABLE sms_links (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    card_id         BIGINT NOT NULL COMMENT '关联的手机卡密ID',
    link_token      VARCHAR(64) NOT NULL UNIQUE COMMENT 'URL Token（UUID v4）',
    status          ENUM('pending','used','expired','revoked') NOT NULL DEFAULT 'pending',
    bound_ip        VARCHAR(45) NULL COMMENT '首次访问绑定的IP（可选）',
    used_at         DATETIME NULL,
    used_ip         VARCHAR(45) NULL,
    expires_at      DATETIME NOT NULL COMMENT '链接过期时间（默认创建后72小时）',
    created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_card_id (card_id),
    INDEX idx_token (link_token),
    INDEX idx_status (status),
    FOREIGN KEY (card_id) REFERENCES phone_cards(id)
) COMMENT='一次性接码链接';

-- 接码记录
CREATE TABLE sms_logs (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    link_id         BIGINT NOT NULL,
    card_id         BIGINT NOT NULL,
    phone_number_id BIGINT NOT NULL,
    sms_content     TEXT NULL COMMENT '完整短信内容',
    ip_address      VARCHAR(45) NULL,
    result          ENUM('success','timeout','error') NOT NULL,
    error_msg       VARCHAR(255) NULL,
    received_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_link_id (link_id),
    INDEX idx_phone_number_id (phone_number_id),
    INDEX idx_received_at (received_at)
) COMMENT='接码日志';
```

### 现有表变更

无需修改现有表。

---

## 8. API Changes

### 管理员接口（需 JWT 认证）

```
# 手机号管理
POST   /api/admin/phones/import          批量导入手机号（CSV 或 JSON 数组）
GET    /api/admin/phones                 查询手机号列表（分页+状态筛选）
DELETE /api/admin/phones/{id}            删除手机号（仅 available 状态可删）
POST   /api/admin/phones/{id}/blacklist  拉黑（同步调用 d1jiema block 接口）

# 卡密管理
POST   /api/admin/phone-cards/generate        为指定手机号生成卡密（单个）
POST   /api/admin/phone-cards/batch-generate  为所有 available 号码批量生成
GET    /api/admin/phone-cards                 卡密列表（分页+状态筛选）
POST   /api/admin/phone-cards/{id}/revoke     撤销卡密（退款场景，可触发重新生成）
GET    /api/admin/phone-cards/{id}/link       获取该卡密对应的完整链接（供管理员复制发给消费者）

# 统计
GET    /api/admin/phone-stats                 汇总统计数据
```

**统计接口返回示例**：
```json
{
  "totalPhones": 200,
  "unusedPhones": 45,
  "inUsePhones": 80,
  "consumedPhones": 70,
  "blacklistedPhones": 5,
  "reuseCount": 38,
  "totalSmsReceived": 150,
  "pendingLinks": 80,
  "expiredLinks": 12
}
```

### 公开接口（无需认证）

```
GET  /sms/{token}           接码页面（HTML，返回前端接码界面）
POST /sms/{token}/receive   触发接码（后端调 d1jiema，SSE 或阻塞返回）
```

**POST /sms/{token}/receive 返回示例**：
```json
// 成功
{ "success": true, "smsContent": "【优酷】您的验证码是 8823，5分钟内有效。" }

// 超时
{ "success": false, "error": "timeout", "message": "120秒内未收到短信，请稍后重试或联系客服" }

// 链接已使用
{ "success": false, "error": "used", "message": "该链接已使用" }
```

---

## 9. Migration Plan

本功能为全新模块，无历史数据迁移需求。

**上线步骤**：

1. 执行新增 SQL（4 张表）
2. 部署后端新模块（不影响现有接口）
3. 部署前端新页面（手机号管理、卡密管理、统计页）
4. 管理员配置 d1jiema Token（写入 `settings` 表，key: `d1jiema_token`）
5. 管理员导入第一批手机号，验证全流程
6. 前端接码页面通过现有 Nginx 配置自动路由（`/sms/*` 加入 Nginx `try_files` 规则）

---

## 10. Risks and Trade-offs

| 风险 | 概率 | 影响 | 缓解措施 |
|---|---|---|---|
| d1jiema 接口不稳定 | 中 | 高 | 接码失败返回友好提示；记录错误日志；支持手动重试 |
| d1jiema Token 失效 | 低 | 高 | 系统检测 ERROR 响应自动告警；Token 管理页支持一键更新 |
| 号码被短信平台屏蔽 | 中 | 中 | 支持拉黑操作 + 日志跟踪；建议管理员配置正确 keyword |
| 一次性 Token 被爬取遍历 | 低 | 中 | UUID v4 空间极大；可加访问频率限制（同 IP 每分钟最多3次） |
| 轮询阻塞线程资源 | 低 | 中 | 使用异步线程池处理接码请求；设置最大并发数 |
| 消费者截屏后分享链接 | 高 | 低 | 链接已使用后状态明确；不影响已消耗资源 |

---

## 11. Testing Strategy

### 单元测试

- `D1JiemaApiService`：Mock HTTP 客户端，覆盖成功/尚未收到/ERROR 三种响应
- `SmsPortalService`：Token 校验、状态流转、超时逻辑

### 集成测试

- 导入手机号 → 生成卡密 → 生成链接 → 触发接码 → 验证状态流转
- 撤销卡密 → 链接同步置 revoked → 重新生成卡密 + 链接

### 手动验收测试

- 使用真实 d1jiema Token + 真实号码完成一次完整接码流程
- 验证链接二次访问被拒
- 验证链接过期后被拒

---

## 12. Rollout Plan

| 阶段 | 内容 | 预估工时 |
|---|---|---|
| P0 | 数据库建表 + d1jiema API 封装 + 基础 CRUD | 2 天 |
| P1 | 手机号导入、卡密生成、链接生成 | 2 天 |
| P2 | 公开接码页面（含轮询/超时逻辑） | 2 天 |
| P3 | 管理员统计面板 + 复用流程 | 1 天 |
| P4 | 联调测试 + 边界 case 修复 | 1 天 |

---

## 13. Open Questions

1. **keyword 是否统一还是每个号码独立配置？**
   服务名称可能不同（优酷/爱奇艺/腾讯视频），建议每个号码独立配置 keyword。

2. **链接有效期多长合适？**
   建议 72 小时（3天），平衡消费者使用便利性和安全性。运营方可在设置中调整。

3. **接码超时后是否允许重试？**
   方案A：不允许，超时即视为消耗（避免滥用）；
   方案B：允许有限次数（如3次）重试。
   建议方案A，更符合「一次性」的设计语义，超时原因告知消费者联系客服。

4. **接码页面是否需要人机验证（Captcha）？**
   建议加入简单的图形验证码，防止批量机器触发接码。

5. **消费者退款后，旧链接是否需要通知消费者失效？**
   系统无法主动通知，建议运营方在退款时告知消费者链接已作废。

6. **d1jiema 的 getPhone 指定号码时，如果号码已被其他账号占用怎么处理？**
   这是 d1jiema 平台的号码资源管理问题。运营方使用专用账号，理论上不会冲突，
   但需要在错误处理中覆盖此 case（返回 ERROR 时延迟重试一次）。

---

## 反对自己方案的理由

### 1. 「一次性链接」的核心假设存在问题

方案假设「接码成功 = 链接失效」。但 d1jiema 的 `getMsg` 是被动收取，**接码成功与否取决于短信是否到达**。如果短信 120 秒内未到，链接超时后按「expired」处理。消费者可能在链接过期前多次刷新页面，引发多次 `getPhone` 调用，**造成号码频繁「占用-释放」**，可能触发 d1jiema 的异常保护。

**更稳健的做法**：一个链接访问后立即锁定（`getPhone` 成功即锁），无论是否收到短信，不允许重试。但这对用户体验更差。两者都有代价。

### 2. 轮询阻塞对 Spring Boot 线程池压力被低估

每次接码请求阻塞 120 秒，并发 10 个消费者同时接码就会占满 10 个线程。虽然可以用异步线程池缓解，但 Spring Boot 默认线程池大小有限，**高并发下系统可能整体响应迟缓**。方案文档中的「设置最大并发数」描述过于模糊，需要具体的背压设计。

### 3. 与现有 xxgkami-pro 卡密体系完全独立，是否是「过度设计」

本功能新增了 4 张独立表（`phone_numbers`、`phone_cards`、`sms_links`、`sms_logs`）。但现有系统已有 `cards`、`orders`、`api_keys` 等表，业务含义有一定重叠。完全隔离虽然避免了耦合，但也意味着**统计视图、权限体系、运维工具都需要为新模块单独建设**，增加了维护成本。若后续业务合并（如同一个订单购买通用卡密+手机号卡密），将面临数据孤岛问题。

### 4. keyword 配置依赖运营方专业知识

d1jiema 的 `keyWord` 必须精确匹配短信黑括号内的内容，错误的 keyword 导致接码失败。但方案把这个职责完全交给运营方在导入时填写，缺少**自动化验证和修正机制**。一旦 keyword 填错，消费者接码超时，运营方才能发现，**故障定位链路很长**。

### 5. 没有解决「运营方预充值」环节的效率问题

方案的 Non-goals 第一条明确排除了「自动在 d1jiema 充值会员」。但这正是整个流程中**最高频、最容易出错的环节**——运营方需要逐个手动充值。随着号码量增大，这一瓶颈会直接限制业务规模。方案现在选择回避这个问题是合理的（降低初版复杂度），但**中期必然需要面对**，且到时改造成本会比在初版设计时一并考虑要高。
