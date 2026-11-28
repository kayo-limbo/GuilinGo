# 桂途 GuilinGo

桂林文旅行程规划与文化探索的 Web 应用。根目录是 Next.js 前端，`backend/` 是 Spring Boot 后端。

## 启动前端

需要 Node.js 22 或更高版本，使用 npm 管理依赖。

```powershell
npm ci
npm run dev
```

打开 [本地桂途](http://localhost:3000)，点击「查看两日游示例」直接进入工作台。默认使用带「演示数据」标记的固定样例，可查看路线示意、切换日期、锁定活动、预览并接受或拒绝提案。浏览器通过 IndexedDB 保存行程，刷新后可恢复。

## 启动后端

后端构建目标为 Java 17。需要 Maven 及本地 MySQL。数据库账号和密码通过 `MYSQL_USER`、`MYSQL_PASSWORD` 配置。建库、启动和目录维护权限说明见[后端 README](./backend/README.md)。

```powershell
mvn -f backend/pom.xml spring-boot:run
```

默认地址为 `http://127.0.0.1:8080`，可通过 `/api/v1/places` 检查接口。有别于浏览器中的独立演示，后端演示模式从数据库读取地点和文化数据，响应保留 `DEMO_DATA` 标识。

## 部署

对外部署与验收步骤见[部署说明](./deploy/README.md)。本地 IDE 启动方式见[后端 README](./backend/README.md)。

## 前后端联调

前端按[接口联调约定](./桂途API接口与联调约定.md)调用同源的 `/api/v1` 路径。启动 Spring Boot 后，在根目录新建 `.env.local` 并重启前端开发服务。

```dotenv
NEXT_PUBLIC_GUILINGO_API_MODE=live
GUILINGO_API_ORIGIN=http://127.0.0.1:8080
```

这里的 `live` 让前端调用后端路由。天气、路线和模型是否使用真实服务取决于后端当前的实现与配置。

当前工作台使用路线示意底图。后端支持高德天气和真实路线，启用方式见[高德联调](./backend/README.md#高德联调)。地点和文化由后端目录维护。DeepSeek 和高德 Web 服务凭据均在服务端配置。

### Agent 提前联调

Agent 通过现有的行程生成和重规划接口提供服务。按上文设置前端 API 模式后，在启动 Spring Boot 的 PowerShell 中开启无密钥联调模式。

```powershell
$env:GUILINGO_AGENT_MODE = "mock"
mvn -f backend/pom.xml spring-boot:run
```

先输入「两人从桂林站出发，想去象鼻山」查看日期补问。再输入「2026-12-05 从桂林站出发，两人玩两天，游览象鼻山和阳朔西街，预算800元」。生成后选中第二天，提交阳朔的天气变化事件。演示天气为小雨，新建数据库中的演示目录包含可替换西街的室内候选「徐悲鸿故居」。已初始化的数据库可通过目录维护接口添加室内样例。

要使用真实模型，在服务端设置 `GUILINGO_AGENT_MODE=deepseek`、`DEEPSEEK_API_KEY`，可选用 `DEEPSEEK_MODEL` 指定模型，默认 `deepseek-flash`。默认模式 `auto` 在配置密钥后启用 DeepSeek，否则使用原有固定示例。使用演示天气、路线等数据时，工作台继续显示「演示数据」。

具体分工、测试场景和切换条件见[前后端对接与开发规范](./桂途前后端对接与开发规范.md#7-联调顺序与验收)。

```powershell
npm run typecheck
npm run build
mvn -f backend/pom.xml test
```

视觉稿、图片署名和候选素材见[设计说明](./design/README.md)。
