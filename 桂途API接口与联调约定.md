# 桂途 GuilinGo API 接口与联调约定

本文是前后端共同实现的接口合同。后端所有 `/api/v1` 接口都按这里的路径、字段、枚举和响应信封返回；前端只按这里的结构请求、渲染和保存。产品范围见[项目规划](./面向桂林文旅旅行规划与文化探索的智能体规划文档.md)，分工和验收背景见[对接与开发规范](./桂途前后端对接与开发规范.md)。

本文把规范中的接口落成可直接联调的请求和响应，并补全规范未展开的天气状况、路线坐标和浏览器保存记录。v1 实现以本文为准。要改字段时，同时改本文、共享 Schema 和联调样例，再通知对方。

约定版本：`v1`。本地保存记录的 `schemaVersion` 为 `1`。

## 1. 双方各自负责什么

| 侧 | 按本文做的事 |
| --- | --- |
| 后端 | 校验请求，返回统一信封。计算时间、路线、费用、预算、诊断和提案差异。不保存用户行程。 |
| 前端 | 用相对路径调用接口。渲染 `data`，展示 `warnings` 和 `issues`。把当前 `TripResult` 存进浏览器。确认提案前不改正式行程。 |

页面不自行加总预算，不自行生成提案差异，不把模型原文解析成地图或费用。这些都读服务端结果。

后端是独立的 Spring Boot 服务，默认地址 `http://localhost:8080`。路径仍是 `/api/v1`，例如 `http://localhost:8080/api/v1/places`。前端本地开发时向这个地址发请求。地图 Web 服务 Key、安全凭据和模型 Key 只在服务端，前端只配置高德浏览器 Key。

## 2. 统一格式

这些规则适用于每一个接口。

- 前缀 `/api/v1`。编码 UTF-8。`Content-Type` 为 `application/json; charset=utf-8`。
- 字段名 `camelCase`。业务状态值 `snake_case`。错误码和诊断码 `UPPER_SNAKE_CASE`。
- 请求里的可选字段直接省略，不要传 `null` 占位。例外见各接口说明，例如 `beforeItemId: null` 表示追加到当天末尾。
- 响应里的未知业务值显式返回 `null`。集合为空返回 `[]`，不要省略字段。
- 日期 `YYYY-MM-DD`。时间戳为带 `+08:00` 的 ISO 8601。展示和按天划分使用 `Asia/Shanghai`。`startDate`、`endDate` 都包含当天。
- 时长是整数分钟，距离是整数米，金额是整数分，币种 CNY。费用 `0` 表示已知免费。交通耗时 `0` 表示同址或已确认不需要交通。
- 坐标统一 GCJ-02，对象为 `{ "lng": number, "lat": number }`。路线 `path` 使用同一坐标系，按行进顺序排列。
- 成功和失败都返回 JSON 对象，不允许某个接口直接返回数组或纯文本。

### 2.1 成功信封

HTTP 状态码为 `200`。

```json
{
  "requestId": "req_demo_01",
  "data": {},
  "warnings": []
}
```

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `requestId` | string | 服务端生成，形如 `req_` 加标识。失败提示和排错都显示它。 |
| `data` | object | 各接口自己的业务体，见第 4 节。 |
| `warnings` | `Issue[]` | 请求级降级。没有降级时为 `[]`。 |

模拟模式下，每条成功响应的 `warnings` 都包含一条 `DEMO_DATA`。前端只要看到它，就在工作台持续显示「演示数据」。真实模式不返回这条警告。

```json
{
  "code": "DEMO_DATA",
  "message": "当前为演示数据",
  "severity": "warning",
  "itemIds": []
}
```

### 2.2 失败信封

失败时没有 `data` 和 `warnings`。

```json
{
  "requestId": "req_demo_01",
  "error": {
    "code": "INVALID_REQUEST",
    "message": "请求字段不完整",
    "retryable": false,
    "details": {
      "fields": [
        { "path": "constraints.partySize", "message": "人数需要是正整数" }
      ]
    }
  }
}
```

| HTTP | `error.code` | `retryable` | `details` | 前端 |
| --- | --- | --- | --- | --- |
| 400 | `INVALID_REQUEST` | false | `{ "fields": [{ "path", "message" }] }` | 标出字段，保留用户输入 |
| 404 | `PLACE_NOT_FOUND` | false | `{ "placeId": string }` | 提示地点不可用，回到列表 |
| 404 | `CULTURE_ENTRY_NOT_FOUND` | false | `{ "entryId": string }` | 提示条目不可用，回到列表 |
| 404 | `TRIP_NOT_FOUND` | false | `{ "tripId": string }` | 提示这份保存的行程不存在 |
| 401 | `INVALID_CREDENTIALS` | false | 无 | 提示用户名或密码不正确，保留输入 |
| 401 | `UNAUTHORIZED` | false | 无 | 打开登录。本地没有令牌，或令牌已失效 |
| 409 | `USERNAME_TAKEN` | false | `{ "fields": [{ "path", "message" }] }` | 标出用户名，请换一个 |
| 409 | `TRIP_EXISTS` | false | `{ "tripId": string }` | 这份行程已经保存过，改用更新 |
| 409 | `PLACE_IN_USE` | false | `{ "placeId": string, "entryIds": string[] }` | 先处理引用它的文化条目 |
| 409 | `STALE_TRIP_VERSION` | true | `{ "currentVersion": number }` | 以本地最新行程为准，请用户重新操作 |
| 422 | `TRIP_CONFLICT` | false | `{ "issues": Issue[] }` | 展示冲突，允许改限制、事件或锁定状态 |
| 429 | `RATE_LIMITED` | true | 无 | 有 `Retry-After`（秒）时提示等待时间 |
| 503 | `UPSTREAM_UNAVAILABLE` | true | `{ "tool": string }` | 保留工作台和输入 |
| 504 | `REQUEST_TIMEOUT` | true | 无 | 保留工作台和输入 |
| 500 | `INTERNAL_ERROR` | false | 无 | 通用提示，并展示 `requestId` |

