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

## 前后端联调

前端按[接口联调约定](./桂途API接口与联调约定.md)调用同源的 `/api/v1` 路径。启动 Spring Boot 后，在根目录新建 `.env.local` 并重启前端开发服务。

```dotenv
NEXT_PUBLIC_GUILINGO_API_MODE=live
GUILINGO_API_ORIGIN=http://127.0.0.1:8080
```

这里的 `live` 让前端调用后端路由。天气、路线和模型是否使用真实服务取决于后端当前的实现与配置。

当前工作台使用路线示意底图。实时天气、真实路线和文化内容依赖后端，高德交互底图需单独接入。DeepSeek Key 等服务端凭据由后端配置。

```powershell
npm run typecheck
npm run build
mvn -f backend/pom.xml test
```

视觉稿、图片署名和候选素材见[设计说明](./design/README.md)。
