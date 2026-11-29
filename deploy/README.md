# 桂途部署与验收

使用 Docker Compose 在一台具备公网入口的主机运行 Next.js、Spring Boot、MySQL 和 Caddy。也可先用同一套配置在本机验收。MySQL 和 Spring Boot 只接入 Compose 内网。

## 启动

1. 把 `deploy/.env.example` 复制为 `deploy/.env`。填写 MySQL 管理密码、独立的应用数据库密码、DeepSeek Key 和高德 **Web 服务** Key。密钥文件已由 Git 忽略。
2. 本地使用 `GUILINGO_SITE_ADDRESS=http://localhost`。对外发布时填实际域名，先把 DNS 指向主机并开放 80 和 443 端口，由 Caddy 申请和续期证书。
3. 在仓库根目录执行：

```powershell
docker compose --env-file deploy/.env -f deploy/compose.yaml config --quiet
docker compose --env-file deploy/.env -f deploy/compose.yaml up -d --build
docker compose --env-file deploy/.env -f deploy/compose.yaml ps
```

浏览器通过同源 `/api/v1` 访问后端。本地默认站点是 `http://localhost`。工作台使用路线示意底图和后端返回的真实轨迹。

## Render 新加坡 + TiDB Cloud Starter

此方案用一个 Render Free Docker Web Service 运行前后端。数据库使用 TiDB 的 MySQL 兼容模式，原有 Docker Compose 仍可用于自托管 MySQL 8.0。

1. 在 TiDB Cloud 创建新加坡的 **Starter / MySQL Compatible** 实例，消费上限设为 0，创建空库 `guilingo`。
2. 在 Render 导入本仓库的 [Blueprint](../render.yaml)，确认服务方案为 **Free**。填写 TiDB 控制台提供的主机、端口和完整用户名，并配置五个环境变量。
   - `MYSQL_URL` 使用 `jdbc:mysql://<TiDB 主机>:<端口>/guilingo?sslMode=VERIFY_IDENTITY&connectionTimeZone=Asia/Shanghai`。
   - `MYSQL_USER`、`MYSQL_PASSWORD` 使用 TiDB 连接信息。初始化用户需要在目标库建表。
   - `DEEPSEEK_API_KEY`、`AMAP_WEB_SERVICE_KEY` 使用已有 API Key。把所有这些值填在 Render 控制台。
3. 首次构建后，从 Render 提供的 HTTPS 地址打开首页，确认 `/api/v1/health` 状态为 `ready`。完成注册、登录、保存行程和重启后的回读测试，再用预报范围内的日期验证真实 DeepSeek、高德天气和路线。

Render Free 限制为 512 MB。检查服务日志是否出现内存终止，并用实际规划请求验证两个进程可同时运行。TiDB 的数据库账号和已有 MySQL 存档需要按需另行迁移。

## 发布验收

- 访问 `/api/v1/health`，应返回 `data.status=ready`，并检查 `/api/v1/places`、`/api/v1/culture` 有正式来源。
- 使用落在高德预报范围内的日期生成两日游。验收补问、预算、路线折线和地图标记、文化地点加入、替换、移动、状态推进、延误、预算重规划及提案接受／拒绝。
- 用第二个浏览器会话检查旧提案、重复确认和刷新恢复。用超出预报范围的日期验证待确认提示，记录失败响应的 `requestId`。
- 在发布主机核对供应商额度和网络权限。生产配置对规划与重规划设置了每实例、同一分钟窗口共用的请求上限。调整 `GUILINGO_PLAN_REQUESTS_PER_MINUTE` 后，检查 `429 RATE_LIMITED`。
- 关闭并重启后端，确认数据库中账号和行程仍能读取。从校外网络打开评委链接，在手机上走一遍主流程。
- 准备浏览器独立演示和本地模拟服务。演示数据应一直保留标记。

## 数据与回退

应用首次启动时可使用 `GUILINGO_DDL_AUTO=update` 创建表。已有数据库先备份，在数据库副本运行 [存档列升级](./migrations/001-saved-trip-payload-longtext.sql) 验证后，再升级正式数据库。升级后的存档列可存放带路线轨迹的完整 JSON。结构稳定后可使用 `GUILINGO_DDL_AUTO=validate`。正式目录在空库或首次升级样例目录时导入。升级保留原 ID，覆盖只引用内置演示来源的条目。维护人员的新增、已改成正式来源的条目，以及正式目录中日后的删除，都会保留。

发布新版本前导出 MySQL 备份并保存已发布的镜像版本。回退时用对应版本的镜像和匹配的数据库备份。关闭服务时保留 Compose 的持久卷。