天气、路线或费用只有一部分失败，但剩余数据仍能形成行程时，返回 `200`，把缺口写入 `warnings` 和 `TripResult.issues`，未知字段用 `null`。不要为了局部失败返回 503。

## 3. 公共对象

下文 JSON 里的对象都按这些字段返回。前端可以用同一组类型解析全部接口。

### 3.1 枚举

| 名称 | 取值 |
| --- | --- |
| `region` | `guilin_urban`、`yangshuo` |
| `setting` | `indoor`、`outdoor`、`mixed`、`unknown` |
| `theme` | `landscape`、`history`、`heritage`、`food` |
| `transportMode` | `walking`、`transit`、`driving`、`mixed` |
| `pace` | `relaxed`、`balanced`、`packed` |
| `itemStatus` | `planned`、`in_progress`、`completed` |
| `openingStatus` | `open`、`closed`、`unknown` |
| `routeStatus` | `available`、`unavailable`、`not_needed` |
| `weatherStatus` | `available`、`unavailable` |
| `toolStatus` | `success`、`partial`、`failed`、`skipped` |
| `costCategory` | `admission`、`local_transport`、`food`、`experience`、`other` |
| `issueSeverity` | `blocking`、`warning`、`pending` |
| `changeKind` | `kept`、`updated`、`replaced`、`removed`、`added` |
| `planOutcome` | `planned`、`clarification` |

`Issue.code` 在 v1 使用下表。前端优先展示 `message` 和 `severity`，需要分支时再读 `code`。

| `code` | 严重级别 | 含义 |
| --- | --- | --- |
| `TIME_OVERLAP` | blocking | 活动时间重叠 |
| `TRANSIT_INFEASIBLE` | blocking | 已知交通时间接不上下一项 |
| `PLACE_CLOSED` | blocking | 到访时段已知闭馆 |
| `OVER_BUDGET` | blocking | 已知金额超过对应上限 |
| `WALKING_LIMIT_EXCEEDED` | blocking | 超过明确的每日步行上限 |
| `PROTECTED_ITEM_CONFLICT` | blocking | 锁定、进行中或已完成项不允许这次修改 |
| `LOCKED_ITEM_UNAVAILABLE` | blocking | 景点不可用，但该次到访已锁定 |
| `INVALID_STATUS_TRANSITION` | blocking | 状态没有按计划中、进行中、已完成向前推进 |
| `WEATHER_IMPACT` | warning | 降雨等天气可能影响户外活动 |
| `TIGHT_TRANSFER` | warning | 建议留出换乘时间 |
| `ROUTE_UNKNOWN` | pending | 路线距离或耗时未知 |
| `COST_UNKNOWN` | pending | 适用费用金额未知 |
| `OPENING_UNKNOWN` | pending | 开放状态未知 |
| `ORIGIN_UNCONFIRMED` | pending | 当天首项没有确认起点 |
| `WEATHER_UNKNOWN` | pending | 判断所需的预报缺失 |
| `DEMO_DATA` | warning | 只出现在信封 `warnings`，表示整份响应是演示数据 |

`Issue` 的形状固定为：

```json
{
  "code": "COST_UNKNOWN",
  "message": "用餐费用待确认",
  "severity": "pending",
  "itemIds": ["item_demo_01"],
  "field": "costs"
}
```

`field` 没有对应表单字段时省略。没有关联行程项时 `itemIds` 为 `[]`。含 `pending` 的结果允许保存，界面持续显示这些提示。

### 3.2 地点、文化、天气、工具

```json
{
  "id": "src_elephant_hill_official",
  "title": "象鼻山景区介绍",
  "publisher": "象鼻山景区",
  "url": "https://example.com/elephant-hill",
  "checkedOn": "2026-11-20"
}
```

`SourceRef.checkedOn` 是编辑人员核实资料的日期。

```json
{
  "id": "place_elephant_hill",
  "name": "象鼻山",
  "region": "guilin_urban",
  "location": { "lng": 110.2968, "lat": 25.2465 },
  "tags": ["山水", "地标"],
  "setting": "outdoor",
  "suggestedStayMinutes": 90,
  "estimatedFeePerPersonFen": 5500,
  "sources": []
}
```

可到访地点必须有 `location`。`estimatedFeePerPersonFen` 未知时为 `null`，这是单人参考价，不是行程金额。

```json
{
  "id": "culture_elephant_hill",
  "theme": "landscape",
  "title": "象鼻山与漓江山水",
  "summary": "一句话说明这条文化和哪个地点有关。",
  "story": "背景故事正文。",
  "experience": "到访时可以怎么体验。",
  "image": {
    "url": "https://example.com/elephant-hill.jpg",
    "alt": "象鼻山临江一面",
    "credit": "拍摄或资料署名",
    "license": "授权说明"
  },
  "placeIds": ["place_elephant_hill"],
  "sources": [],
  "checkedOn": "2026-11-20"
}
```

没有授权图片时 `image` 为 `null`。只讲背景、没有可加入地点时 `placeIds` 为 `[]`。

```json
{
  "region": "guilin_urban",
  "date": "2026-12-05",
  "condition": {
    "text": "小雨",
    "tempMinC": 12,
    "tempMaxC": 17,
    "precipProbabilityPercent": 70
  },
  "source": "高德天气",
  "fetchedAt": "2026-12-01T09:30:00+08:00",
  "status": "available"
}
```

`status` 为 `unavailable` 时，`condition` 和 `source` 为 `null`，`fetchedAt` 仍是这次查询时间。温度单位是摄氏度，降水概率是 0 到 100 的整数；单项未知时该字段为 `null`。

```json
{
  "tool": "getWeather",
  "status": "success",
  "message": "已查询桂林城区 12 月 5 日天气预报",
  "durationMs": 320
}
```

`tool` 只使用 `searchPlaces`、`getWeather`、`getRoute`、`searchCulture`、`getCurrentTrip`、`validateTrip`。`message` 写查询动作和可展示依据，不写密钥、供应商原始报文和用户原文。

