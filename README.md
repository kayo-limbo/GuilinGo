# 桂途 GuilinGo

桂林文旅行程规划与文化探索的 Web 应用。当前前端包含规划首页、行程工作台和文化探索页。

## 本地运行

需要 Node.js 22 或更高版本，使用 npm 管理依赖。

```powershell
npm ci
npm run dev
```

打开 [本地桂途](http://localhost:3000)，点击「查看两日游示例」直接进入工作台。默认使用带「演示数据」标记的固定样例，可查看路线示意、切换日期、锁定活动、预览并接受或拒绝提案。浏览器通过 IndexedDB 保存行程，刷新后可恢复。

## 前后端联调

前端按[接口联调约定](./桂途API接口与联调约定.md)调用同源的 `/api/v1` 路径。真实路由可用后，在 `.env.local` 中配置 `NEXT_PUBLIC_GUILINGO_API_MODE=live` 并重启开发服务。使用独立后端进程时，也可配置 `GUILINGO_API_ORIGIN`，让 Next.js 将同源请求转发到后端。

当前工作台使用路线示意底图。实时天气、真实路线和文化内容依赖后端，高德交互底图需单独接入。DeepSeek Key 等服务端凭据由后端配置。

```powershell
npm run typecheck
npm run build
```

视觉稿、图片署名和候选素材见[设计说明](./design/README.md)。
