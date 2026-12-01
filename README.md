# FlowDesk

FlowDesk 是一个小型的企业 IT 服务台（IT service desk）单模块项目，定位为便于阅读的 Java 后端求职展示项目。它采用明确的 controller、service、mapper、entity 分层；没有使用工作流引擎或微服务。Redis 用于 JWT 登出黑名单，不用于无依据的工单缓存。

## 技术栈与目录结构

- 语言/API 目标为 Java 17；本机已在 JDK 21 上验证。
- Spring Boot 4.2.0、Spring MVC、Security、Validation、Spring Data Redis。
- MyBatis-Plus 3.5.18、MySQL 8、Flyway、JWT（jjwt 0.12.6）、springdoc OpenAPI。
- `src/main/java/.../auth`：登录、JWT 解析、当前用户安全上下文。
- `.../ticket`：工单接口、状态规则、事务化的历史记录、定时 SLA 扫描。
- `.../category`、`.../user`：分类与管理员工（administrator）相关接口。
- `src/main/resources/db/migration`：带版本号的 MySQL 表结构。

## 工单状态图

```mermaid
stateDiagram-v2
    [*] --> NEW: 员工创建
    NEW --> ASSIGNED: 主管派单
    NEW --> CANCELLED: 申请人/管理员取消
    ASSIGNED --> ACCEPTED: 被指派工程师接单
    ASSIGNED --> CANCELLED: 申请人/管理员取消
    ACCEPTED --> IN_PROGRESS: 被指派工程师开始处理
    ACCEPTED --> ASSIGNED: 主管转派
    ACCEPTED --> CANCELLED: 申请人/管理员取消
    IN_PROGRESS --> WAITING_FOR_REQUESTER: 工程师请求补充信息
    IN_PROGRESS --> RESOLVED: 工程师解决
    IN_PROGRESS --> ASSIGNED: 主管转派
    IN_PROGRESS --> CANCELLED: 申请人/管理员取消
    WAITING_FOR_REQUESTER --> IN_PROGRESS: 申请人补充信息
    WAITING_FOR_REQUESTER --> ASSIGNED: 主管转派
    WAITING_FOR_REQUESTER --> CANCELLED: 申请人/管理员取消
    RESOLVED --> CLOSED: 申请人确认
    RESOLVED --> IN_PROGRESS: 申请人重新打开
    CLOSED --> IN_PROGRESS: 申请人重新打开
```

所有操作都必须带上工单当前的 `version`。版本号过期会返回 `409 CONFLICT`。操作者身份只由 service 层根据 Spring Security 判定，并校验角色、归属/部门范围以及状态流转是否合法。工单更新与历史记录插入在同一个事务中完成。SLA 扫描通过条件更新重新读取候选工单、递增 `version`，并写入唯一的 `(ticket_id, event_key)` 事件。

## 本地启动

导入/构建本项目请使用 IDEA 自带的 Maven 3（Bundled Maven 3）。不要在此过程中使用或修改仓库中已提交的 Maven Wrapper 版本。JDK 21 可以运行 Maven，而编译器仍然以 Java 17 为目标。

1. 在 PowerShell 中为当前会话设置凭据。请使用适合本机的取值，不要提交到仓库：

   ```powershell
   $env:DB_PASSWORD = '<your-local-mysql-password>'
   $env:MYSQL_ROOT_PASSWORD = '<your-local-mysql-root-password>'
   $env:JWT_SECRET = '<base64-encoded-random-key-at-least-32-bytes>'
   ```

   使用 JDK 21 生成 JWT 密钥：

   ```powershell
   $bytes = [byte[]]::new(32)
   [Security.Cryptography.RandomNumberGenerator]::Fill($bytes)
   [Convert]::ToBase64String($bytes)
   ```

2. 启动本地 MySQL 8 与 Redis：

   ```powershell
   docker compose up -d
   ```

   Compose 中的 MySQL 服务会使用 `DB_PASSWORD` 创建数据库 `flowdesk` 和用户 `flowdesk`。它映射到宿主机 `localhost:3307`，避免与本机已安装且占用 `3306` 的 MySQL 冲突；容器内部仍监听 `3306`。应用从 Windows 本机启动时，启动前设置 `$env:DB_URL = 'jdbc:mysql://localhost:3307/flowdesk?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai'`。如果使用本机已安装的 MySQL，则使用它的端口（通常为 `3306`），并按需设置 `DB_URL`、`DB_USERNAME`、`DB_PASSWORD`。Redis 运行在 `localhost:6379`，认证需要访问其中的 JWT 黑名单。

