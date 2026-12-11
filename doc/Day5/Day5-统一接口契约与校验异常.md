# Day 5：统一接口契约、参数校验、分页与全局异常处理

预计 3 小时（180 分钟，含 D5 第一次两轮面试检验约 45–50 分钟）。沿用现有练习工程和 8082 端口，今天不新增独立启动服务或中间件。

核心知识：**HTTP 状态码与业务返回码（`CommonResult.code`）是两层概念；通过 `DTO 校验 + 自定义业务异常 + 全局异常处理器`，把分散在 Controller 里的 `if/ResponseEntity` 收口到统一契约。**

> 提示：D5 是前 5 天的关键检查点。完成后应能不看参考代码，独立写出一条带参数校验、统一返回和分页的数据库 CRUD 接口。

## 今天的重点与范围

- 打通 `mall-demo` 对 `mall-common` 的依赖，理解公共模块如何被业务模块复用。
- 亲手实现 `CommonResult`、`ResultCode`、`IErrorCode`、`CommonPage`（PageHelper 版本）。
- 亲手实现 `ApiException`、`Asserts`、`GlobalExceptionHandler`，替换掉 Day 4 中分散的 `ResponseEntity.badRequest()` / `notFound()`。
- 用 Jakarta Bean Validation（`@Validated` + `@NotBlank`）接管 DTO 参数校验。
- 接入 `PageHelper` 实现真实 SQL 分页，通过 SQL 日志验证 `COUNT` 与 `LIMIT`。
- 顺手补完 Day 4 遗留的「同值更新」小实验，并完成 **D5 第一次两轮面试检验**。

## 需要新建或修改什么

路径相对于 `/Volumes/MyDisk/mall-swarm_study`：

| 文件 | 今天的改动 |
|---|---|
| `mall-demo/pom.xml` | 新增 `mall-common` 与 `pagehelper-spring-boot-starter` 依赖 |
| `mall-common/.../common/api/IErrorCode.java` | 新建，定义错误码接口（`getCode`、`getMessage`） |
| `mall-common/.../common/api/ResultCode.java` | 新建，枚举常用操作码（`SUCCESS`、`FAILED`、`VALIDATE_FAILED` 等） |
| `mall-common/.../common/api/CommonResult.java` | 新建，先写今天用到的 `success`、`failed`、`validateFailed` |
| `mall-common/.../common/api/CommonPage.java` | 新建，先写 `restPage(List<T> list)` 封装 `PageInfo` |
| `mall-common/.../common/exception/ApiException.java` | 新建，自定义运行时异常 |
| `mall-common/.../common/exception/Asserts.java` | 新建，断言工具类，简化抛出 `ApiException` |
| `mall-common/.../common/exception/GlobalExceptionHandler.java` | 新建，`@ControllerAdvice` 统一拦截 `ApiException` 与校验异常 |
| `mall-demo/.../dto/CreateBrandRequest.java` | 补充 `@NotBlank` 等校验注解 |
| `mall-demo/.../dto/UpdateBrandRequest.java` | 若仍未启用或沿用 `CreateBrandRequest`，统一加上 `@NotBlank` |
| `mall-demo/.../service/BrandService.java` & `BrandServiceImpl.java` | 新增 `listBrand(Integer pageNum, Integer pageSize)`，调用 `PageHelper.startPage` |
| `mall-demo/.../controller/BrandController.java` | 参数加 `@Validated`，返回值统一为 `CommonResult<...>`；新增 `GET /brand/list` |
| `doc/Day5/Day5-学习记录.md` | 记录请求/响应、SQL 分页日志、异常实验与同值更新实验结论 |

表中 Java 路径的 `...` 代表 `src/main/java/com/macro/mall`。参考文件位于 `/Volumes/MyDisk/mall-swarm/mall-common` 和 `/Volumes/MyDisk/mall-swarm/mall-demo`。

## 接口契约变化

今天起，业务接口不再直接裸返回 `Brand`、`List<Brand>` 或 `ResponseEntity`，而是统一包装为 `CommonResult<T>`：

| 接口 | 行为 | 预期返回（`CommonResult`） |
|---|---|---|
| `GET /brand/list?pageNum=1&pageSize=3` | 分页查询品牌 | `code=200`，`data` 含 `pageNum/pageSize/totalPage/total/list` |
| `GET /brand/listAll` | 保留全量/关键字查询 | `code=200`，`data` 为 `List<Brand>` |
| `GET /brand/{id}` | 按 ID 查询 | 存在 `code=200`；不存在时抛出 `ApiException` 或返回明确失败码 |
| `POST /brand/create` | 新增品牌（校验 `name` 非空） | 校验失败进入全局异常处理（`code=404`）；成功 `code=200` |
| `POST /brand/update/{id}` | 更新品牌（校验 `name` 非空） | 不存在或更新异常由统一异常/失败码处理 |
| `POST /brand/delete/{id}` | 删除品牌 | 成功 `code=200`；不存在时抛出 `ApiException` |