### 3.3 行程

`Trip`：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `id` | string | 行程 ID。新建时由服务端生成。 |
| `version` | number | 从 1 开始的整数。每次编辑或确认提案加 1。 |
| `startDate` / `endDate` | string | 含首尾两天。 |
| `partySize` | number | 正整数。 |
| `origin` | object | `{ placeId, name, location }`。目录起点有 `placeId`。地图上自选点的 `placeId` 为 `null`，但 `location` 必须有坐标。 |
| `preferences` | object | 见下表。 |
| `budget` | object | 见下表。 |
| `days` | `TripDay[]` | 每一天一条，日期升序。某一天没有活动时 `items` 为 `[]`。 |
| `updatedAt` | string | 这次结果生成的时间。 |

`preferences`：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `interests` | string[] | 用户兴趣，例如 `["山水", "历史文化"]`。 |
| `transportMode` | enum | 见枚举表。 |
| `pace` | enum | 见枚举表。 |
| `maxWalkingMetersPerDay` | number | 可选。省略表示没有明确步行上限。 |

`budget`：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `limitFen` | number \| null | 总预算上限。`null` 表示用户没有设总上限。 |
| `includedCategories` | string[] | 预算覆盖的费用分类。住宿和往返大交通不在首版范围内，不要放进这个数组。 |
| `spentOutsidePlanFen` | number | 预算范围内、又没有记到任何行程项上的已花费。新建时为 `0`。 |
| `remainingLimitFen` | number \| null | 额外的剩余额度。`null` 表示不另设剩余额度。 |
| `knownTotalFen` | number | 全行程已知金额加 `spentOutsidePlanFen`。 |
| `knownRemainingFen` | number \| null | 只统计仍为 `planned` 的已知金额之后，相对剩余额度的已知剩余。没有剩余额度约束时为 `null`。 |
| `hasUnknownCosts` | boolean | 存在适用但金额未知的费用时为 `true`。 |

界面文案：`hasUnknownCosts` 为 `false` 时展示已知总额；为 `true` 时展示「已知约 ¥X，另有费用待确认」。¥X 等于 `knownTotalFen / 100`。住宿和往返大交通若被排除，跟预算范围一起说明，不计入总额。

`TripItem`：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `id` | string | 一次到访的 ID。调整时间时保持不变。换成另一个地点时新建 ID。 |
| `placeId` | string | 指向目录地点。 |
| `startsAt` | string | 计划开始时间。 |
| `stayMinutes` | number | 建议停留分钟。 |
| `incomingLeg` | object \| null | 上一项到此项的交通。首日第一项从 `origin` 出发。次日第一项没有确认起点时为 `null`。 |
| `costs` | object[] | `{ category, amountFen }`。金额按全团计算。适用但未知时保留分类，`amountFen` 为 `null`。交通费只记在到达项上一次。 |
| `opening` | object | `{ status, source, fetchedAt }`。来源未知时后两个字段为 `null`。 |
| `status` | enum | `planned`、`in_progress`、`completed`。 |
| `locked` | boolean | 锁定后，地点、开始时间、停留和相对顺序受保护。 |
| `reason` | string | 推荐或调整理由，纯文本。 |
| `cultureTags` | string[] | 文化标签。没有时为 `[]`。 |
| `sources` | `SourceRef[]` | 这项推荐依据。 |

`RouteLeg`：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `mode` | enum | 与 `transportMode` 相同的四值。 |
| `durationMinutes` | number \| null | 未知时为 `null`。 |
| `distanceMeters` | number \| null | 未知时为 `null`。 |
| `walkingDistanceMeters` | number \| null | 其中步行距离。未知时为 `null`。 |
| `path` | `{ lng, lat }[]` | 没有几何数据时为 `[]`。 |
| `status` | enum | `available`、`unavailable`、`not_needed`。 |
| `source` | string \| null | 例如 `高德路线`。 |
| `fetchedAt` | string \| null | 查询时间。 |

`TripResult` 是工作台保存和渲染的完整快照：

```json
{
  "trip": {},
  "places": [],
  "issues": [],
  "weather": [],
  "toolRuns": []
}
```

`places` 至少包含本行程引用到的地点，以及起点在目录中时的起点。地图用 `placeId` 取坐标，用 `TripItem.id` 对应卡片。同一地点多次到访时，合并标记要列出对应的 `TripItem.id`。

标记编号由前端按 `days` 顺序、当天 `items` 顺序从 1 连续编号，跨天不重新从 1 开始。服务端不另发编号。

### 3.4 重规划提案

```json
{
  "id": "proposal_demo_01",
  "tripId": "trip_demo_01",
  "baseVersion": 1,
  "event": { "type": "place_unavailable", "itemId": "item_demo_02" },
  "reason": "用户标记该次到访暂时不可用，已保留锁定项并调整后续安排。",
  "changes": [
    {
      "kind": "kept",
      "beforeItemId": "item_demo_01",
      "afterItemId": "item_demo_01",
      "reason": "该项未受影响"
    }
  ],
  "candidate": {},
  "summaryDelta": {
    "knownCostDeltaFen": -1500,
    "knownTravelDeltaMinutes": 20,
    "hasUnknownCosts": true,
    "hasUnknownTravel": false
  }
}
```

`candidate` 是完整的 `TripResult`。`candidate.trip.version` 等于 `baseVersion + 1`。确认写入浏览器之前，正式行程仍是原版本。

`changes[].kind` 的空字段规则：`added` 的 `beforeItemId` 为 `null`，`removed` 的 `afterItemId` 为 `null`。同一到访只改时间时，前后 ID 相同，`kind` 为 `updated`。换成新地点时前后 ID 不同，`kind` 为 `replaced`。

`summaryDelta` 是候选减原计划。任一版本有未知费用或未知交通时，对应的 `hasUnknown*` 为 `true`，对比面板说明差值只基于已知数据。

## 4. 接口

### 4.1 `GET /api/v1/places`

选择起点、替换地点时使用。

查询参数均可省略：

