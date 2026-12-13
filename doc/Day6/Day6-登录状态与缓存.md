# Day 6：搭建 `mall-admin` 最小骨架、Redis 缓存与 Sa-Token 登录状态

预计 8 小时（周末 480 分钟）。今天新增独立服务模块 **`mall-admin`**（端口 `8080`），并正式接入 **Redis**。今天**不接入** Nacos、Feign 和 Gateway（全部留给 Day 7）。

核心知识：**理解为什么业务缓存（`UmsAdminCacheService`）与登录会话（Sa-Token Session）都放在 Redis 里但职责不同；掌握「读时回填缓存、写时主动删缓存」的一致性基本套路。**

---

## 一、今天的达成目标（验收标准）

今天结束时，需同时满足「运行有证据 + 能口头解释 + 做过失败实验」：

1. **MBG 生成模型就绪**：在 `mall-mbg` 生成（或参考复用）今天所需的 `PmsBrand`、`UmsAdmin` 等表模型与 Mapper，且不破坏 Day 3–4 手写的 `BrandMapper`。
2. **`mall-admin` 最小骨架启动**：端口 `8080` 独立启动，连上学习库 MySQL 与 Redis；先迁移品牌查询/新增接口（`PmsBrandController` / `PmsBrandServiceImpl`），确认 `mall-admin → mall-common → mall-mbg` 链路跑通。
3. **Redis 序列化与服务封装可用**：放开 `mall-common/pom.xml` 中注释掉的 `spring-boot-starter-data-redis`，实现 `BaseRedisConfig`、`RedisService` / `RedisServiceImpl`（核心 `get`、`set`、`del`、`expire`），并在 `mall-admin` 通过 `RedisConfig extends BaseRedisConfig` 激活。
4. **管理员登录与 Sa-Token 会话生效**：基于学习库种子账号实现 `UmsAdminController#login`、`info`、`logout`、`update` 核心路径；正确密码返回 `token` + `tokenHead`，错误密码被拦截。
5. **Redis 会话与业务缓存失效可观测**：
   - 在 Redis 客户端查到 Sa-Token 生成的 Token/Session Key 及其 **TTL**；
   - 在 Redis 客户端查到 `mall-swarm:ums:admin:{id}` 业务缓存，验证二次查询不查 MySQL、更新用户信息后缓存 Key 被删除。

---

## 二、需要新建或修改的文件清单

路径相对于 `/Volumes/MyDisk/mall-swarm_study`（参考源码位于 `/Volumes/MyDisk/mall-swarm`）：

| 模块 / 文件 | 今天的改动 |
|---|---|
| `pom.xml`（根） | `<modules>` 中加入 `<module>mall-admin</module>` |
| `mall-mbg/...` | 配置并运行 MBG（注意 Mac 下把 `generatorConfig.xml` 的反斜杠 `\` 改为 `/`），生成 `pms_brand`、`ums_admin` 等所需 Model/Example/Mapper/XML |
| `mall-common/pom.xml` | 取消 `spring-boot-starter-data-redis` 的注释；按需补充 `hutool-all`（或 `cn.hutool` BCrypt/StrUtil，核对根 pom） |
| `mall-common/.../common/constant/AuthConstant.java` | 新建，先写今天用到的 `ADMIN_CLIENT_ID`、`STP_ADMIN_INFO` 等常量 |
| `mall-common/.../common/dto/UserDto.java` | 新建，存入 Sa-Token Session 的精简登录用户信息 |
| `mall-common/.../common/service/RedisService.java` & `impl/RedisServiceImpl.java` | 新建，先亲手实现 `set`、`get`、`del`、`expire`、`getExpire` 等今天用到的方法 |
| `mall-common/.../common/config/BaseRedisConfig.java` | 新建，配置 `RedisTemplate` 的 String Key + Jackson JSON Value 序列化器，并通过 `@Bean` 注册 `RedisService`（注意此类**不加** `@Configuration`） |
| `mall-admin/pom.xml` | 新建，仅引入今天必需依赖：`mall-mbg`、`mall-common`、`spring-boot-starter-data-redis`、`commons-pool2`、`sa-token-spring-boot3-starter`、`sa-token-redis-jackson`、`sa-token-jwt`（暂不引 Nacos / OpenFeign / OSS / MinIO） |
| `mall-admin/src/main/resources/application.yml` | 新建，配置 `8080` 端口、MySQL、Redis、`mybatis.mapper-locations`、`redis.database/key/expire`、`sa-token`（暂不配 `profiles.active: dev` 导入 Nacos） |
| `mall-admin/.../MallAdminApplication.java` | 新建启动类 |
| `mall-admin/.../config/MyBatisConfig.java` & `RedisConfig.java` | `@MapperScan` 扫描 Mapper；`@Configuration public class RedisConfig extends BaseRedisConfig` 激活 Redis |
| `mall-admin/.../controller/PmsBrandController.java` & `service/.../PmsBrandServiceImpl.java` | 迁移品牌列表/分页/详情/新增接口作为骨架验证 |
| `mall-admin/.../dto/UmsAdminLoginParam.java` | 新建登录 DTO（`username`、`password` 加 `@NotEmpty` / `@NotBlank`） |
| `mall-admin/.../service/UmsAdminCacheService.java` & `impl/UmsAdminCacheServiceImpl.java` | 新建，实现 `getAdmin`、`setAdmin`、`delAdmin` |
| `mall-admin/.../service/UmsAdminService.java` & `impl/UmsAdminServiceImpl.java` | 新建，先聚焦 `getAdminByUsername`、`login`、`getCurrentAdmin`、`update`、`logout`（登录日志、完整角色分配 CRUD 可先精简或延后） |
| `mall-admin/.../controller/UmsAdminController.java` | 新建，暴露 `/admin/login`、`/admin/info`、`/admin/logout`、`/admin/update/{id}` |
| `doc/Day6/Day6-学习记录.md` | 记录请求/响应、Redis 实际 Key 与 TTL、缓存命中与失效 SQL 日志 |

---

## 三、按顺序推进（480 分钟时间安排）

### 1. 复习与环境检查（30 分钟）
1. 确认 Day 5 的 `ConstraintViolationException` 全局拦截、同值更新与分页实验已收尾。
2. 确认本机或学习环境的 **Redis（6379）** 可连接（用 `redis-cli ping` 或客户端工具测试），并查看学习库 `ums_admin` 表中现有的种子管理员账号与 BCrypt 密码密文。

### 2. 拆业务与读参考源码（60 分钟）
重点对照阅读参考仓库 `/Volumes/MyDisk/mall-swarm`：
- `mall-common`：`BaseRedisConfig.java`（思考：为什么 `BaseRedisConfig` 上没有 `@Configuration`，而要让 `mall-admin` 的 `RedisConfig` 去继承它？`objectMapper.activateDefaultTyping(...)` 不加会发生什么？）
- `mall-admin`：`UmsAdminController#login`、`UmsAdminServiceImpl#login` / `getCurrentAdmin` / `update` / `logout`、`UmsAdminCacheServiceImpl`、`application.yml` 中的 `sa-token` 配置段。
- 自己画一张小流程图：
  - `/admin/login`：查库 → `BCrypt.checkpw` → `StpUtil.login(admin.getId())` → `StpUtil.getSession().set(...)` → 返回 `token`
  - `/admin/info`：从 Header `Authorization: Bearer <token>` 识别会话 → `StpUtil.getSession()` 拿 `UserDto` → 先查 `adminCacheService.getAdmin(id)` → 未命中再查 MySQL 并 `setAdmin`

