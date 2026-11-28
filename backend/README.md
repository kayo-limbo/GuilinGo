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

## 测试

```powershell
mvn -f backend/pom.xml test
```