| 参数 | 说明 |
| --- | --- |
| `q` | 按名称或标签包含匹配，不区分大小写 |
| `region` | `guilin_urban` 或 `yangshuo` |

成功时 `data`：

```json
{
  "places": []
}
```

没有匹配项时返回 `200`，`places` 为 `[]`。

### 4.2 `GET /api/v1/culture`

查询参数均可省略：

| 参数 | 说明 |
| --- | --- |
| `theme` | 四个主题之一 |
| `q` | 匹配标题、摘要或故事 |
| `nearPlaceId` | 用该地点坐标，把有关联地点的条目排在前面。地点不存在时返回 `404 PLACE_NOT_FOUND` |

成功时 `data`：

```json
{
  "entries": [],
  "places": []
}
```

`places` 包含这些条目 `placeIds` 指向的地点。`nearPlaceId` 只影响排序，不过滤掉没有坐标的背景条目。

### 4.3 `GET /api/v1/culture/{entryId}`

成功时 `data`：

```json
{
  "entry": {},
  "places": []
}
```

`entryId` 不存在时返回 `404 CULTURE_ENTRY_NOT_FOUND`。

文化卡片上的「加入行程」不调用单独接口。用户选定某个 `placeId` 后，走 `POST /api/v1/trips/edit` 的 `add`。

### 4.4 `POST /api/v1/weather/refresh`

只更新天气卡片，不修改行程版本。

```json
{
  "region": "guilin_urban",
  "fromDate": "2026-12-05",
  "toDate": "2026-12-06"
}
```

成功时 `data`：

```json
{
  "weather": [],
  "toolRuns": []
}
```

`weather` 覆盖请求的区域和日期闭区间，每一天一条。某一天预报缺失时，该天 `status` 为 `unavailable`，整次请求仍返回 `200`。用户要根据天气改活动时，再调用重规划，事件类型为 `weather_changed`。

### 4.5 `POST /api/v1/trips/plan`

生成新行程。已有当前行程时，前端先请用户确认替换，成功后再覆盖本地快照。

```json
{
  "prompt": "两个人在桂林玩两天，从桂林站出发，喜欢山水和历史文化，行程安排宽松一些。",
  "constraints": {
    "startDate": "2026-12-05",
    "endDate": "2026-12-06",
    "partySize": 2,
    "origin": {
      "placeId": "place_guilin_station",
      "name": "桂林站",
      "location": { "lng": 110.2894, "lat": 25.3298 }
    },
    "preferences": {
      "interests": ["山水", "历史文化"],
      "transportMode": "transit",
      "pace": "relaxed"
    },
    "budget": {
      "limitFen": 80000,
      "includedCategories": ["admission", "local_transport", "food", "experience"]
    }
  }
}
```

`prompt` 必填。`constraints` 及其内部字段都可选。服务端先采用用户已经确认的结构化字段，再用自然语言补空缺。

人数、起止日期、可定位起点有任一无法确定时，返回 `200`，不生成行程：

```json
{
  "requestId": "req_demo_plan_clarify",
  "data": {
    "outcome": "clarification",
    "questions": [
      { "field": "startDate", "message": "请确认出发日期" },
      { "field": "endDate", "message": "请确认结束日期" },
      { "field": "partySize", "message": "请确认出行人数" },
      { "field": "origin", "message": "请在地图或列表中选择出发点" }
    ]
  },
  "warnings": []
}
```

`questions[].field` 只使用 `startDate`、`endDate`、`partySize`、`origin`、`budget`、`preferences`。前端保留原 `prompt`，把用户补充的值放进 `constraints` 后原样重试。

能够生成时，`data.outcome` 为 `planned`，`data.result` 为 `TripResult`。新行程 `version` 为 `1`。下面是联调使用的固定样例，日期不要改；接真实天气时只替换成预报范围内的日期。样例坐标用于联调，不是测绘成果。

