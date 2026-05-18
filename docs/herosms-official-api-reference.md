# HeroSMS 官方 API 参考

本文档整理自用户提供的 HeroSMS 官方 API 页面内容：

- 文档入口：`https://hero-sms.com/cn/api`
- SMS-Activate 兼容锚点示例：`https://hero-sms.com/cn/api#tag/sms-activate/GET?action=getHistory`
- OpenAPI：OAS 3.1.0，v1.0
- API 说明：API protocol for working with HEROSMS

以后涉及 HeroSMS 参数、字段、单位、错误码、返回结构、租号、续租、重发、状态轮询、历史记录、active-list fallback 等协议问题时，优先查本文件。若本文件与线上实际脱敏原始返回不一致，以 HeroSMS 官方文档或线上实际返回为准，并同步更新本文件和相关测试。

## 总体规则

- HeroSMS 提供新版 REST API 和 SMS-Activate 兼容 API。
- REST API server：`https://hero-sms.com/api/v1`
- SMS-Activate 兼容接口入口主要为：`https://hero-sms.com/stubs/handler_api.php`
- SMS-Activate 兼容接口使用 `action` 查询参数区分方法。
- 用户提供文档明确：HeroSMS 与以前的 SMS-Activate 合作伙伴兼容。使用包含 SMS-Activate 的接码软件时，可选择 SMS-Activate 服务，并把主机替换为 `https://hero-sms.com`。
- 文档页 URL 中的 `#tag/...` 是前端文档锚点，不会被浏览器作为 HTTP 请求发给服务器；真实接口仍应按文档中的 Request Example 调用。
- 认证：
  - REST API 使用请求头：`Authorization: YOUR_SECRET_TOKEN`
  - SMS-Activate 兼容 API 使用查询参数：`api_key=YOUR_SECRET_TOKEN`
- 不要根据 SMS-Activate 或其他同源平台文档猜 HeroSMS 参数；没有写在本文档或线上实际返回中的字段，不要擅自引入。

## REST API：Emails

HeroSMS 电子邮件激活。

### 获取有效购物清单

- Method：`GET`
- Path：`/emails`
- Auth：`Authorization: YOUR_SECRET_TOKEN`
- Query：
  - `search`：string，搜索栏
  - `size`：integer，页面大小
  - `page`：integer，页号
  - `sort`：object，`id` 可为 `asc`、`desc`
  - `status`：object，`id` 为状态数组，枚举 `3/4/5/6`
  - `from`：string，ISO 8601 起始时间，格式 `YYYY-MM-DDTHH:MM:SSZ`
  - `to`：string，ISO 8601 截止时间，格式 `YYYY-MM-DDTHH:MM:SSZ`
- 示例：

```bash
curl https://hero-sms.com/api/v1/emails \
  --header 'Authorization: YOUR_SECRET_TOKEN'
```

- 200 示例：

```json
{
  "data": [
    {
      "id": 1,
      "site": "string",
      "email": "string",
      "status": "WAIT",
      "value": "string",
      "cost": 1,
      "currency": null,
      "date": null,
      "message": "string"
    }
  ]
}
```

### 购买通过邮箱的激活

- Method：`POST`
- Path：`/emails`
- Auth：`Authorization: YOUR_SECRET_TOKEN`
- Body：
  - `site`：string，required，购买的激活适用于哪个网站
  - `domain`：string，required，邮箱域名
- 示例：

```bash
curl https://hero-sms.com/api/v1/emails \
  --request POST \
  --header 'Content-Type: application/json' \
  --header 'Authorization: YOUR_SECRET_TOKEN' \
  --data '{
  "site": "telegram.com",
  "domain": "gmail.com"
}'
```

### 批量购买通过邮箱方式激活

- Method：`POST`
- Path：`/emails/batch`
- Auth：`Authorization: YOUR_SECRET_TOKEN`
- Body：
  - `site`：string，required
  - `domain`：string，required
  - `count`：integer，required，`1..10`
  - `service`：string，服务代码，长度 `2..4`
- 示例：