3. 在 `flowdesk/` 目录下以 `dev` profile 启动应用。例如使用 IDEA 自带的 Maven 可执行文件：

   ```powershell
   $env:SPRING_PROFILES_ACTIVE = 'dev'
   & 'E:\work\java\IntelliJ IDEA 2025.2.4\plugins\maven\lib\maven3\bin\mvn.cmd' spring-boot:run
   ```

   也可以在 IDEA 运行配置中配置相同的 profile 以及 `DB_*`/`JWT_SECRET` 环境变量。Flyway 会在启动时应用表结构。生产 profile 不会创建示例用户。

## 开发账号

只有 `dev` profile 会初始化下列本地演示账号，密码统一为 `FlowDeskDev123!`：

| 用户名 | 角色 |
| --- | --- |
| `employee.demo` | EMPLOYEE |
| `agent.demo` | AGENT |
| `supervisor.demo` | SUPERVISOR |
| `admin.demo` | ADMIN |

不要在本机演示之外的场景复用该示例密码。种子密码使用 BCrypt 存储。

## 接口

- 登录：`POST /api/auth/login`，请求体为 `{"username":"employee.demo","password":"FlowDeskDev123!"}`。登出：已认证请求 `POST /api/auth/logout`。
- 将返回的 token 以 `Authorization: Bearer <accessToken>` 形式携带。
- JWT 含随机 `jti` 与过期时间。登出只将 `jti` 写入 `flowdesk:auth:blacklist:<jti>`，Redis TTL 不超过 token 剩余有效期，不存储 token 明文；已注销 token 返回统一 `401 TOKEN_REVOKED`。
- OpenAPI UI：`http://localhost:8080/swagger-ui.html`；schema：`/v3/api-docs`。
- 主要路由：`/api/tickets`、`/api/tickets/{id}`、`/api/tickets/{id}/history`；操作类路由包括 `/assign`、`/accept`、`/start`、`/request-information`、`/supplement`、`/resolve`、`/close`、`/reopen`、`/cancel`、`/transfer`、`/escalate`。
- 分类路由：`GET/POST /api/categories`、`DELETE /api/categories/{id}`。用户管理：`GET/POST /api/users`。
- 工单操作请求体需要包含当前 `version`；派单/转派还需要 `assigneeId`；备注可选。
- 错误响应格式为 `{timestamp,status,code,message,path}`。校验失败为 `400`，未认证或已注销为 `401`，越权范围为 `403`，资源不存在为 `404`，版本过期为 `409`。Redis 黑名单检查不可用时 fail-closed 拒绝认证并返回 `503 AUTHENTICATION_UNAVAILABLE`；登出写黑名单失败也返回 503，客户端应在 Redis 恢复后重试。

## 测试

在 `flowdesk/` 目录下使用 IDEA 自带的 Maven 3 运行：

```powershell
& 'E:\work\java\IntelliJ IDEA 2025.2.4\plugins\maven\lib\maven3\bin\mvn.cmd' clean test
```

测试使用独立的 H2（MySQL 兼容模式）数据库，并以 Redis mock 验证黑名单逻辑，不需要 Docker 或外部 MySQL/Redis。覆盖角色数据范围、认证与校验、登出与 Redis 故障、完整生命周期历史、历史插入失败时的事务回滚、并发乐观更新，以及 SLA 重复扫描幂等。请以本次交付验证结果为准；MySQL/Flyway 启动与 Docker Compose 未由测试覆盖。

## 设计边界

- SLA 目标只是按优先级设定的简单耗时阈值；没有建模工作日历与节假日。
- 默认每分钟执行一次进程内定时扫描。对于这个单实例的第一版已足够；不包含持久化的分布式调度器。
- SLA 升级会把优先级改为 `CRITICAL` 并写入一条 `INITIAL_OVERDUE` 事件。未实现邮件/聊天通知与可配置的升级策略。
- JWT 默认 8 小时过期。过滤器读取当前用户记录，因此禁用用户以及角色/部门变更能够生效；登出通过 Redis `jti` 黑名单立即吊销 token。Redis 不可用时采用 fail-closed（拒绝认证并返回 503），因此 Redis 故障期间已认证 API 不可用。
- 用户管理只支持创建与列表查询。编辑/删除用户、部门管理接口、附件以及前端不在本版本范围内。