```json
{
  "requestId": "req_demo_plan_01",
  "data": {
    "outcome": "planned",
    "result": {
      "trip": {
        "id": "trip_demo_01",
        "version": 1,
        "startDate": "2026-12-05",
        "endDate": "2026-12-06",
        "partySize": 2,
        "origin": {
          "placeId": "place_guilin_station",
          "name": "桂林站",
          "location": { "lng": 110.2894, "lat": 25.3298 }
        },
        "preferences": {
          "interests": ["山水", "历史文化"],
          "transportMode": "transit",
          "pace": "relaxed"
        },
        "budget": {
          "limitFen": 80000,
          "includedCategories": ["admission", "local_transport", "food", "experience"],
          "spentOutsidePlanFen": 0,
          "remainingLimitFen": null,
          "knownTotalFen": 12800,
          "knownRemainingFen": null,
          "hasUnknownCosts": true
        },
        "days": [
          {
            "date": "2026-12-05",
            "items": [
              {
                "id": "item_demo_01",
                "placeId": "place_elephant_hill",
                "startsAt": "2026-12-05T09:00:00+08:00",
                "stayMinutes": 90,
                "incomingLeg": {
                  "mode": "transit",
                  "durationMinutes": 25,
                  "distanceMeters": 6200,
                  "walkingDistanceMeters": 800,
                  "path": [
                    { "lng": 110.2894, "lat": 25.3298 },
                    { "lng": 110.2968, "lat": 25.2465 }
                  ],
                  "status": "available",
                  "source": "演示路线",
                  "fetchedAt": "2026-12-01T09:30:00+08:00"
                },
                "costs": [
                  { "category": "local_transport", "amountFen": 600 },
                  { "category": "admission", "amountFen": 11000 },
                  { "category": "food", "amountFen": null }
                ],
                "opening": {
                  "status": "open",
                  "source": "景区公示",
                  "fetchedAt": "2026-12-01T09:30:00+08:00"
                },
                "status": "planned",
                "locked": false,
                "reason": "从桂林站出发，先看临江的喀斯特地标，节奏留有空隙。",
                "cultureTags": ["山水"],
                "sources": [
                  {
                    "id": "src_elephant_hill_official",
                    "title": "象鼻山景区介绍",
                    "publisher": "象鼻山景区",
                    "url": "https://example.com/elephant-hill",
                    "checkedOn": "2026-11-20"
                  }
                ]
              },
              {
                "id": "item_demo_02",
                "placeId": "place_jingjiang",
                "startsAt": "2026-12-05T11:30:00+08:00",
                "stayMinutes": 120,
                "incomingLeg": {
                  "mode": "transit",
                  "durationMinutes": 30,
                  "distanceMeters": 4500,
                  "walkingDistanceMeters": 600,
                  "path": [
                    { "lng": 110.2968, "lat": 25.2465 },
                    { "lng": 110.2975, "lat": 25.2834 }
                  ],
                  "status": "available",
                  "source": "演示路线",
                  "fetchedAt": "2026-12-01T09:30:00+08:00"
                },
                "costs": [
                  { "category": "local_transport", "amountFen": 400 },
                  { "category": "admission", "amountFen": 800 }
                ],
                "opening": {
                  "status": "unknown",
                  "source": null,
                  "fetchedAt": null
                },
                "status": "planned",
                "locked": true,
                "reason": "同日衔接王城，补上历史文化主题。该项在样例中为锁定项。",
                "cultureTags": ["历史文化"],
                "sources": []
              }
            ]
          },
          {
            "date": "2026-12-06",
            "items": [
              {
                "id": "item_demo_03",
                "placeId": "place_west_street",
                "startsAt": "2026-12-06T10:00:00+08:00",
                "stayMinutes": 150,
                "incomingLeg": null,
                "costs": [
                  { "category": "food", "amountFen": null }
                ],
                "opening": {
                  "status": "open",
                  "source": "街区公开信息",
                  "fetchedAt": "2026-12-01T09:30:00+08:00"
                },
                "status": "planned",
                "locked": false,
                "reason": "第二天转到阳朔，具体出发点还未确认。",
                "cultureTags": ["美食"],
                "sources": []
              }
            ]
          }
        ],
        "updatedAt": "2026-12-01T09:30:00+08:00"
      },
      "places": [
        {
          "id": "place_guilin_station",
          "name": "桂林站",
          "region": "guilin_urban",
          "location": { "lng": 110.2894, "lat": 25.3298 },
          "tags": ["交通"],
          "setting": "mixed",
          "suggestedStayMinutes": 0,
          "estimatedFeePerPersonFen": 0,
          "sources": []
        },
        {
          "id": "place_elephant_hill",
          "name": "象鼻山",
          "region": "guilin_urban",
          "location": { "lng": 110.2968, "lat": 25.2465 },
          "tags": ["山水"],
          "setting": "outdoor",
          "suggestedStayMinutes": 90,
          "estimatedFeePerPersonFen": 5500,
          "sources": []
        },
        {
          "id": "place_jingjiang",
          "name": "靖江王城",
          "region": "guilin_urban",
          "location": { "lng": 110.2975, "lat": 25.2834 },
          "tags": ["历史文化"],
          "setting": "mixed",
          "suggestedStayMinutes": 120,
          "estimatedFeePerPersonFen": 400,
          "sources": []
        },
        {
          "id": "place_west_street",
          "name": "阳朔西街",
          "region": "yangshuo",
          "location": { "lng": 110.4962, "lat": 24.7786 },
          "tags": ["美食", "街区"],
          "setting": "outdoor",
          "suggestedStayMinutes": 150,
          "estimatedFeePerPersonFen": null,
          "sources": []
        }
      ],
      "issues": [
        {
          "code": "COST_UNKNOWN",
          "message": "象鼻山附近用餐费用待确认",
          "severity": "pending",
          "itemIds": ["item_demo_01"],
          "field": "costs"
        },
        {
          "code": "OPENING_UNKNOWN",
          "message": "靖江王城该时段开放状态待确认",
          "severity": "pending",
          "itemIds": ["item_demo_02"],
          "field": "opening"
        },
        {
          "code": "ORIGIN_UNCONFIRMED",
          "message": "12 月 6 日第一项还没有确认出发点",
          "severity": "pending",
          "itemIds": ["item_demo_03"],
          "field": "incomingLeg"
        },
        {
          "code": "COST_UNKNOWN",
          "message": "西街用餐费用待确认",
          "severity": "pending",
          "itemIds": ["item_demo_03"],
          "field": "costs"
        }
      ],
      "weather": [
        {
          "region": "guilin_urban",
          "date": "2026-12-05",
          "condition": {
            "text": "多云",
            "tempMinC": 11,
            "tempMaxC": 18,
            "precipProbabilityPercent": 20
          },
          "source": "演示天气",
          "fetchedAt": "2026-12-01T09:30:00+08:00",
          "status": "available"
        },
        {
          "region": "yangshuo",
          "date": "2026-12-06",
          "condition": {
            "text": "小雨",
            "tempMinC": 13,
            "tempMaxC": 17,
            "precipProbabilityPercent": 70
          },
          "source": "演示天气",
          "fetchedAt": "2026-12-01T09:30:00+08:00",
          "status": "available"
        }
      ],
      "toolRuns": [
        {
          "tool": "searchPlaces",
          "status": "success",
          "message": "已从本地目录筛选桂林城区和阳朔地点",
          "durationMs": 12
        },
        {
          "tool": "getWeather",
          "status": "success",
          "message": "已查询两日演示天气",
          "durationMs": 8
        },
        {
          "tool": "getRoute",
          "status": "partial",
          "message": "12 月 5 日两段路线已生成，12 月 6 日出发点未确认",
          "durationMs": 15
        },
        {
          "tool": "validateTrip",
          "status": "success",
          "message": "未发现阻塞冲突，有 4 项待确认",
          "durationMs": 6
        }
      ]
    }
  },
  "warnings": [
    {
      "code": "DEMO_DATA",
      "message": "当前为演示数据",
      "severity": "warning",
      "itemIds": []
    }
  ]
}
```