## 按顺序推进（180 分钟）

### 1. 回顾与补测 Day 4 遗留（15 分钟）

1. 先用自己创建的一个测试品牌，执行一次**同值更新**：先 `GET /brand/{id}` 确认当前 `name`，再用完全相同的 `name` 调用 `POST /brand/update/{id}`。
2. 观察控制台 SQL 日志中 `UPDATE` 的影响行数与接口实际返回，把真实结果记入学习记录（不凭直觉猜）。

### 2. 阅读参考代码（25 分钟）

对照阅读 `/Volumes/MyDisk/mall-swarm` 中以下文件（只看今天要用的部分）：
- `mall-common`：`IErrorCode`、`ResultCode`、`CommonResult`、`CommonPage`、`ApiException`、`Asserts`、`GlobalExceptionHandler`
- `mall-demo`：`DemoController#listBrand`、`DemoServiceImpl#listBrand`

重点留意：
- 为什么 `ResultCode.VALIDATE_FAILED` 的 `code` 是 `404` 而不是 `400`？
- `GlobalExceptionHandler` 上用了 `@ControllerAdvice` + `@ResponseBody`，为什么返回 JSON 时 HTTP 状态码默认是 `200`？
- `MallDemoApplication` 在 `com.macro.mall` 包下，为什么不用额外配置就能扫描到 `com.macro.mall.common.exception.GlobalExceptionHandler`？

### 3. 手敲与改造（65 分钟）

1. **配置依赖（10 分钟）**：在 `mall-demo/pom.xml` 中添加 `mall-common` 和 `pagehelper-spring-boot-starter`（根 `pom.xml` 已管理版本，无需重复写版本号），运行 `mvn -pl mall-demo -am compile` 确认编译通过。
2. **统一返回与异常体系（25 分钟）**：在 `mall-common` 手敲 `IErrorCode`、`ResultCode`、`CommonResult`、`ApiException`、`Asserts`、`GlobalExceptionHandler`。先写今天用到的核心方法，不照抄暂未用到的重载。
3. **DTO 校验与 Controller 改造（15 分钟）**：在品牌 DTO 的 `name` 上加 `@NotBlank(message = "品牌名称不能为空")`，Controller 参数加 `@Validated`，删除手工 `StringUtils.isBlank` 判空；返回类型改为 `CommonResult<...>`，用 `Asserts.fail(...)` 替代原来的 `ResponseEntity` 错误分支。
4. **PageHelper 分页（15 分钟）**：在 `mall-common` 补齐 `CommonPage.restPage(List<T>)`，在 `BrandServiceImpl` 新增 `listBrand(Integer pageNum, Integer pageSize)`（先调 `PageHelper.startPage(pageNum, pageSize)` 再查列表），在 `BrandController` 暴露 `GET /brand/list`。

### 4. 异常与分页实验（25 分钟）

启动 `MallDemoApplication`，依次做下面 3 组实验，记录 **HTTP 状态码**、**JSON `code`/`message`** 和 **SQL 日志**：

1. **非法输入实验**：`POST /brand/create` 传入 `{"name": ""}` 或 `{"name": "   "}` 或 `{}`，确认被 `GlobalExceptionHandler` 的 `MethodArgumentNotValidException` 拦截，观察返回的 `code` 与 `message`。
2. **业务异常实验**：调用不存在的 ID 进行查询/更新/删除，确认 `Asserts.fail(...)` 抛出 `ApiException` 并被全局异常处理器捕获。
3. **真实分页实验**：请求 `GET /brand/list?pageNum=1&pageSize=3` 和 `pageNum=2&pageSize=3`，对照控制台 SQL 日志确认是否生成了 `COUNT` 查询和 `LIMIT` 子句，核对 `total`、`totalPage` 与返回 `list` 长度是否一致。

> 思考实验（选做）：如果把 `PageHelper.startPage(...)` 放到 `BrandMapper` 查询之后，或者中间多插了一条无关查询，会发生什么？

### 5. D5 第一次两轮面试检验 + 记录（50 分钟）

完成代码和实验后，告诉我你已准备好，我们按 `学习计划-20天.md` 的检查点规则进行 **D5 两轮面试检验**（基础机制、规则优先级、场景排查、真实代码陷阱），并将结果归档到 `学习检验-Day5.md`。
