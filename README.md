# 桂途 GuilinGo｜作品说明

桂途是一款面向桂林自由行的文旅行程规划与文化探索应用。用户用自然语言描述想去的地方、出行日期和预算，系统生成可编辑的每日行程，给出交通、费用和天气提示，并把景点与本地文化内容关联起来。遇到下雨、延误或景点不可用时，可以锁定要保留的活动，预览调整前后的差异，再决定是否应用。

[在线体验](https://guilingo-demo.onrender.com/) · [公网健康检查](https://guilingo-demo.onrender.com/api/v1/health) · [API 联调约定](./桂途API接口与联调约定.md)

**评审体验路径**：填写今天或明天的日期、出行人数和出发地，输入「从桂林站出发，坐公交游览象鼻山、靖江王城和阳朔西街」。进入工作台后切换日期、查看高德地图和路线，展开「查询记录」，再锁定一个活动并预览调整提案。免费实例闲置后会休眠，首次打开可能需要等待；高德天气覆盖当天及未来三天，超出范围的日期仍可生成行程。

## 1. 环境依赖说明与一键安装

| 运行方式 | 需要安装 | 可体验内容 |
| --- | --- | --- |
| 本地浏览器演示 | PowerShell 7、Node.js 22 或更高版本、npm | 两日游样例、时间轴、地图示意、文化探索、编辑和提案预览。无需数据库或 API Key |
| Docker 完整部署 | PowerShell 7、Docker Engine 或 Docker Desktop、Docker Compose 2.20 或更高版本 | Next.js、Spring Boot、MySQL 8.0 与 Caddy。真实规划还需 DeepSeek Key 和高德 Web 服务 Key |
| 本地源码联调 | Node.js 22 或更高版本、npm、JDK 17、Maven 3.9、MySQL 8.0 | 可单独调试前端、后端和 Agent，支持模拟或真实模式 |

首次安装需要访问 npm 仓库或 Docker 镜像仓库。Docker 模式的 Java、Maven、Node.js 和 MySQL 由镜像提供。前端版本由 [package-lock.json](./package-lock.json) 锁定，后端依赖定义于 [pom.xml](./backend/pom.xml)。

在源码根目录运行 [一键安装脚本](./install.ps1)。脚本会安装前端依赖并启动演示服务。打开 [本地桂途](http://localhost:3000/)，点「查看两日游示例」。如端口已被占用，可加 `-Port 3100`。

```powershell
pwsh -NoProfile -File ./install.ps1
```

完整部署使用同一个脚本。若 `deploy/.env` 尚未创建，脚本会从模板生成并提示填写配置。填好后再次运行同一命令即可构建并启动服务。已有环境文件会保留。

```powershell
pwsh -NoProfile -File ./install.ps1 -Mode Live
```

## 2. 部署运行步骤说明

### 2.1 应用架构

```mermaid
flowchart LR
    U["浏览器 · 行程工作台与文化探索"] --> F["Next.js · 页面与同源 API 代理"]
    F --> B["Spring Boot · 行程规划、校验与重规划"]
    B --> D[("MySQL 8.0 或 TiDB MySQL 兼容模式")]
    B --> M["DeepSeek · 需求解析与行程候选"]
    B --> A["高德 Web 服务 · 路线与天气"]
    U --> G["高德地图 · 景点定位"]
```

桂途自研的业务部分包括行程状态与锁定机制、约束校验、局部重规划及差异展示、景点和文化内容关联。Agent 负责补问缺失信息并生成行程候选，服务端负责查询地点、天气与路线，校验日期、时间和预算后组装结果。缺失的票价和供应商数据会在行程中标为待确认。

### 2.2 Docker 本地运行或服务器部署

1. 在源码根目录运行安装脚本的 `Live` 模式。首次生成环境文件后，在 `deploy/.env` 中配置 `MYSQL_ROOT_PASSWORD`、`MYSQL_PASSWORD`、`DEEPSEEK_API_KEY`、`AMAP_WEB_SERVICE_KEY`。高德 Key 的类型选 **Web 服务**。
2. 本地保留 `GUILINGO_SITE_ADDRESS=http://localhost`。服务器部署时，先把域名解析到服务器，开放 80 和 443 端口，再将站点地址设为真实域名，由 Caddy 提供 HTTPS。
3. 重新运行安装脚本的 `Live` 模式，打开站点，并访问同域的 `/api/v1/health` 确认返回 `data.status=ready`。首次启动会初始化数据库表和项目目录。
4. 调试时按需查看日志。停止应用使用 `down`，数据卷会保留。

```powershell
docker compose --env-file deploy/.env -f deploy/compose.yaml logs --tail 100
docker compose --env-file deploy/.env -f deploy/compose.yaml down
```

### 2.3 线上部署与验收

当前公开演示由 **Render 新加坡 Docker Web Service** 与 **TiDB Cloud Starter 新加坡实例的 MySQL 兼容模式**提供。复现时使用以下步骤。

1. 在 TiDB Cloud 建立 Starter 实例，选择 Singapore 和 **MySQL Compatible**，消费上限选择 `0`。创建空数据库 `guilingo`，准备具备目标库建表权限的数据库账号。
2. 在 Render 导入仓库，选择包含 [render.yaml](./render.yaml) 的分支。Blueprint 配置了新加坡免费 Web Service、Docker 镜像构建与健康检查。
3. 在 Render 控制台填入 `MYSQL_URL`、`MYSQL_USER`、`MYSQL_PASSWORD`、`DEEPSEEK_API_KEY` 和 `AMAP_WEB_SERVICE_KEY`。JDBC URL 参考下例。TiDB 的用户名使用控制台给出的完整值，API Key 和数据库密码只保存在运行环境。
4. 发布后通过公网地址验收首页、健康检查和真实规划。可以在工作台展开「查询记录」，核对地点、天气、路线与校验记录，再检查天气和路线的来源。

```text
jdbc:mysql://<TiDB 主机>:4000/guilingo?sslMode=VERIFY_IDENTITY&connectionTimeZone=Asia/Shanghai
```

已验证公网首页与数据库健康检查、注册登录、保存和读取行程，以及 DeepSeek 规划和高德天气、路线。费用待确认项会随供应商数据保留在行程中。部署日志、数据库回退和自托管详细步骤见 [部署说明](./deploy/README.md)。

### 2.4 本地源码联调

1. 在 MySQL 创建 `guilingo` 数据库。参照 [后端 README](./backend/README.md) 配好 `MYSQL_USER`、`MYSQL_PASSWORD` 并启动后端。
2. 参照 [.env.example](./.env.example) 创建根目录的 `.env.local`，设置 `NEXT_PUBLIC_GUILINGO_API_MODE=live` 和 `GUILINGO_API_ORIGIN=http://127.0.0.1:8080`。另开终端启动前端。
3. 无供应商密钥时，将后端 `GUILINGO_DATA_MODE` 和 `GUILINGO_AGENT_MODE` 都设为 `mock`，可联调补问、规划和提案接口。切到真实服务时，将两者分别设为 `live` 和 `deepseek`，并提供对应 Key。

```powershell
mvn -f backend/pom.xml spring-boot:run

# 以下命令在另一个终端执行
npm ci
npm run dev
```

提交前可运行 `npm run typecheck`、`npm run build` 和 `mvn -f backend/pom.xml test`。修改接口字段时同步核对 [API 联调约定](./桂途API接口与联调约定.md)。

## 3. 额外使用的开源组件说明

| 组件 | 用途 | 上游许可 |
| --- | --- | --- |
| Next.js 16.4.6、React 19.3.1、React DOM 19.3.1 | 页面渲染、行程界面交互和同源 API 代理 | MIT |
| TypeScript 5.9.3 | 前端数据类型与静态检查 | Apache-2.0 |
| Lucide React 0.577.0 | 界面图标 | ISC |
| Spring Boot 3.4.5、Spring Data JPA、Spring Security Crypto | 后端 API、数据库访问和 BCrypt 密码哈希 | Apache-2.0 |
| Lombok | 为 Java 数据类生成访问器等样板代码 | MIT |
| MySQL 8.0 Community、MySQL Connector/J | 自托管数据持久化与 JDBC 驱动 | GPL-2.0，驱动另有上游发布的适用例外条款 |
| TiDB | 线上数据库使用其 MySQL 兼容能力，托管由 TiDB Cloud 提供 | Apache-2.0（TiDB 开源项目） |
| Caddy 2 | Docker Compose 部署的反向代理和 HTTPS | Apache-2.0 |
| H2、JUnit Jupiter | 后端测试的内存数据库和测试框架 | H2 使用 MPL-2.0 / EPL-1.0 双许可，JUnit 使用 EPL-2.0 |

DeepSeek、高德 Web 服务、Render 和 TiDB Cloud 是外部服务，遵循各自的服务条款。图片、视觉稿和素材署名见 [设计说明](./design/README.md)。

## 4. 码道在项目开发中的应用总结

团队在 IntelliJ IDEA 中使用华为云码道（CodeArts）辅助开发和调试 Spring Boot 后端。以下三项来自团队保留的码道会话、代码差异和本地接口验收截图。线上行程规划由 Spring Boot 调用 DeepSeek。[华为云码道说明](https://www.huaweicloud.com/news/2026/20260428153429152.html)

| 开发任务 | 码道参与内容与验收结果 | 过程记录 |
| --- | --- | --- |
| 行程生成 | 在保留接口契约的前提下，辅助修改 `PlanService`，移除固定样例 ID 的分支，改为按请求生成行程和活动 ID。本地规划接口返回 `planned` 与 `DEMO_DATA` 标记，返回日期和桂林站出发点与输入一致。 | [代码差异](./docs/codearts-proof/01-plan/02-diff.png) · [本地运行](./docs/codearts-proof/01-plan/03-run-result.png) |
| 行程编辑 | 向码道明确删除和替换的版本递增、`changes` 返回字段、锁定或已完成活动的 422 保护，并要求保留未知路段状态。本地删除象鼻山后返回 `version=2`、`kind=removed` 及删除原因。 | [提示词](./docs/codearts-proof/02-edit/01-prompt.png) · [改动与测试摘要](./docs/codearts-proof/02-edit/02-diff.png) · [本地运行](./docs/codearts-proof/02-edit/03-run-result.png) |
| 景点不可用重规划 | 通过限定修改范围的提示词，让码道在 `ReplanService` 中保留 422 保护，把景点不可用的原因写入 `proposal.reason`。本地提交「临时闭馆」后，提案说明回显了原始原因，并提示保留其余活动、重新确认受影响的路段。 | [提示词及改动摘要](./docs/codearts-proof/03-replan/01-prompt.png) · [本地运行](./docs/codearts-proof/03-replan/03-run-result.png) |

这三次协作采用同一种方式：先限定要改的服务和需要保留的接口行为，再审阅码道的改动，用 PowerShell 请求复核实际响应。固定样例解决的是接口联调问题，真实模型与高德服务的验证随后在公网环境独立完成。

## 项目资料

- [智能体规划文档](./面向桂林文旅旅行规划与文化探索的智能体规划文档.md)
- [前后端对接与开发规范](./桂途前后端对接与开发规范.md)
- [设计说明和素材署名](./design/README.md)