引用了目录中不存在的 `origin.placeId` 或约束里的地点时，返回 `404 PLACE_NOT_FOUND`。字段类型不合法时返回 `400 INVALID_REQUEST`。

### 4.6 `POST /api/v1/trips/edit`

一次请求只做一种操作。请求携带当前完整行程。服务端不读浏览器存储。

```json
{
  "trip": {},
  "baseVersion": 1,
  "operation": {
    "type": "add",
    "placeId": "place_west_street",
    "targetDate": "2026-12-06",
    "beforeItemId": null
  }
}
```

`baseVersion` 必须等于 `trip.version`。不一致时返回：

```json
{
  "requestId": "req_demo_edit_stale",
  "error": {
    "code": "STALE_TRIP_VERSION",
    "message": "行程版本已变化，请按最新行程重新编辑",
    "retryable": true,
    "details": { "currentVersion": 1 }
  }
}
```

`details.currentVersion` 是请求体里那份快照的 `trip.version`。

`operation.type`：

| `type` | 字段 | 说明 |
| --- | --- | --- |
| `add` | `placeId`、`targetDate`、`beforeItemId` | `beforeItemId` 必须出现。`null` 表示加到该日末尾。插入时，位置按插入前的列表理解。 |
| `move` | `itemId`、`targetDate`、`beforeItemId` | `beforeItemId` 必须出现。位置按移出该项之后的列表理解。 |
| `replace` | `itemId`、`placeId` | 新地点使用新的 `TripItem.id`。 |
| `remove` | `itemId` | 删除该次到访，并重算相邻路段。 |
| `set_lock` | `itemId`、`locked` | `locked` 为布尔值。 |
| `set_status` | `itemId`、`status` | 只允许 `planned` → `in_progress` → `completed`。 |

成功时 `data` 就是新的 `TripResult`，`trip.version` 为 `baseVersion + 1`。路线、时间和预算已按这次操作重算。前端把本地快照整个替换成这份 `data`。失败时不要改本地行程。

锁定、进行中、已完成项的地点、开始时间、停留时长和相对顺序受保护。对它们执行 `add` 以外的结构性操作，或在未解锁时 `replace`、`move`、`remove`，返回 `422`：

```json
{
  "requestId": "req_demo_edit_locked",
  "error": {
    "code": "TRIP_CONFLICT",
    "message": "该活动已锁定，解锁后才能修改",
    "retryable": false,
    "details": {
      "issues": [
        {
          "code": "PROTECTED_ITEM_CONFLICT",
          "message": "请先解锁，再调整地点、时间或顺序",
          "severity": "blocking",
          "itemIds": ["item_demo_02"]
        }
      ]
    }
  }
}
```

`placeId` 不在目录中时返回 `404 PLACE_NOT_FOUND`。`itemId` 不在行程中、日期不在行程范围内，返回 `400 INVALID_REQUEST`。

### 4.7 `POST /api/v1/trips/replan`

```json
{
  "trip": {},
  "baseVersion": 1,
  "event": {
    "type": "weather_changed",
    "region": "yangshuo",
    "date": "2026-12-06"
  }
}
```

版本检查和编辑接口相同，不一致时返回 `409 STALE_TRIP_VERSION`。

| `event.type` | 字段 | 行为 |
| --- | --- | --- |
| `weather_changed` | `region`、`date` | 查询该日该区域天气，只调整受影响活动。拿不到用于判断的预报时返回 `503 UPSTREAM_UNAVAILABLE`。 |
| `delayed` | `date`、`minutes`、`itemId` | `minutes` 为正整数。带 `itemId` 时，从该项原结束时间加上延误，再衔接后面的活动。省略 `itemId` 时，推迟该日第一个尚未开始的活动。 |
| `budget_changed` | `remainingLimitFen`、`spentOutsidePlanFen` | 至少传一个。两者都是新的绝对值。传 `remainingLimitFen: null` 表示清除额外剩余额度。省略的那个字段保持原值。 |
| `place_unavailable` | `itemId`、`reason` | `reason` 可选。只处理这一次到访。该项已锁定时返回下面的 422，不删除该项。 |

成功时 `data` 为 `ReplanProposal`。前端把提案放在内存里做对比，正式时间轴、地图和预算继续显示请求里的那份行程。页面刷新后提案消失，以已保存行程恢复。

无解时返回 `422 TRIP_CONFLICT`。锁定项不可用的固定样例：

```json
{
  "requestId": "req_demo_replan_conflict",
  "error": {
    "code": "TRIP_CONFLICT",
    "message": "锁定活动与本次景点不可用事件冲突",
    "retryable": false,
    "details": {
      "issues": [
        {
          "code": "LOCKED_ITEM_UNAVAILABLE",
          "message": "该活动已锁定。可解锁后重新生成调整方案。",
          "severity": "blocking",
          "itemIds": ["item_demo_02"]
        }
      ]
    }
  }
}
```

对样例行程发送下面的请求，应得到上述 422：

```json
{
  "trip": {},
  "baseVersion": 1,
  "event": {
    "type": "place_unavailable",
    "itemId": "item_demo_02",
    "reason": "临时闭馆"
  }
}
```

这里的 `trip` 使用第 4.5 节样例里的 `result.trip`。

### 4.8 登录与注册

账号和行程分开。行程生成、编辑、重规划、地点和文化查询以及天气刷新无需登录。保存个人行程需要登录，地点和文化的目录写入还需要维护权限。

登录成功的响应不带 `DEMO_DATA`。密码只在请求里出现，响应里没有密码。用户名会转成小写保存，`Siqi` 和 `siqi` 是同一个账号。

请求头在登录之后带 `Authorization: Bearer <token>`。令牌有效期 7 天。

`POST /api/v1/auth/register` 和 `POST /api/v1/auth/login` 的请求体相同：

```json
{
  "username": "siqi",
  "password": "secret-pass"
}
```

用户名是 2 到 20 位字母、数字或下划线。密码是 8 到 64 位。字段不合法时返回 `400 INVALID_REQUEST`。

注册和登录成功时 `data` 为：