```bash
curl https://hero-sms.com/api/v1/emails/batch \
  --request POST \
  --header 'Content-Type: application/json' \
  --header 'Authorization: YOUR_SECRET_TOKEN' \
  --data '{
  "site": "telegram.com",
  "domain": "gmail.com",
  "count": 5,
  "service": "tg"
}'
```

### 检查通过邮箱激活的状态

- Method：`GET`
- Path：`/emails/{emailId}`
- Path 参数：
  - `emailId`：integer，required

### 取消购买通过邮箱的激活

- Method：`DELETE`
- Path：`/emails/{emailId}`
- 成功响应：`204 No Body`

### 重新购买通过邮箱的激活

- Method：`POST`
- Path：`/emails/{emailId}/reorder`

### 获取可用域名列表

- Method：`GET`
- Path：`/emails/domains`
- Query：
  - `site`：string，购买的激活适用于哪个网站
- 200 示例：

```json
{
  "data": [
    {
      "name": "string",
      "cost": 1,
      "count": 1
    }
  ]
}
```

## REST API：Activations

### 激活优惠

- Method：`GET`
- Path：`/activations/offers`
- Auth：`Authorization: YOUR_SECRET_TOKEN`
- 说明：服务按随机顺序提供，国家按受欢迎程度排序。
- Query：
  - `services`：string，服务代码
  - `countries`：string，国家/地区 ID
- 返回结构：`data` 下按服务代码、国家 ID 分组，含 `prices`、`counts`、`map`。
- 示例：

```bash
curl https://hero-sms.com/api/v1/activations/offers \
  --header 'Authorization: YOUR_SECRET_TOKEN'
```

## SMS-Activate 兼容 API

基础入口：

```text
https://hero-sms.com/stubs/handler_api.php
```

所有接口通过 `action` 参数选择方法，并使用 `api_key` 认证。

### 请求账户余额

- Method：`GET`
- Action：`getBalance`
- 示例：

```bash
curl 'https://hero-sms.com/stubs/handler_api.php?action=getBalance&api_key=YOUR_SECRET_TOKEN'
```

- 200 示例：

```text
ACCESS_BALANCE:100.5
```

### 索取号码

- Method：`GET`
- Action：`getNumber`
- Query：
  - `service`：string，required，服务编号
  - `country`：number，required，国家 ID
  - `operator`：string，运营商列表，逗号分隔，不带空格
  - `maxPrice`：number，最高价格
  - `fixedPrice`：string，严格按 `maxPrice` 购买，需与 `maxPrice` 一起使用
  - `ref`：string，转介人标识符
  - `phoneException`：string，排除前缀，最多 20 个前缀
- 示例：

```bash
curl 'https://hero-sms.com/stubs/handler_api.php?action=getNumber&service=tg&country=2&api_key=YOUR_SECRET_TOKEN'
```

- 200 示例：

```text
ACCESS_NUMBER:123456789:7*********0
```

### 请求编号 V2

- Method：`GET`
- Action：`getNumberV2`
- Query：同 `getNumber`
- 200 示例：

```json
{
  "activationId": "635468024",
  "phoneNumber": "79584******",
  "activationCost": 12.5,
  "currency": 840,
  "countryCode": 6,
  "countryPhoneCode": 62,
  "canGetAnotherSms": true,
  "activationTime": "2026-02-18T16:11:33+00:00",
  "activationEndTime": "2026-02-18T18:11:23+00:00",
  "activationOperator": "any"
}
```

### 更改激活状态

- Method：`GET`
- Action：`setStatus`
- Query：
  - `id`：integer，required，激活 ID
  - `status`：required，激活状态
- 状态值：
  - `3`：请求重新发送短信
  - `6`：完成激活，收到并确认代码
  - `8`：取消激活，返还资金
- 示例：

```bash
curl 'https://hero-sms.com/stubs/handler_api.php?action=setStatus&id=123456789&status=1&api_key=YOUR_SECRET_TOKEN'
```

### 获取激活状态

- Method：`GET`
- Action：`getStatus`
- Query：
  - `id`：integer，required，激活 ID
- 说明：以文本形式返回当前激活状态，如 `STATUS_WAIT_CODE`、`STATUS_OK` 等，存在验证码时会带验证码。
- 示例：

