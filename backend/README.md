# 桂途后端（Spring Boot + MySQL）

这是给后端同学用的工程。接口路径和字段仍按仓库里的《桂途API接口与联调约定》。前端请求 `http://localhost:8080/api/v1/...`。

## 在 IntelliJ IDEA 里运行

1. 使用 JDK 17，本机路径是 `D:\develop\newjava_jdk17`。不要用 JDK 25 编译这个工程。
2. 用 IDEA 打开 `D:\Guidian&HUAWEI\GuilinGo\backend`，导入 Maven 项目 `pom.xml`。
3. 在正在运行的 MySQL 里建库：

```sql
CREATE DATABASE IF NOT EXISTS guilingo DEFAULT CHARACTER SET utf8mb4;
```

4. 如果 root 密码不是 `root`，在 IDEA 运行配置里增加环境变量 `MYSQL_PASSWORD=你的密码`。用户名不是 root 时再加 `MYSQL_USER`。
5. 运行 `com.guilingo.GuilinGoApplication`。
6. 浏览器打开 `http://localhost:8080/api/v1/places`。第一次启动会把样例地点和文化写入 MySQL。

账号在 `users` 和 `sessions`。密码用 BCrypt 保存，接口不返回密码。地点和文化在 `places`、`culture_entries`。登录后可以把行程快照存进 `saved_trips`。生成、编辑、重规划仍然不强制登录，前端也可以继续把当前行程放在浏览器里。

检查命令：

```powershell
$env:JAVA_HOME = "D:\develop\newjava_jdk17"
mvn test
```