```json
{
  "token": "一次展示的登录令牌",
  "user": {
    "id": "user_demo",
    "username": "siqi",
    "createdAt": "2026-11-27T23:00:00+08:00"
  }
}
```

用户名已存在时，注册返回 `409 USERNAME_TAKEN`。登录时用户名不存在或密码错误，都返回 `401 INVALID_CREDENTIALS`，文案同为「用户名或密码不正确」。

`GET /api/v1/auth/me` 没有请求体。成功时 `data` 为 `{ "user": { "id", "username", "createdAt" } }`。没有令牌或令牌失效时返回 `401 UNAUTHORIZED`。

`POST /api/v1/auth/logout` 没有请求体，请求头带当前令牌。成功时 `data` 为 `{ "loggedOut": true }`。之后这个令牌不能再访问 `me`。

`PATCH /api/v1/auth/me` 修改密码。请求体：

```json
{
  "currentPassword": "secret-pass",
  "password": "new-secret"
}
```

当前密码不对时返回 `401 INVALID_CREDENTIALS`。成功时 `data` 为 `{ "user": { "id", "username", "createdAt" } }`，原来的令牌继续有效。

`DELETE /api/v1/auth/me` 删除账号。请求体为 `{ "password": "当前密码" }`。密码不对时同样是 `401 INVALID_CREDENTIALS`。成功时删除该用户、全部登录令牌，以及该用户保存的行程，`data` 为 `{ "deleted": true }`。

### 4.9 地点、文化和已保存行程的增删改

`GET /api/v1/places`、`GET /api/v1/culture`、行程生成、编辑、重规划和天气刷新仍然不检查登录。共享目录写入要带 `Authorization: Bearer <token>`，并要求账号具有目录维护权限。匿名或令牌失效时返回 `401 UNAUTHORIZED`，普通登录账号返回 `403 CATALOG_WRITE_FORBIDDEN`。写入成功的响应不带 `DEMO_DATA`。

地点：

| 操作 | 方法 | 路径 |
| --- | --- | --- |
| 查看一条 | GET | `/api/v1/places/{placeId}` |
| 新增 | POST | `/api/v1/places` |
| 整条替换 | PUT | `/api/v1/places/{placeId}` |
| 删除 | DELETE | `/api/v1/places/{placeId}` |

查看成功时 `data` 为 `{ "place": Place }`。不存在时 `404 PLACE_NOT_FOUND`。新增由服务端分配 `id`。替换不改变 `id`。删除成功时 `data` 为 `{ "deleted": true }`。若仍有文化条目的 `placeIds` 指向它，返回 `409 PLACE_IN_USE`，不删除。

新增和替换的请求体：

```json
{
  "name": "东西巷",
  "region": "guilin_urban",
  "location": { "lng": 110.2964, "lat": 25.2789 },
  "tags": ["历史文化", "街区"],
  "setting": "outdoor",
  "suggestedStayMinutes": 60,
  "estimatedFeePerPersonFen": 0,
  "sources": [
    {
      "title": "来源标题",
      "publisher": "发布方",
      "url": "https://example.com",
      "checkedOn": "2026-11-27"
    }
  ]
}
```

`region` 只能是 `guilin_urban` 或 `yangshuo`。`setting` 只能是 `indoor`、`outdoor`、`mixed`、`unknown`。费用省略或为 `null` 表示未知，`0` 表示已知免费。`sources` 可省略。成功时 `data` 为 `{ "place": Place }`。

文化：

| 操作 | 方法 | 路径 |
| --- | --- | --- |
| 新增 | POST | `/api/v1/culture` |
| 整条替换 | PUT | `/api/v1/culture/{entryId}` |
| 删除 | DELETE | `/api/v1/culture/{entryId}` |

```json
{
  "theme": "history",
  "title": "标题",
  "summary": "简介",
  "story": "故事",
  "experience": "体验建议",
  "placeIds": ["place_jingjiang"],
  "checkedOn": "2026-11-27",
  "sources": []
}
```

`theme` 只能是 `landscape`、`history`、`heritage`、`food`。`placeIds` 里的地点必须已经存在，否则 `400 INVALID_REQUEST`。`image` 仍由服务端返回 `null`。成功时 `data` 为 `{ "entry": CultureEntry, "places": Place[] }`。删除成功时 `data` 为 `{ "deleted": true }`。

已保存行程。`plan`、`edit`、`replan` 仍然不把行程写入数据库。登录之后可以另外存一份快照：

| 操作 | 方法 | 路径 |
| --- | --- | --- |
| 新增 | POST | `/api/v1/trips` |
| 列出我的 | GET | `/api/v1/trips` |
| 读取完整行程 | GET | `/api/v1/trips/{tripId}` |
| 替换 | PUT | `/api/v1/trips/{tripId}` |
| 删除 | DELETE | `/api/v1/trips/{tripId}` |

新增和替换的请求体就是一个 `Trip`。`id` 可省略，省略时由服务端分配。同一用户下 `id` 已存在时，新增返回 `409 TRIP_EXISTS`。列表成功时 `data` 为：

```json
{
  "trips": [
    {
      "id": "trip_demo_01",
      "version": 1,
      "startDate": "2026-12-05",
      "endDate": "2026-12-06",
      "partySize": 2,
      "updatedAt": "2026-11-28T00:20:00+08:00"
    }
  ]
}
```

没有记录时 `trips` 为 `[]`。读取成功时 `data` 为 `{ "trip": Trip }`。不是当前用户的，或没有这条记录，都返回 `404 TRIP_NOT_FOUND`。替换时请求体里的 `version` 必须等于已保存的版本，成功后服务端把 `version` 加 1。不一致时返回 `409 STALE_TRIP_VERSION`，`details.currentVersion` 是数据库里的版本。删除成功时 `data` 为 `{ "deleted": true }`。

天气只按日期查询，不落库，所以没有天气的增删改。需要新预报时仍调用 `POST /api/v1/weather/refresh`。

## 5. 前端怎么接

### 5.1 建议的客户端