```bash
curl 'https://hero-sms.com/stubs/handler_api.php?action=getStatus&id=123456789&api_key=YOUR_SECRET_TOKEN'
```

### 获取 V2 激活状态

- Method：`GET`
- Action：`getStatusV2`
- Query：
  - `id`：integer，required，激活 ID
- 200 示例：

```json
{
  "verificationType": 2,
  "sms": {
    "dateTime": "0000-00-00 00:00:00",
    "code": "code",
    "text": "sms text"
  },
  "call": {
    "from": "phone",
    "text": "voice text",
    "code": "12345",
    "dateTime": "0000-00-00 00:00:00",
    "url": "voice file url",
    "parsingCount": 1
  }
}
```

### 获取活动激活列表

- Method：`GET`
- Action：`getActiveActivations`
- Query：
  - `start`：integer，偏移量，默认 `0`
  - `limit`：integer，记录限制，最多 `100`
- 示例：

```bash
curl 'https://hero-sms.com/stubs/handler_api.php?action=getActiveActivations&api_key=YOUR_SECRET_TOKEN'
```

- 200 示例：

```json
{
  "status": "success",
  "data": [
    {
      "activationId": "635468021",
      "serviceCode": "vk",
      "phoneNumber": "79********1",
      "activationCost": 12.5,
      "activationStatus": "4",
      "smsCode": "12345",
      "smsText": "Your code is 12345",
      "activationTime": "2022-06-01 16:59:16",
      "discount": "0.00",
      "repeated": "0",
      "countryCode": "2",
      "countryName": "Kazakhstan",
      "canGetAnotherSms": "1",
      "currency": 840
    }
  ]
}
```

### 获取激活历史记录

- Method：`GET`
- Action：`getHistory`
- Query：
  - `start`：integer，周期开始，Unix 时间戳
  - `end`：integer，周期结束，Unix 时间戳
  - `offset`：integer，偏移量，默认 `0`
  - `size`：integer，记录限制，最多 `100`
- 示例：

```bash
curl 'https://hero-sms.com/stubs/handler_api.php?action=getHistory&api_key=YOUR_SECRET_TOKEN'
```

- 200 示例：

```json
[
  {
    "id": "635468024",
    "date": "0000-00-00 00:00:00",
    "phone": "7*********0",
    "sms": "Your code is ****",
    "cost": 0,
    "status": "4",
    "currency": 840
  }
]
```

- 已用假 key 做过动作存在性探测：
  - `action=getHistory&api_key=__INVALID_KEY__` 返回 `401 BAD_KEY`
  - 不存在的 action 返回 `404 BAD_ACTION`
  - 因此 `getHistory` 是 HeroSMS 后端识别的 action；真实成功返回结构仍以有效 key 的线上脱敏原始返回为准。

### 请求重新激活号码

- Method：`POST`
- Action：`reactivate`
- Query：
  - `id`：integer，required，激活 ID
- 示例：

```bash
curl 'https://hero-sms.com/stubs/handler_api.php?action=reactivate&id=123456789&api_key=YOUR_SECRET_TOKEN' \
  --request POST
```

### 请求号码重新激活费用

- Method：`GET`
- Action：`reactivationPrice`
- Query：
  - `id`：integer，required，激活 ID
- 200 示例：

```json
{
  "data": {
    "price": 1.4522,
    "currency": 840
  }
}
```

### 延长号码

- Method：`POST`
- Action：`prolong`
- 说明：延长电话号码会话时间，仅适用于租赁类型的激活。
- Query：
  - `id`：integer，required，激活 ID
  - `duration`：number，required，租赁时间，单位小时
- 示例：

```bash
curl 'https://hero-sms.com/stubs/handler_api.php?action=prolong&id=123456789&duration=2&api_key=YOUR_SECRET_TOKEN' \
  --request POST
```

### 获取号码延长费用

- Method：`GET`
- Action：`prolongPrice`
- Query：
  - `id`：integer，required，激活 ID
- 200 示例：

```json
{
  "data": {
    "additionalProperty": 0.2134
  }
}
```

### 获取号码延长历史