### 3. 分段手敲实现（240 分钟）

1. **阶段 A：准备 `mall-mbg` 模型（45 分钟）**  
   阅读 `mall-mbg` 的 `Generator.java` 与 `generatorConfig.xml`，修正 Mac 路径分隔符后生成表模型（或在记录中注明复用的生成类），确保手写的 `BrandMapper.xml` 未被覆盖。
2. **阶段 B：搭建 `mall-admin` 最小骨架 + 品牌迁移（55 分钟）**  
   建 `mall-admin` 模块与本地精简版 `application.yml`（先不引 Nacos），写 `MallAdminApplication` 和 `MyBatisConfig`，迁移品牌分页与查询接口并启动 `8080` 验证。
3. **阶段 C：打通 Redis 配置与 `RedisService`（60 分钟）**  
   在 `mall-common` 打开 Redis 依赖，手敲 `BaseRedisConfig` 与 `RedisServiceImpl`（`set/get/del/expire`），在 `mall-admin` 加 `RedisConfig` 激活。启动确认连接无报错。
4. **阶段 D：Sa-Token 登录与管理员缓存（80 分钟）**  
   手敲 `AuthConstant`、`UserDto`、`UmsAdminLoginParam`、`UmsAdminCacheServiceImpl`、`UmsAdminServiceImpl` 核心登录/查询/更新/登出方法及 `UmsAdminController`。  
   > 提示：Day 6 还未做网关鉴权，在单服务调试 `/admin/info` 时，留意如果不带 token 或 token 无效时 `StpUtil.getSession()` 会抛出什么异常（`NotLoginException`），观察是否需要在异常实验里记录或处理。

### 4. 联调与必做实验（90 分钟）

依次完成并记录以下 4 组实验（缺一不可）：

1. **密码校验实验**：用学习库种子账号分别测「正确密码」「错误密码」「不存在账号」，记录返回 JSON 与业务码；若种子库密码明文未知，可先写个最小单元测试或临时用 `BCrypt.hashpw("123456")` 生成密文更新一条自己的测试管理员账号。
2. **Redis 会话与 TTL 实验**：登录拿到 `token` 后，去 Redis 查看 Sa-Token 写入了哪几个 Key（Token 映射 Key 与 Session Key），查看它们的 Value 结构与 TTL（对照 `sa-token.timeout: 604800`）；接着调用 `/admin/logout`（或手动删掉 Redis Key），再用原 `token` 访问 `/admin/info`，记录现象。
3. **业务缓存命中与失效实验**：
   - 第一次调 `/admin/info`：观察控制台打印 `ums_admin` 的 `SELECT` SQL，同时 Redis 出现 `mall-swarm:ums:admin:{id}`；
   - 第二次调 `/admin/info`：观察控制台**不再**打印 `ums_admin` 的 `SELECT` SQL；
   - 调用 `/admin/update/{id}` 修改昵称或邮箱：观察 Redis 中 `mall-swarm:ums:admin:{id}` **被删除**；第三次调 `/admin/info` 重新查库并写入新缓存。
4. **未带 Token 访问受保护接口实验**：不传 `Authorization` 请求头或传伪造 token 访问 `/admin/info`，观察控制台抛出的 Sa-Token 异常类型与接口响应。

### 5. 归档与自检（60 分钟）
整理 `doc/Day6/Day6-学习记录.md`，提交 Git，并尝试不看代码口头回答：
1. 为什么 `BaseRedisConfig` 不加 `@Configuration`？
2. Redis 里 Sa-Token 的 Session 和 `mall-swarm:ums:admin:{id}` 分别存了什么，为什么有了 Session 还要有 `UmsAdminCacheService`？
3. `update` 用户信息时，项目里采用的是“更新数据库后直接 `setAdmin`”还是“更新数据库后 `delAdmin`”？为什么？