所有请求走同一个函数。它解析信封，按 HTTP 状态和 `error.code` 交给页面，不在各页面分别判断 JSON 形状。

```ts
type Issue = {
  code: string;
  message: string;
  severity: "blocking" | "warning" | "pending";
  itemIds: string[];
  field?: string;
};

type ApiSuccess<T> = {
  requestId: string;
  data: T;
  warnings: Issue[];
};

type ApiFailure = {
  requestId: string;
  error: {
    code: string;
    message: string;
    retryable: boolean;
    details?: {
      fields?: { path: string; message: string }[];
      issues?: Issue[];
      currentVersion?: number;
      placeId?: string;
      entryId?: string;
      tool?: string;
    };
  };
};
```

响应期间用本地加载状态表示「正在规划」。响应到达后，用 `toolRuns` 展示做了哪些查询。首版没有流式输出，一次请求对应一份 JSON。

`reason`、`message` 和故事正文按纯文本渲染。

### 5.2 本地保存

浏览器保存当前正在编辑的行程。`POST /api/v1/trips` 是登录后的另一份存档，不代替浏览器里的工作台。生成、编辑、重规划不检查登录，也不读取这份存档。

- 数据库名 `guilingo`，对象仓库 `workspace`，主键 `current`。
- 记录形状为 `{ schemaVersion: 1, prompt: string, preferences: TripPreferences | null, result: TripResult | null }`。
- `schemaVersion` 用于以后迁移本地数据。`result.trip.version` 才是业务版本。
- 提案不写入这条记录。
- 读出后做结构校验。无法读取时提供重置，不把坏数据渲染进工作台。
- 写入失败时提示保存失败，保留用户刚刚的输入。

生成成功且用户确认替换、编辑成功、提案确认成功，这三件事都用同一次读写事务：先看库里的 `result.trip.id` 和 `result.trip.version` 是否仍等于这次操作基于的版本，匹配才写入。这样重复点击和另一个标签页的旧响应都不会覆盖新版本。

跨标签页在存储变更后重新读取 `current`。迟到的响应只有 `baseVersion` 仍等于当前 `trip.version` 时才应用。

### 5.3 四条主流程

**生成。** `plan` 返回 `clarification` 时留在输入页补字段。返回 `planned` 时，若本地没有行程就写入 `result`；若已有行程，等用户确认后再替换。替换使用第 5.2 节的版本检查。

**编辑。** 请求里的 `trip` 和 `baseVersion` 来自当前已保存快照。成功后用返回的 `TripResult` 同时更新时间轴、地图、预算和提示。`422` 时展示 `details.issues`，行程保持原样。改锁定项时，先发 `set_lock`，成功后再发结构性操作。

**天气。** `weather/refresh` 的结果只更新天气卡片。它不改变 `trip.version`。

**重规划。** `replan` 成功后打开对比面板。面板读 `changes`、`summaryDelta`、`candidate.issues` 和 `event`。预览图层可以画 `candidate` 里的路线。用户拒绝时关掉面板。用户接受时，在同一个存储事务里确认 `tripId` 与 `baseVersion`，然后写入 `candidate`，并关闭面板。冲突响应不打开可接受的提案。

### 5.4 地图和费用怎么显示

- 标记、卡片和路线都来自同一份 `TripResult`。
- 路线 `status` 不是 `available`，或 `path` 为 `[]` 时，保留地点标记，并写明哪一段缺失。
- 预算数字读 `trip.budget`。差额读 `summaryDelta`。
- `issues` 按 `severity` 区分阻塞、提醒和待确认。`warnings` 放在请求级提示区，不混进某一张行程卡片，除非它的 `itemIds` 指向了具体活动。

## 6. 联调顺序

Agent 可先连接真实 DeepSeek，用模拟的地点、天气和路线工具完成联调。HTTP 路径、响应信封和行程对象沿用本约定。只要这次规划或调整使用了模拟工具数据，成功信封仍带 `DEMO_DATA`。前端的 `NEXT_PUBLIC_GUILINGO_API_MODE=live` 只表示请求交给后端处理，后端仍可使用模拟工具。

后端会先提供模拟模式。模拟模式的成功响应都带 `DEMO_DATA`。真实天气和路线接入后，同一路径和字段不变，只是 `source` 和数值改为实际查询结果。

| 顺序 | 前端可以开始的事 | 依赖的接口 |
| --- | --- | --- |
| 1 | 用第 4.5 节样例做时间轴、地图和预算 | 可先不请求，直接使用本文 JSON |
| 2 | 起点选择、地点替换列表 | `GET /api/v1/places` |
| 3 | 文化探索、详情、加入行程 | `GET /api/v1/culture`、`GET /api/v1/culture/{entryId}`，加入时调用 `edit` 的 `add` |
| 4 | 生成和信息补全 | `POST /api/v1/trips/plan` |
| 5 | 本地保存、刷新恢复 | 浏览器存储，无新接口 |
| 6 | 编辑、锁定、状态推进 | `POST /api/v1/trips/edit` |
| 7 | 天气卡片 | `POST /api/v1/weather/refresh` |
| 8 | 提案对比、接受和拒绝 | `POST /api/v1/trips/replan` |

固定样例 ID，联调时不要改名：

| ID | 对象 |
| --- | --- |
| `trip_demo_01` | 样例行程 |
| `place_guilin_station` | 桂林站，起点 |
| `place_elephant_hill` | 象鼻山 |
| `place_jingjiang` | 靖江王城，样例中为锁定项 |
| `place_west_street` | 阳朔西街 |
| `item_demo_01` | 12 月 5 日象鼻山 |
| `item_demo_02` | 12 月 5 日靖江王城 |
| `item_demo_03` | 12 月 6 日西街，没有入站路线 |

验收时至少走通：生成两日游、地图和卡片对应、编辑后路线与预算更新、锁定项冲突、降雨或景点不可用的提案、接受前后版本变化、拒绝后正式行程不变、演示数据标识、上游失败时保留原行程并显示 `requestId`。