- Method：`GET`
- Action：`prolongHistory`
- Query：
  - `id`：integer，required，激活 ID
- 200 示例：

```json
{
  "data": [
    {
      "userPrice": 0.4621,
      "hours": 2,
      "createDate": "2026-02-19T10:37:46+00:00",
      "payerType": "client"
    }
  ]
}
```

### 请求国家列表

- Method：`GET`
- Action：`getCountries`
- 示例：

```bash
curl 'https://hero-sms.com/stubs/handler_api.php?action=getCountries&api_key=YOUR_SECRET_TOKEN'
```

- 200 示例：

```json
[
  {
    "id": 2,
    "rus": "Казахстан",
    "eng": "Kazakhstan",
    "chn": "哈萨克斯坦",
    "visible": 1,
    "retry": 1
  }
]
```

### 索取服务清单

- Method：`GET`
- Action：`getServicesList`
- Query：
  - `country`：number，国家 ID
  - `lang`：string，语言 ID，枚举 `cn/de/en/es/fr/pt/ru`
- 200 示例：

```json
{
  "status": "success",
  "services": [
    {
      "code": "aoo",
      "name": "Pegasus Airlines"
    }
  ]
}
```

### 请求可用的操作员

- Method：`GET`
- Action：`getOperators`
- Query：
  - `country`：number，国家 ID
- 200 示例：

```json
{
  "status": "success",
  "countryOperators": {
    "175": [
      "optus",
      "vodafone",
      "telstra",
      "lebara"
    ]
  }
}
```

### 获取当前价格

- Method：`GET`
- Action：`getPrices`
- Query：
  - `service`：string，服务编号
  - `country`：number，国家 ID
- 200 示例：

```json
[
  {
    "baa": {
      "cost": 0.08,
      "count": 25370,
      "physicalCount": 14528
    }
  }
]
```

### 按服务获取排名靠前的国家/地区

- Method：`GET`
- Action：`getTopCountriesByService`
- 状态：文档标记 deprecated，请使用 REST `GET /activations/offers`
- Query：
  - `service`：string
  - `freePrice`：boolean

### 根据用户排名获取按服务排名靠前的国家/地区

- Method：`GET`
- Action：`getTopCountriesByServiceRank`
- 状态：文档标记 deprecated，请使用 REST `GET /activations/offers`
- Query：
  - `service`：string
  - `freePrice`：boolean

### 获取按服务分类的最新租赁价格和数量

- Method：`GET`
- Action：`serviceCountRent`
- 说明：返回所选服务租赁的可用号码价格和数量。
- Query：
  - `service`：string，required，服务编号
  - `country`：number，国家 ID
  - `operator`：string，运营商列表，逗号分隔，不带空格
  - `currency`：number，显示货币，枚举 `643/840/978/156`
- 示例：

```bash
curl 'https://hero-sms.com/stubs/handler_api.php?action=serviceCountRent&service=tg&api_key=YOUR_SECRET_TOKEN'
```

- 200 示例：

```json
{
  "6": {
    "2": {
      "price": 0.18,
      "count": 25370
    },
    "12": {
      "price": 0.4568,
      "count": 400
    },
    "48": {
      "price": 0.8575,
      "count": 4523
    }
  }
}
```

### 获取各国当前的租赁价格和数量

- Method：`GET`
- Action：`getRentServicesAndCountries`
- 说明：返回退款价格、各服务可用号码数量和运营商列表。
- Query：
  - `country`：number，required，国家 ID
  - `duration`：number，required，租赁时间，单位小时
- 文档示例 URL 写法：

```bash
curl 'https://hero-sms.com/api/v1?action=getRentServicesAndCountries&country=2&duration=2'
```

- 200 示例：

```json
{
  "operators": {
    "1": "tmobile",
    "2": "three"
  },
  "services": {
    "abc": {
      "quantity": 2,
      "price": 0.6,
      "retail_price": 0.6
    },
    "tg": {
      "quantity": 2,
      "price": 1.2,
      "retail_price": 1.2
    }
  }
}
```

### 请求租赁号码

