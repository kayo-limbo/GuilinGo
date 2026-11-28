# 桂途后端（Spring Boot + MySQL）

后端使用 Java 17、Spring Boot 和 MySQL，默认监听 `http://127.0.0.1:8080`。前端启动与代理配置见[项目 README](../README.md)，接口字段见[API 接口与联调约定](../桂途API接口与联调约定.md)。

## 在 IntelliJ IDEA 里运行

1. 安装 JDK 17 和 Maven。
2. 用 IntelliJ IDEA 导入仓库中的 `backend/pom.xml`。
3. 在正在运行的 MySQL 里建库：

```sql
CREATE DATABASE IF NOT EXISTS guilingo DEFAULT CHARACTER SET utf8mb4;
```

4. 在 IDEA 运行配置中设置 `MYSQL_USER` 和 `MYSQL_PASSWORD`。
5. 运行 `com.guilingo.GuilinGoApplication`。
6. 浏览器打开 `http://localhost:8080/api/v1/places`。第一次启动会把样例地点和文化写入 MySQL。

账号在 `users` 和 `sessions`。密码用 BCrypt 保存，接口不返回密码。地点和文化在 `places`、`culture_entries`。登录后可以把行程快照存进 `saved_trips`。生成、编辑、重规划仍然不强制登录，前端也可以继续把当前行程放在浏览器里。

## 共享目录维护

地点和文化的新增、修改、删除仅对已登录的目录维护者开放。注册账号默认无此权限。由数据库管理员核对账号后授予权限，收回权限时将该值设为 `FALSE`。

```sql
UPDATE users SET catalog_editor = TRUE WHERE id = '<已核验的账号 ID>';
```

## 正式地点目录

设为 `GUILINGO_DATA_MODE=live` 时启用正式目录。高德点位使用 GCJ-02 坐标，象鼻山选游客中心、桂林站选出站口、王城选售票处作为接驳锚点。桂林博物馆及阳朔徐悲鸿故居列为室内候选。票价、营业或预约信息会变化，未取得可靠资料的金额保持未知，行程开放状态需以场馆当天公示为准。

正式目录沿用旧地点 ID，在空库或首次升级样例目录时导入。已录入正式来源的维护记录，以及正式目录中日后的删除，都会保留。以生产数据库启动前备份，若需要更换数据库地址可配置 `MYSQL_URL`。

## 高德联调

高德天气和路线默认使用演示数据。在本地 PowerShell 或 IDEA 的后端启动配置中设置以下服务端变量，即可切换到高德 Web 服务。地点和文化仍通过项目目录维护。正式联调应核对目录里的 GCJ-02 坐标，并更新样例资料的来源。

```dotenv
GUILINGO_DATA_MODE=live
AMAP_WEB_SERVICE_KEY=
GUILINGO_AGENT_MODE=deepseek
DEEPSEEK_API_KEY=
DEEPSEEK_MODEL=deepseek-flash
```

填写高德 Web 服务类型的 Key 后重启后端。高德天气仅覆盖供应商返回的预报日期，未覆盖时仍可生成行程并标注待确认。天气重规划需要对应日期的预报。步行、驾车和公交使用高德路线，混合交通优先查公交，再尝试步行。公交报价只有在供应商返回有效费用时才纳入预算。缺失路段和价格以待确认返回。

开发时可把 `GUILINGO_DATA_MODE` 恢复为 `mock`，保留 DeepSeek 配置进行模拟工具联调。

## 测试

```powershell
mvn -f backend/pom.xml test
```