- Method：`GET`
- Action：`getRentNumber`
- 说明：请求指定服务和国家的电话号码，期限为指定时间。
- Query：
  - `service`：string，required，服务编号
  - `country`：number，required，国家 ID
  - `duration`：number，required，租赁时间，单位小时
  - `operator`：string，运营商列表，逗号分隔，不带空格
  - `currency`：number，显示货币，枚举 `643/840/978/156`
  - `ref`：string，转介人标识符
- 示例：

```bash
curl 'https://hero-sms.com/stubs/handler_api.php?action=getRentNumber&service=tg&country=2&duration=2&api_key=YOUR_SECRET_TOKEN'
```

- 200 示例：

```json
{
  "activationId": "123456",
  "phoneNumber": "79991234567",
  "activationCost": 15.5,
  "currency": 840,
  "countryCode": 2,
  "countryPhoneCode": 62,
  "canGetAnotherSms": true,
  "activationTime": "2026-02-19T10:37:46+00:00",
  "activationEndTime": "2026-02-19T10:37:46+00:00",
  "activationOperator": "tele2"
}
```

当前项目已确认规则：

- 使用字段 `duration`，不要使用 `rent_time`。
- `duration` 单位是小时，例如 `168`、`144`、`120`。
- `operator` 是可选字段。没有用户明确选择真实运营商时，不要合成传 `operator=any`；按官方示例省略该字段，让 HeroSMS 自行选择。
- `NO_NUMBERS` 可按库存中的可用租期降级重试。
- `BAD_DURATION` 不做猜测降级，应按配置或协议错误处理。

### 获取指定激活的所有短信

- Method：`GET`
- Action：`getAllSms`
- Query：
  - `id`：integer，required，激活 ID
  - `size`：integer，页面大小
  - `page`：integer，页号
- 200 示例：

```json
{
  "data": [],
  "meta": {
    "total": 42,
    "service": "full"
  }
}
```

### 完成激活工作

- Method：`GET`
- Action：`finishActivation`
- Query：
  - `id`：integer，required，激活 ID
- 成功响应：`204 No Body`

### 取消激活购买

- Method：`GET`
- Action：`cancelActivation`
- Query：
  - `id`：integer，required，激活 ID
- 成功响应：`204 No Body`

## Webhooks

HeroSMS 支持实时事件通知。购买号码后，可以通过 Webhook 接收传入短信，减少重复轮询。

- Method：`POST`
- Content-Type：`application/json`
- Webhook URL：在账户个人信息中指定，最多 3 个。
- 每个 Webhook URL 独立调用。
- 响应超时：3 秒。
- 如果没有响应 HTTP 200，HeroSMS 认为调用失败。
- 重试次数：至少 7 次。
- 重试间隔：20 至 30 秒。
- 总尝试持续时间：至少 3 分钟。
- 强烈建议即使短信已经处理完毕，也返回 HTTP 200。
- 文档给出的 Webhook 源 IP 白名单：
  - `84.32.223.53`
  - `185.138.88.87`

## 常见错误响应

文档中出现的错误状态和含义：

- `400`：请求参数无效，或部分租赁延长接口表示访问被拒绝
- `401`：无效 API 密钥，常见 body：`{"title":"BAD_KEY","details":"Unauthorized"}`
- `402`：资金不足
- `403`：访问被拒绝
- `404`：方法未找到、未找到激活、没有可售号码等，具体以 `title/details` 或接口语义为准
- `409`：无法取消、无法完成、激活未激活等状态冲突
- `422`：请求参数无效
- `429`：请求过多
- `500`：内部服务错误

已确认的动作探测：

- `action=getHistory&api_key=__INVALID_KEY__` 返回 `401 BAD_KEY`
- `action=__NO_SUCH_ACTION__&api_key=__INVALID_KEY__` 返回 `404 BAD_ACTION`

## 维护要求

1. 修改 HeroSMS 协议相关代码前，先查本文档。
2. 如果本文档没有覆盖，先查看本项目事件日志和 provider 原始返回。
3. 如果仍不确定，要求用户补充 HeroSMS 官方文档截图、链接或请求示例。
4. 修改协议行为前，先写或更新测试，明确断言实际请求参数。
5. 新增从线上实际返回确认的字段或错误码后，同步更新本文档。
