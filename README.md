# CustomPanel

完全配置驱动的服务器控制面板，以 MCERP 模块形式运行在 Spigot 1.12.2 上，通过 SOYSHTTPOverMC 的
HTTP-over-MC 通道提供 REST API，菜单、路由与鉴权由 MCERP 中控统一提供。

- 插件版本：`1.0-SNAPSHOT`（`pom.xml` `<version>`，`plugin.yml` 的 `version` 由 Maven 过滤注入）。
- 后端硬依赖（`plugin.yml` `depend: [SOYSHTTPOverMC, MCERP]`）：`pom.xml` 当前声明 `soys.version = 1.5.2`、
  `mcerp.version = 1.5.2`。
- 前端平台契约：`@soys 契约 v6`（`web/src/soys/context.js`）。`erpModuleId` / `erpModuleRoot` 自 SOYS 1.5.0 +
  MCERP 1.5.0 起由契约注入，缺失或为空时子应用直接抛错、不静默兜底；扩展声明页（`/soyshttp pages` 可见）依赖
  SOYS 1.5.2 的 `declarePage` 能力。

## 仓库结构

| 路径 | 说明 |
| --- | --- |
| `src/main/java/com/github/cocosoys/mc/custompanel/` | 后端，按 `entity → vo → service → impl → controller` 分层 |
| `src/main/resources/` | `plugin.yml`、`config.yml`、`language/zh_cn.yml` 与 `dist/`（前端构建产物，随 jar 打包） |
| `web/` | 前端源码（RuoYi-Vue2 + ElementUI 2.15.14 + Vue 2.6.12，wujie 子应用） |
| `docs/硬编码盘点.html` | 硬编码治理清单与各项处置状态（B1–B6 / A4 / C1 / C2 / C9 / D1 / D2） |

前端源码已由子模块并入主仓 `web/`，与后端共享同一套提交历史。旧子模块工作副本
`MCERP-Vue2-example/` 已删除；根 `.gitignore` 仍保留其忽略规则，避免历史残留被误提交。
需要回溯旧目录时，可从 `1aeba91` 之前的提交（如 `080a1e8`）检出。

## 环境要求

- JDK 8、Maven 3.6+（本机实测 `D:\WorkTools\JDK\8` + Maven `3.9.9` 离线构建通过）。
- 前端：本机实测 Node `v22.23.2` / npm `10.9.8`（无需额外 `NODE_OPTIONS`）；Node 16 亦可。
- 后端构建依赖兄弟工程预先构建的 jar（`pom.xml` `system` scope `systemPath` 指向相邻目录）：
  - `../SOYSHTTPOverMC/core/target/SOYSHTTPOverMC-1_12-1.5.2.jar`
  - `../MCERP/target/MCERP-1.5.2.jar`

## 构建

### 后端与单元测试

```powershell
$env:JAVA_HOME='D:\WorkTools\JDK\8'
$env:Path="$env:JAVA_HOME\bin;$env:Path"
$env:MAVEN_OPTS='-Dfile.encoding=UTF-8'
mvn -o test           # 只跑单测
mvn -o clean package  # 跑单测并打 shade 包
```

产物：`target/CustomPanel-1.0-SNAPSHOT.jar`（`pom.xml` 版本为 `1.0-SNAPSHOT`）。

测试为纯 JVM 单元测试（JUnit 4.12 + Mockito 3.12.4，`mockito-inline` 静态 mock `DATA` 门面），不启动
Spigot，也不依赖服务器运行时。当前共 **9 个测试类、54 个用例**（以 `target/surefire-reports/TEST-*.xml`
实测汇总为准：`tests=54 failures=0 errors=0 skipped=0`）：

| 测试类 | 用例数 | 覆盖点 |
| --- | ---: | --- |
| `PanelMenusTest` | 4 | `menus()` 菜单规范：平铺 3 个 C 子菜单（page/action/designer）无同名 dir、`component` 由前缀自动拼接、`permsFrom` 把 record/managed 按钮挂到「页面管理」、按钮权限为 `custompanel-erp:...` 冒号格式 |
| `PanelActionExecutorTest` | 14 | 动作执行引擎：上下文与权威 `operator`/`player`、动作级权限、HTTP SSRF 私网拦截、上游非 2xx 归一 502、命令失败与返回、INTERNAL 路由/凭证/内层权限、URL 占位符 UTF-8 编码（`interpolateUrl`）与命令原样插值区分 |
| `PanelActionInlineTest` | 5 | 内联执行：类型白名单（拒绝 COMMAND）、目标长度/空值、内联 HTTP SSRF 与复用执行引擎 |
| `PanelActionPermissionTest` | 5 | 动作级权限判定：留空放行、无权限拒绝、权限服务不可用/抛异常返回 `null` 由调用方失败关闭 |
| `PanelEventServiceImplTest` | 7 | 事件 `validate`：trigger/inlineType 白名单、inlineType 与 inlineTarget 成对、目标字节上限、actionId 存在性、conditionJson 必须为 JSON 对象 |
| `PanelEventUpdateMergeTest` | 5 | 事件更新 `merge` 语义：`trigger` 非空按全量表单提交覆盖可空字段（可清 null），`trigger` 为空按局部补丁保留原绑定 |
| `PanelLayoutDraftPublishTest` | 8 | 草稿/发布隔离、`limits` 返回枚举与上限、`publishCurrent` 旧版降级、保存阈值校验、`schema.fields` 拍平遗留容器且排除按钮（`fieldsFromConf`） |
| `PanelLayoutServiceImplTest` | 4 | confJson 单源：字段上限、版本唯一、旧 `panel_field` 数据迁移（fieldType→Element tag 映射） |
| `PanelRecordServiceImplTest` | 2 | FREE 模式不变量：拒绝向 MANAGED 页面写入 / 迁移记录 |

打包前建议先跑 `mvn -o test`；`mvn -o clean package` 默认也会执行测试（不要用 `-DskipTests` 跳过验证）。

### 前端构建与三层 dist 同步

仓库不再附带 `scripts/` 目录或 `pre-commit` Git hook（原 `scripts/verify-web-dist.ps1`、
`scripts/hooks/pre-commit`、`scripts/install-git-hooks.ps1` 均已移除）。若本地仓库曾执行过
`git config core.hooksPath scripts/hooks`，先执行一次 `git config --unset core.hooksPath`，
否则提交会因 hooks 目录不存在而报错。

按以下顺序执行（PowerShell，可直接复制运行）：

```powershell
# 1. 构建前端到 web/dist
Set-Location web
npm run build:prod
Set-Location ..

# 2. 镜像同步到 src/main/resources/dist（robocopy 退出码 < 8 即成功，0~7 为正常复制/清理结果）
robocopy web\dist src\main\resources\dist /MIR /NFL /NDL /NJH
$rc = $LASTEXITCODE
if ($rc -ge 8) { throw "robocopy 失败，退出码 $rc" }

# 3. 比对 web/dist 与 src/main/resources/dist 逐文件 SHA256（必须 0 差异）
$src = (Resolve-Path web\dist).Path
$dst = (Resolve-Path src\main\resources\dist).Path
$srcMap = @{}; Get-ChildItem $src -Recurse -File | ForEach-Object { $srcMap[$_.FullName.Substring($src.Length + 1)] = (Get-FileHash $_.FullName -Algorithm SHA256).Hash }
$dstMap = @{}; Get-ChildItem $dst -Recurse -File | ForEach-Object { $dstMap[$_.FullName.Substring($dst.Length + 1)] = (Get-FileHash $_.FullName -Algorithm SHA256).Hash }
$keys = @($srcMap.Keys) + @($dstMap.Keys) | Sort-Object -Unique
$diff = @($keys | Where-Object { -not $srcMap.ContainsKey($_) -or -not $dstMap.ContainsKey($_) -or $srcMap[$_] -ne $dstMap[$_] })
"web/dist=$($srcMap.Count) resources/dist=$($dstMap.Count) SHA_DIFF=$($diff.Count)"
if ($diff.Count -gt 0) { throw "dist SHA256 不一致：$($diff -join ', ')" }

# 4. 打 jar（内含最新 dist）后，回读 jar 内 dist 与 web/dist 做第三次 SHA256 比对
mvn -o clean package
```

`/MIR` 会删除目标目录中源目录不存在的旧哈希产物（包括遗留 `.gz` 文件），确保 `src/main/resources/dist`
与构建产物完全一致。**提交前必须**保证 `web/dist` 与 `src/main/resources/dist` 一致（`src/main/resources/dist`
被 git 跟踪，`web/dist` 被忽略），避免 jar 内页面与源码版本漂移。在 CI 中可用 `git diff --exit-code src/main/resources/dist`
判断同步后是否产生未提交漂移。

## 部署

1. 将 `target/CustomPanel-1.0-SNAPSHOT.jar` 放入服务端 `plugins/`；
2. 确保 `SOYSHTTPOverMC`（建议 1.5.2）与 `MCERP`（1.5.2）已安装并启用（`plugin.yml` 中为硬依赖 `depend`）；
3. 数据表 `panel_page`、`panel_layout`、`panel_event`、`panel_action`、`panel_record` 由 SOYS 数据层自动创建
   （`panel_field` 仅作旧数据迁移来源，P4 起不再写入）；
4. `plugin.yml` 的 `permissions:` 段共声明 **31 个**节点：30 个点号形式 `custompanel-erp.<资源>.<动作>`（全部 `default: op`），
   外加 1 个冒号形式 `"custompanel:erp:menu"`（`default: op`，ERP 菜单权限）。控制器 `@ApiPermission` 写的是冒号形式
   `custompanel-erp:<资源>:<动作>`（共 30 个不同值），两者映射见下文「权限分隔符约定」。

## 配置

插件首次启用时自动释放 `config.yml` 到 `plugins/CustomPanel/config.yml`（源码在 `src/main/resources/config.yml`），
修改后重启服务器或 `/reload confirm` 生效。业务代码读取配置键与默认值统一引用 `config/PanelConfig.java`
（`KEY_*` / `DEFAULT_*` 常量），不在 Service 内散落字符串键名。

| 配置键 | 默认 | 说明 |
| --- | --- | --- |
| `demo-entity.enabled` | `true` | 是否注册内置演示托管实体 `demo-item`（复用 `PanelRecord` 存储，用于验证 MANAGED 链路）。生产环境建议改为 `false`。 |
| `designer.max-fields` | `200` | 单页布局最大控件数（按 `fieldsJson` 数组元素个数计）。 |
| `designer.max-conf-bytes` | `262144`（256 KiB） | 布局 `fieldsJson` 最大 UTF-8 字节数（**只统计 `fieldsJson`，不含 `formConfJson`**）。 |
| `designer.max-inline-target-bytes` | `4096`（4 KiB） | 单条内联目标 `inlineTarget` 模板最大 UTF-8 字节数。 |

上限与枚举下发：前端通过 `GET /panel/layout/limits` 获取 `{maxFields, maxConfBytes, maxInlineTargetBytes, triggers, inlineTypes}`。
后端在 `save`（保存草稿）、`publishCurrent`（一键发布）的 `checkSaveRequest` 中强校验控件数与 `fieldsJson` 字节数，
在事件 `validate` 与 `executeInline` 中强校验 `inlineTarget` 字节数；前端做同阈值预检（`utf8Bytes` 用 `Blob.size` 计算，
与后端 `getBytes(UTF_8).length` 口径一致）。注意旧接口 `PUT /panel/layout/publish/{pageId}` 不重新走 `checkSaveRequest`。

`demo-entity.enabled=false` 时 `/panel/managed/entities` 列表不再包含 `demo-item`，已绑定该实体的页面调用托管端点
会返回「托管实体未注册」。业务插件仍可通过 `CustomPanel.getInstance().registerManagedEntity(handler)` 注册自有托管实体
（幂等，同名覆盖）。

## 命名映射表（B2：同名/近名标识各由哪段代码产生）

本插件同时存在多个相近的字符串，它们**不是同一个东西，也不能互相替换推导**：

| 标识 / 字符串 | 真实值 | 来源（代码位置） | 用途与注意事项 |
| --- | --- | --- | --- |
| Bukkit 插件名（owner） | `CustomPanel` | `src/main/resources/plugin.yml` `name` | 插件目录 `plugins/CustomPanel/`、`plugin.yml` `main` 所属插件、SOYS owner 插件名 |
| ERP 模块标识 `identifier` | `CustomPanel-ERP` | `PanelExpansion.getIdentifier()`（`PanelExpansion.java` L118-120）；契约字段 `erpModuleId` | MCERP `McerpExpansion` 唯一标识，`NameSafe` 输入源；前端 `soysContext.moduleId` |
| ERP 模块路由段 `NameSafe.path(identifier)` / `safeName()` | `custompanelerp` | `MCERP` 骨架对 `identifier` 做 `NameSafe`（去横线等小写规范化） | 与前端本地路由根不同源，不要手写推导 |
| 模块根路由 `erpModuleRoot` | `/custompanelerp` | 契约字段 `erpModuleRoot`（值 = `"/" + NameSafe.path(identifier)`） | 前端 `soysContext.moduleMatchPath`（`context.js` L62）；后端 MCERP `MenuRouteServiceImpl` 合成的侧边栏模块 `path`，前端 `router/menuAdapter.js` 用它匹配/裁剪模块菜单树 |
| 页面 URL 前缀 `pageRoot()` | `/web/plugins/CustomPanel` | `PanelExpansion.pageRoot()`（L202-208，`api.getToolkit().pageFullPrefix(ownerName)`，兜底 `"/web/plugins/" + name`） | 静态资源与页面托管根（磁盘 `plugins/CustomPanel/dist` 优先，回退 jar 内 `dist/`）；`homeUrl()` = `pageRoot() + "/index.html"` |
| 子应用目录段 `ERP_DIR_SEGMENT` | `custompanel-erp` | `PanelExpansion` 常量（L128，保留横线） | 拼在 `pageRoot()` 后形成菜单 `component` 中段 |
| 子应用 `pageDirRoot()` | `/web/plugins/CustomPanel/custompanel-erp` | `PanelExpansion.pageDirRoot()`（L139-141） | `ErpMenus` 自动拼出菜单 `component`：`.../custompanel-erp/page`、`/action`、`/designer`；声明页 `registerDeclaredPages()`（L194-198）声明 `/<pageDirRoot 末段>/page|action|designer` |
| 前端本地 vue-router 根 `moduleRoot` | `/custompanel-erp` | `web/src/soys/context.js` L69 本地常量（非契约派生）→ `router/index.js` L25 | 子应用本地路由注册与页面跳转根。完整本地路由：`/custompanel-erp`（redirect 到 `/page`）、`/custompanel-erp/page`、`/custompanel-erp/action`、`/custompanel-erp/designer`（支持 `?pageId=` 预选）、`/custompanel-erp/view/:pageId` |
| REST API 根 `apiFullPrefix` | `/api/plugins/CustomPanel` | 契约字段 `apiFullPrefix`（SOYS `pageFullPrefix` / `apiFullPrefix` 原语） | 前端 axios `baseURL`（`context.js` L71 `apiBaseURL`）；业务接口相对路径 `/panel/*`，完整路径如 `/api/plugins/CustomPanel/panel/page/list` |
| 菜单根权限 `permission()` | `custompanel:erp:menu` | `PanelExpansion.permission()`（L123-125） | MCERP 模块菜单根权限；`plugin.yml` L101-103 以冒号形式声明 |
| 接口权限前缀 | `@ApiPermission`：`custompanel-erp:<res>:<act>`；`plugin.yml`：`custompanel-erp.<res>.<act>` | 6 个 Controller 注解；`plugin.yml` L11-100 | 冒号/点号并存，见下一节 |

## 权限分隔符约定（B1，按拍板不统一 `:` / `.`）

- **拍板结论**：不统一分隔符。MCERP 侧权限识别对 `:` 和 `.` 两者兼容。
- **真实分布**：
  - 6 个 Controller 的 `@ApiPermission` 全部写 `custompanel-erp:<res>:<act>`（冒号），30 个不同值；`schema`、
    `store-modes`、`types`、`limits` 等复用同资源已有权限（见下节端点表）。
  - `plugin.yml` 注册 `custompanel-erp.<res>.<act>`（点号）30 个节点，`default: op`；另注册 `"custompanel:erp:menu"`（冒号）。
  - 动作自身的 `permission` 字段（动作级权限，见下节）在 `PanelActionServiceImpl.actionPermissionGranted`（L941-953）中
    显式执行 `node.replace(':', '.')` 归一为点号后，再交给 SOYS `CombinedPermissionService.hasPermission(credential, node)`。
- **LuckPerms / 纯 Bukkit 注意事项**：在原生 Bukkit `player.hasPermission(...)` 与权限插件原始字符串匹配中，
  `:` 与 `.` 是不同的字符（是否等价取决于权限插件自身的分隔符/通配规则与 MCERP/SOYS 的转换层）。非 OP 玩家若通过
  LuckPerms 手工授节点，建议：
  1. 对 `@ApiPermission` 资源权限优先在 MCERP 菜单/按钮权限树中勾选下发（走 MCERP 兼容层）；
  2. 若直接在 LuckPerms 命令行授节点，同时授予点号与冒号两种写法（例如同时授 `custompanel-erp.page.query` 与
     `custompanel-erp:page:query`），并确认 `custompanel:erp:menu` 已授予；
  3. 不要把 `:` 或 `.` 当作可随意混写的等价通配符（例如 LuckPerms 的 `:` 分隔行为、`exclude`/`local` 上下文排除）。
- 动作执行接口（`POST /panel/action/execute/{actionId}`、`POST /panel/action/execute-inline`）的端点权限均为
  `custompanel-erp:action:execute`。动作自身的 `permission` 字段留空时，任何持有端点权限的人都能执行该动作
  （**包括 `COMMAND` 后台命令**）——这是当前明确语义，是否收紧见待拍板事项。

## REST 端点

控制器经 MCERP 注册，完整路径前缀为契约 `apiFullPrefix`（默认 `/api/plugins/CustomPanel`），权限来自各方法 `@ApiPermission`
（表中省略公共前缀 `custompanel-erp:`，括号内为冒号形式后缀）：

| 控制器前缀 | 方法与路径（相对 `/panel/...`） | `@ApiPermission` 后缀 | 说明 |
| --- | --- | --- | --- |
| `/panel/page` | `GET /list` | `page:list` | 分页查询页面定义 |
| `/panel/page` | `GET /store-modes` | `page:list` | 存储模式选项 `[{value, label, desc, needEntity}]`（来源 `PanelEnums.storeModeOptions`） |
| `/panel/page` | `GET /schema/{pageId}` | `page:query` | 运行端页面 Schema 聚合（字段、表单配置、事件、顶部动作、存储模式等；字段来自最新 PUBLISHED 布局） |
| `/panel/page` | `GET /{pageId}` | `page:query` | 查询单个页面定义 |
| `/panel/page` | `POST /` | `page:add` | 新增页面（校验 `storeMode` 合法；MANAGED 必须指定已注册实体，非 MANAGED 强制 `entityName=""`） |
| `/panel/page` | `PUT /{pageId}` | `page:edit` | 修改页面定义 |
| `/panel/page` | `DELETE /{pageIds}` | `page:remove` | 批量删除（逗号分隔 ID），级联清理布局、事件、动作、记录与旧 `panel_field` |
| `/panel/action` | `GET /list` | `action:list` | 分页查询动作定义 |
| `/panel/action` | `GET /types` | `action:list` | 动作类型选项（`PanelEnums.actionTypeOptions`，当前 COMMAND / HTTP / INTERNAL） |
| `/panel/action` | `GET /{actionId}` | `action:query` | 查询动作详情 |
| `/panel/action` | `POST /` | `action:add` | 新增动作（同页 `actionKey` 忽略大小写唯一） |
| `/panel/action` | `PUT /{actionId}` | `action:edit` | 修改动作（换页或改键均重新查同页唯一） |
| `/panel/action` | `DELETE /{actionIds}` | `action:remove` | 删除动作（被任一事件引用则整体拒绝删除并报引用数） |
| `/panel/action` | `POST /execute/{actionId}` | `action:execute` | 执行动作，body `{params, recordId}`（前端 `executeAction` timeout 60s） |
| `/panel/action` | `POST /execute-inline` | `action:execute` | 执行内联目标，body `{type, target, params, pageId, recordId}`（前端 timeout 60s） |
| `/panel/layout` | `GET /detail/{pageId}` | `layout:query` | **仅返回最新 `PUBLISHED`** 布局，无则 `data = null`（运行端口径） |
| `/panel/layout` | `GET /designer-detail/{pageId}` | `layout:query` | 设计器口径：先 `ensureMigrated`，返回**版本号最大**（同版本比 `layoutId`）的布局行，含 `DRAFT` |
| `/panel/layout` | `GET /limits` | `layout:query` | `{maxFields, maxConfBytes, maxInlineTargetBytes, triggers, inlineTypes}` |
| `/panel/layout` | `POST /save` | `layout:add` | 保存为新 `DRAFT` 版本（`version = nextVersion`），不影响运行端；返回 VO `data`（含 `layoutId/version/status`） |
| `/panel/layout` | `PUT /publish/{pageId}` | `layout:edit` | 旧兼容入口：把该页**版本号最大**的已有行改为 `PUBLISHED`（其余降 `DRAFT`），不接收画布内容、不重新校验阈值 |
| `/panel/layout` | `POST /publish-current` | `layout:edit` | 一键发布当前画布：body 同 `save`，把旧 `PUBLISHED` 全降 `DRAFT` 并插入新 `PUBLISHED` 行（单次请求） |
| `/panel/layout` | `DELETE /remove/{layoutId}` | `layout:remove` | 删除指定布局版本 |
| `/panel/event` | `GET /list`、`GET /detail/{eventId}`、`POST /add`、`PUT /update/{eventId}`、`DELETE /remove/{eventIds}` | `event:list` / `event:query` / `event:add` / `event:edit` / `event:remove` | 事件 CRUD；`/add` 与 `/update/{eventId}` 权限分别为 `event:add`、`event:edit` |
| `/panel/record` | `GET /list`、`GET /{recordId}`、`POST /`、`PUT /{recordId}`、`DELETE /{recordIds}` | `record:list` / `record:query` / `record:add` / `record:edit` / `record:remove` | FREE（自由模式）通用行存储 CRUD；后端强校验目标页面 `storeMode == FREE` |
| `/panel/managed` | `GET /entities` | `managed:list` | 已注册托管实体列表 |
| `/panel/managed` | `GET /{entityName}/list`、`GET /{entityName}/{id}`、`POST /{entityName}`、`PUT /{entityName}/{id}`、`DELETE /{entityName}/{ids}` | `managed:list` / `managed:query` / `managed:add` / `managed:edit` / `managed:remove` | MANAGED（托管模式）实体 CRUD；后端校验实体已注册且目标页面为 `MANAGED` 且 `entityName` 匹配 |

字段定义不再有独立端点：页面表单/列表列的字段元数据由 `panel_layout.fieldsJson` 单源承载，经
`/panel/page/schema/{pageId}` 下发给渲染器；旧 `panel_field` 表仅在首次访问无布局的遗留页面时一次性迁移，之后不再写入。

> 非 OP 运行页最小接口权限提示：运行页 `render/index.vue` 会调用 `schema`（`page:query`）、FREE 或 MANAGED 记录接口
> （`record:*` 或 `managed:*`）、动作/内联执行接口（`action:execute`），并在挂载时尝试拉取 `storeModeOptions`（`page:list`）
> 与 `layoutLimits`（`layout:query`）——后两者拉取失败已被 `.catch` 容错（模式标签回退显示原始 `storeMode` 值；
> `inlineTypes` 置空后由 `panelEvent.js` 回退到 `['HTTP', 'INTERNAL']` 兜底白名单），不会阻断页面渲染。页面级 ACL
> （例如限制玩家只能打开自己有权看到的 `pageId`）当前未实现，见待拍板事项。

## 动作 / 事件 / 布局语义（运行端与设计器共同契约）

### 1. 字段单源与两类「按钮」

- **字段真源**：`panel_layout.fieldsJson`（数组），表单整体配置存 `formConfJson`（`labelWidth` / `labelPosition` / `size` / `disabled` 等）。
- **数据控件**：`tag !== 'el-button'` 的控件（输入框、下拉、单选、多选、日期、开关、上传等）。它们有非空唯一 `vModel`，
  进入表单数据 `formData`、校验规则 `rules`、后端 `schema.fields`（由 `fieldsFromConf` 派生）以及表格列（`showInList` 控制是否默认展示）。
- **画布按钮控件**：`tag === 'el-button'`，也有独立非空 `vModel`（仅作为 `onClick` 事件的 `targetKey`），**不进入**表单数据 `formData`、
  后端 `schema.fields` 和表格列。按钮显示文案存放在 `default` 字段（不是 `label`，`label` 仅作设计器属性面板标签兜底），设计器属性面板为按钮单独提供「按钮文案」输入，并禁用其 `必填` / `列表展示`。
- **与「顶部动作栏按钮」的区别**：运行页顶部动作栏（`schema.actions`）由 `panel_action` 表驱动，不是画布控件。点击顶部按钮直接调用
  `executeAction(actionId, {params, pageId, recordId})`，**不再触发 `fireEvent`、不叠加页面 `onClick` 事件**。`confirm === '1'` 时先弹 `$confirm`；
  执行结果除 toast 外回显在页面顶部 `.action-result-box`（JSON 美化、超过 4000 字符截断），**不会回写到任何画布组件变量**。动作 `confirm` 仅在此顶部按钮路径生效，事件绑定的动作通过接口直接执行、不再二次弹确认框。
- **历史 `rowFormItem` 容器**：旧布局若含 `children` 容器（如 `rowFormItem`），后端 `PanelPageServiceImpl.fieldsFromConf` / `collectLeafConfs`
  会递归拍平并剔除按钮后再生成 `schema.fields`；前端 `adapter.flattenFields` 同样拍平；设计器 `loadLayout` 加载时即拍平为扁平叶子列表，
  且组件面板布局组只放 `layoutComponents.filter(c => c.tag)`（只含按钮，`rowFormItem` 不进拖拽面板）。因此在设计器中打开并保存一次旧页面，布局即彻底扁平化。
- **栅格与表单**：画布与运行页/预览弹窗均按 `el-row` + `el-col :span` 布局；`span` 下拉选项来自 `config.js` `SPAN_OPTIONS = [24, 12, 8, 6, 4, 3]`。
  渲染统一走 `utils/generator/render.js`（`FormRender`）与 `adapter.js`（`DESIGNER_META` 中的设计器内部字段 `__uid`/`required`/`regList`/`showInList` 等不会传给 Element 组件）。

### 2. 事件匹配（`pickEvents`）与触发上下文

`panelEvent.js` 的 `pickEvents(events, trigger, targetKey)`（L122-129）筛选 `e.enabled !== '0'` 且 `e.trigger === trigger`，按 `Number(priority)` **升序**排列：

- 传入 `targetKey` **非空**（例如组件点击/变更传 `field.vModel`）：命中「`targetKey` 等于该值」的事件 **加上**「`targetKey` 留空」的页面级同 trigger 事件。
- 传入 `targetKey` **为空**（`null` / `''`，如 `onLoad`、`beforeSubmit`、`afterSubmit`）：命中该 `trigger` 下**全部启用事件**——即使某个事件配置了具体组件 `targetKey` 也会被触发。配置事件时请勿指望给 `beforeSubmit`/`onLoad` 事件填 `targetKey` 就能限制它只在某字段触发；组件定向应使用 `onClick` / `onChange`。

各触发时机由 `render/index.vue` 触发方式：

| `trigger` | 触发点与 `targetKey` | 上下文要点 |
| --- | --- | --- |
| `onLoad` | 页面列表/托管数据首次就绪后触发一次（`loadEventFired` 防重），`targetKey = null` | `pageId`、`recordId`、`operator`、`player` 等基础上下文 |
| `onChange` | 输入控件 `change` 时触发，`targetKey = field.vModel` | **先 `$set` 写入最新值再触发**，上下文包含该字段变更后的新值 |
| `onClick` | ① 画布按钮/控件点击：`targetKey = field.vModel`；② 行内「修改」打开弹窗时：保留目标键 `'edit'`；③ 删除在 `$confirm` **确认之后**执行删除接口前：保留目标键 `'delete'`（`targetKey` 均非空） | 点击控件时同时会冒泡原生点击事件；行内/工具栏上下文包含当前行数据（`_data` 合并）等。批量删除时 `ctx.recordId` 为逗号拼接的 ID 串。由于三者 `targetKey` 均非空，它们都会同时命中 `targetKey` 留空的页面级 `onClick` 事件 |
| `beforeSubmit` | `el-form` 本地校验（`required` / `regList`）通过后、保存记录前，`targetKey = null` | 当前表单 `formData` + 页面上下文，见下方失败关闭语义 |
| `afterSubmit` | 记录保存成功后触发，`targetKey = null` | 新增保存先回填后端返回的新记录 ID（FREE 取 `recordId`/`id`，MANAGED 兼容 `response.data.id` / `recordId`）再触发；完成后带相等守卫清理弹窗临时 `currentRecordId` / 托管 ID，避免弹窗关闭后残留值污染后续顶部动作栏按钮的 `recordId` |

事件参数 `params` 由 `adapter.toParams(ctx)` 生成：剔除以 `_` 开头的内部键，对象/数组值 JSON 序列化为字符串，其余值转字符串（`pageId` / `recordId` 由 `fireEvent` 顶层 payload 优先取 `options` 再回退 `ctx` 传递）。

### 3. `beforeSubmit` 失败关闭与阻断判定

`fireEvent`（`panelEvent.js` L136-191）对命中事件**按优先级逐个 `await` 串行执行**（不是并发）：

- 内联优先：`e.inlineType` 非空走 `executeInline`（先查前端 `inlineTypes` 白名单、再查 `inlineTarget` 非空）；否则 `e.actionId` 非空走 `executeAction`；两者都为空抛错。
- 条件先判：执行前对每条事件调用 `evalCondition(e.conditionJson, ctx, allowedFields)`，返回 false 直接跳过（不执行也不记失败）。
- 失败关闭仅在 `trigger === 'beforeSubmit'` 时置 `blocked = true`（`const blocked = isBefore && results.some(r => r.blocked === true)`）。判定为失败的情形：
  1. 响应顶层 `response.blocked === true` 或 `response.data.blocked === true`（典型：外部 HTTP 接口返回 HTTP 200，body 为 `{"blocked": true, "reason": "库存不足"}`，后端把 body 放在 `AjaxResult.data` 中原样带回）；
  2. 接口异常或 reject：`request.js` 收到非 200 `code` 会 reject（`code=500` 弹 `Message.error` 并 reject `Error(msg)`，`code=601` 警告并 reject，其它非 200 Notification 并 reject；`401` 额外触发 `window.SoysAuth.openLogin()`）；网络超时、HTTP 502（上游非 2xx）、INTERNAL 内层权限 403、内联类型不在白名单、前端 1 秒防重复提交拦截，均落入 `catch`；
  3. `beforeSubmit` 下把上述原因写入 `reasons` 去重汇总，`render/index.vue` 的 `runBeforeSubmit` 据此弹错并中止后续保存。`afterSubmit` 在保存完成后执行，不会也不应再阻断已保存数据。
- 非 `beforeSubmit` 触发器：即使某事件返回 `blocked=true` 或执行抛错，也只记录 `console.warn` 并把 `blocked` 记为 `false`，继续执行后续事件、不打断用户操作。
- **外部 HTTP 阻断注意事项**：外部接口 body 里只写 `{"code": 500}` **不会**触发阻断——因为后端 HTTP 2xx 时把整个外部 JSON 当作业务数据放在外层 `AjaxResult.data` 里返回，外层 `code` 仍是 200。要阻断 `beforeSubmit`，外部接口应返回非 2xx 状态码，或返回 200 + `{"blocked": true, "reason": "具体原因"}`。

### 4. 事件绑定校验、互斥与更新语义

- **触发时机与内联类型白名单**：`trigger` 必须属于 `PanelEvent.Trigger.values()`（当前 `onLoad/onChange/onClick/beforeSubmit/afterSubmit`）；
  `inlineType` 仅允许 `PanelEvent.InlineType.values()`（当前 `HTTP/INTERNAL`，**不支持内联 `COMMAND`**，命令必须建动作后绑定 `actionId`）。
  设计器的事件下拉、内联类型下拉均从 `GET /panel/layout/limits` 下发值填充，不持有本地枚举拷贝（`limits` 接口无权限时前端 `triggerOptions`/`inlineTypeOptions` 为空并给出权限提示）。
- **绑定校验**：`inlineType` 与 `inlineTarget` 必须成对出现（有类型必有非空目标，有目标必有类型），且 `inlineTarget` UTF-8 字节数 ≤ `designer.max-inline-target-bytes`；
  `actionId` 非空时后端只校验动作存在、**不校验是否与事件同页**（允许跨页绑定）；`conditionJson` 非空时后端仅校验能解析为 JSON 对象 `Map`（不校验内部运算符/字段）。
- **互斥与优先级**：设计器事件弹窗提供「绑定动作」/「内联调用」二选一模式，保存时未选一侧强制写 `null`（`mode === 'inline'` 时 `actionId: null`；
  否则 `inlineType: null, inlineTarget: null`）。后端 `validate` 为兼容历史数据**不强制拒绝** `actionId` 与 `inlineType` 同时非空；若历史数据两者都有，运行端 `fireEvent` **内联优先**。
- **更新 `merge` 语义**（`PanelEventServiceImpl.merge`）：请求 `trigger` 非空视为全量表单提交，五个可空字段（`targetKey`、`conditionJson`、`actionId`、`inlineType`、`inlineTarget`）一律以请求值覆盖（传 null 即清空）；
  `trigger` 为空视为局部补丁、保留数据库原绑定。设计器 `submitEvent` 与事件列表开关（`toggleEventEnabled`）都携带完整 `trigger` 与完整字段，清空条件/换绑/停用均能真实落库。

### 5. 条件 DSL（前端 `evalCondition`）

仅做受限 JSON 比较，不 `eval`、不执行函数，**任何结构非法或引用白名单外字段一律失败关闭返回 `false`**：

- 空字符串 / `null` / `undefined`：恒真（未配置条件）。
- 根节点必须是普通对象（数组、字符串、数字等直接判 false）；兼容两种写法：逻辑组 `{op: "and"|"or", rules: [...]}` 或顶层单条规则对象 `{field: "...", eq: ...}`。
- 逻辑组：`op` 缺省按 `'and'`（大小写不敏感），只接受 `and` / `or`；`rules` 不是非空数组时走单规则解析或判 false；`rules` 先截取前 50 条（`slice(0, 50)`），截后长度为 0 判 false。
- 嵌套深度：`evalNode` 与 `evalRule` 均检查 `depth > 5` 判 false；根节点 `depth = 0`，根直接 `rules` 内的叶子规则 `depth = 1`，每多一层嵌套组 `depth + 1`（即叶子规则最多位于 4 层嵌套组内，`depth ≤ 5`）。
- 每条规则必须有非空 `field`，且 `field` 在调用方传入的 `allowedFields` 数组内（运行页白名单 = `schema.fields` 的 `fieldKey` ∪ 画布数据控件 `vModel` ∪ `['pageId', 'recordId', 'operator']`；`allowedFields` 未传（`undefined`/`null`）时不限制，传数组（含空数组）则严格拒绝白名单外字段）。
- 运算符仅支持 `eq` / `ne` / `gt` / `gte` / `lt` / `lte` / `contains` / `in`；同一条规则上写多个运算符视为 AND，必须**全部满足**；找不到任何合法运算符返回 false。
- 值比较规则（`panelEvent.js` L20-29、L74-83）：`eq` / `ne` 用 `String(actual)` 与 `String(expected)` 做严格相等/不等比较；`gt` / `gte` / `lt` / `lte` 在双方非空且都能转成数值时按数值比较，否则按字符串字典序比较；`contains` 判断 `String(actual)`（null/undefined 按 `''`）是否包含子串 `String(expected)`；**`in` 仅当右侧 `expected` 是 JSON 数组时有效**，判断数组元素 `String(v)` 是否等于 `String(actual)`——右侧写逗号分隔字符串不会生效（返回 false）。
- 后端只校验 `conditionJson` 是合法 JSON 对象，因此「后端保存成功但前端判定条件恒 false」通常是因为字段不在白名单或结构不合法——保存前请按上面规则自查，或用设计器预览日志查看原因。

### 6. 动作执行引擎（`PanelActionServiceImpl`）

- **权威上下文**：`execute` 以动作记录自身的 `pageId`（`a.getPageId()`）作为权威 `pageId`，客户端 `request.pageId` 不改变动作归属页；
  `operator` 与 `player` 都由服务端当前凭证身份覆盖（客户端传入的同名字段不可伪造操作人）。
- **占位符插值**：支持 `{字段key}`（来自 context）以及 `{pageId}` / `{recordId}` / `{operator}` / `{player}`；context 中不存在的占位符**原样保留**。
  - `COMMAND`：使用 `interpolate` **原样字符串替换**（不对值做 URL 编码）。
  - `HTTP` 的 URL、`INTERNAL` 的目标路径：使用 `interpolateUrl` 对每个替换值做 `URLEncoder.encode(value, "UTF-8")`（中文/特殊字符被编码，空格编码为 `+`），方法前缀与 URL 结构本身不编码。
- **`COMMAND`（后台命令）**：去除目标前导 `/` 后，通过 `callSyncMethod` 在主线程同步执行，超时上限 `COMMAND_SYNC_TIMEOUT_SECONDS = 10` 秒。
  `dispatchCommand` 返回 `false` 视为命令未生效（未知命令或被其他插件取消），返回错误 `custompanel.action.command-rejected`；
  成功返回 `data = {dispatched: true, command: <实际命令>}`，不再走异步「队列派发」口径。
- **`HTTP`（外部回调）**：
  - 目标支持可选方法头（空格分隔，缺省 `GET`）：`GET` / `POST` / `PUT` / `DELETE` / `PATCH` / `HEAD` / `OPTIONS`。
  - 协议仅允许 `http` / `https`，前置拦截环回与私网地址（如 `127.x`、`localhost`、`192.168.x` 等 SSRF 防护）；**不附带调用者的 Cookie/Token 凭证头**。
  - `GET` / `HEAD` 不带请求体；其余方法把**整个插值后的上下文 Map** 序列化为 JSON 作为请求体（`application/json; charset=UTF-8`）。
  - 上游返回 2xx：把响应 body 尝试解析为 JSON（非 JSON 保留原字符串）放进 `AjaxResult.data` 返回（外层 `code = 200`）。
  - 上游返回非 2xx 或请求异常：统一返回 `AjaxResult.error(502, ...)`（避免上游 401/403 触发前端 `request.js` 误判为会话过期而弹出登录框）。
  - 残余风险：SOYS `HttpClientImpl.sendHttp` 底层 HTTP 客户端若开启 `setInstanceFollowRedirects(true)` 自动跟随 3xx 重定向，外部公网 URL 跳转到内网地址可能绕过这里的初次 URL 私网检查（需在 SOYS 上游处理，见待拍板事项）。
- **`INTERNAL`（内部接口调用）**：
  - 支持 `INTERNAL:/panel/...` 前缀、`GET /panel/...` 等方法头、裸 `/panel/...`（自动尝试补 `/api`、`/api/plugins/CustomPanel` 等候选前缀）、`/plugins/...`、`/api/...` 形式。
  - 按已注册端点快照匹配 HTTP 方法与路径模板后本地调用（`callLocalApi`）。匹配不到端点或方法不匹配返回「内部接口不存在或方法不匹配」。
  - **透传调用者凭证头**（`X-API-Key`、`Authorization: Bearer/Basic`、`Cookie`）到内层调用：内层接口自身的 `@ApiPermission` **仍然生效**（例如玩家无 `record:add` 权限时通过内联调用 `/panel/record` 新增记录，内层返回 403/`code≠200`，外层判失败——`beforeSubmit` 下即阻断）。内层接口的 `AjaxResult` 原样透传（内层 `code≠200` 会被前端 `request.js` 自动 reject）。

### 7. 网络层约束（`web/src/utils/request.js`）

- **超时**：axios 默认 `timeout: 10000`（10 秒）；只有 `executeAction`（`/panel/action/execute/{id}`）与 `executeInline`（`/panel/action/execute-inline`）单独设置为 `60000`（60 秒）。
- **1 秒防重复提交拦截**：`request.js` 对相同 URL + 相同序列化 `data` 的 POST / PUT 请求，在 1 秒内重复发起会直接 reject（提示「数据正在处理，请勿重复提交」）。
  影响与规避：
  - 顶部动作栏按钮走 `execute/{actionId}`，不同 `actionId` URL 不同互不干扰；但同一按钮在 1 秒内连点两次（即使 `confirm='0'`）第二次会被拦截。
  - 事件触发走 `execute-inline` 时，URL 固定且 `params` 来自当前上下文——如果同一表单在 1 秒内先后触发两次参数完全相同的内联请求，第二次会被前端拦截 reject；**若发生在 `beforeSubmit` 中，会按失败关闭把提交阻断**。排查「明明接口正常却提示重复提交/被阻断」时优先检查这一点。
- **响应解包**：业务代码拿到的 `response` 是后端完整 JSON 体，列表用 `response.rows` / `response.total`，详情/动作结果用 `response.data`，提示文案用 `response.msg`。

### 8. 特殊控件与上传说明

`config.js` 中 `el-upload` 控件默认 `action: ''`、`auto-upload: false`、`showInList: false`、`required: false`：插件**没有内置后端文件上传接口**，
默认配置刻意关闭了自动上传，避免表单构建时向空地址或演示外链上传。用户在预览/运行页手动选择文件只会进入该控件的本地文件列表（`fileList`）；
若参与表单提交，数组值由 `normalizeValue` 序列化为 JSON 字符串存入记录，**文件本身不会上传到服务器**。生产环境如需真实文件上传，需禁用该控件或自行扩展上传后端接口（见待拍板事项）。

### 9. 草稿与发布隔离、设计器行为

- **读取隔离**：运行端 `/panel/page/schema/{pageId}` 与 `/panel/layout/detail/{pageId}` 只读最新 `PUBLISHED` 布局；设计器打开页面用
  `/panel/layout/designer-detail/{pageId}`（最大版本，含 `DRAFT`）。设计器顶部徽标明确区分 `已发布 vX`（绿）与 `草稿 vX（未发布，运行端仍读已发布版）`（黄）/ 未保存。
- **保存草稿**（设计器「保存草稿」→ `POST /panel/layout/save`）：先本地补齐空 `vModel`（`btn_<uid>` / `field_<uid>` 保证非空并去重）、拒绝全画布重复 `vModel`、
  按 `limits` 预检控件数与 `fieldsJson` 字节数；成功后**只插入一条新 `DRAFT` 版本并用返回 VO 更新徽标，不重新调用 `loadLayout()`**——画布上未保存的选中态/位置/编辑内容不会被旧版本盖掉。
- **一键发布**（设计器「发布」→ `POST /panel/layout/publish-current`）：确认后**单次请求**把当前画布内容生成为新的 `PUBLISHED` 版本，旧 `PUBLISHED` 全部降为 `DRAFT`；
  成功后同样只更新徽标、不重置画布。不要用旧的「先 `save` 再 `PUT /publish/{pageId}`」两步法理解当前行为（旧 `PUT` 接口仍在，但设计器已不再调用，避免把「上次保存的旧草稿」误发布出去）。
- **事件持久化独立**：事件列表存 `panel_event` 表（通过「新增事件」或字段行「事件」按钮打开弹窗保存即调 `/panel/event/add` 或 `/update` 立即入库），
  不随布局草稿/发布按钮一起版本化——发布布局只切换 `panel_layout` 版本，事件的新增/修改即时对运行端生效（运行端下次拉 `schema` 时读到）。预览弹窗则读取当前已加载的事件列表做本地模拟。

### 10. 设计器预览弹窗（零副作用模拟）

设计器「预览」弹窗使用与运行端**完全相同**的渲染链路（`FormRender` + `renderableFields` + `buildRules` + `buildFormModel`）和表单属性
（`labelWidth` / `labelPosition` / `size` / `disabled` / `span`），因此按钮、栅格宽度、必填与正则提示的显示与运行端一致。

- 所有触发器（`onLoad`、输入 `change`、按钮/字段 `click`、模拟提交的 `beforeSubmit`/`afterSubmit`）只调用本地 `pickEvents` + `evalCondition` 计算命中情况，写入预览日志面板：
  展示时间、触发时机与优先级、事件名、是否命中、条件原因（条件成立 / 未配置恒真 / 条件 JSON 非法（失败关闭）/ 条件不满足或引用白名单外字段）、目标 `targetKey` 与「若真实执行将触发的动作/内联描述」。
- **预览绝不发起真实执行请求**（不调用 `executeAction`、`executeInline`、命令或 HTTP）。`beforeSubmit` 模拟同样先跑本地 `el-form` 校验（`previewForm.validate`），
  通过后只模拟事件命中并展示结果，界面显著提示「不执行接口，无法预检服务端返回的 `blocked=true`」。
- 注意 `evalCondition` 在预览与运行端传入的白名单相同（字段 `vModel` + `pageId`/`recordId`/`operator`），预览 `recordId` 固定模拟为 `1`、`operator` 为 `'preview'`——若条件写 `eq recordId <真实ID>`，预览与线上取值自然不同。

### 11. 样式主题约定（A4）

设计器、运行页、页面管理、动作管理 scoped 样式中的面板底色、次级底色、边框、正文/弱化文字、主题色统一使用
`var(--mc-*, 兜底色)` 形式（实际用到的变量：`--mc-panel`、`--mc-panel-2`、`--mc-line`、`--mc-text`、`--mc-text-dim`、
`--mc-text-faint`、`--mc-primary`），不再新增绕过主题体系的硬编码颜色类名；宿主（MCERP 主题）注入 `--mc-*` 变量时随主题切换，
未注入时使用括号内的兜底色值。

## 语言包与 i18n（B6）

- 后端消息通过 `i18n/PanelI18n.java` 的 `t(key, fallback, args...)` 桥接 SOYS `I18n`，key 统一 `custompanel.` 前缀；
  业务代码中不再直接写 `AjaxResult.error("中文…")` 字面量报错（枚举类非法提示的合法值列表也通过 `{0}` 占位符从
  `StoreMode.values()` / `ActionType.values()` / `Trigger.values()` / `InlineType.values()` 动态拼接，不写死在中文里）。
- `PanelI18n.register` 只在 `plugins/CustomPanel/language/zh_cn.yml` **不存在**时释放 jar 内默认语言包，已存在的文件不覆盖（保护运维自定义）。
  因此升级插件 jar 若新增了 i18n 键，旧服务器上的外部 `zh_cn.yml` 不会自动补齐——未命中 key 会回退代码里的内联中文 `fallback` 保证可读，但若要统一文案，
  部署时需手动把新版本 `src/main/resources/language/zh_cn.yml` 合并/覆盖到 `plugins/CustomPanel/language/zh_cn.yml`（部署脚本/操作需自行备份后覆盖）。
- 当前 `src/main/resources/language/zh_cn.yml` 共 **88 个** `custompanel.*` 键（平铺点号键格式，全部键位于第 10–117 行），覆盖全部 83 个 Java 字面量引用键（0 缺失），
  另有 5 个历史保留但当前代码未直接引用的键：`custompanel.common.operation-success`、`custompanel.common.refresh-success`、
  `custompanel.common.not-logged-in`、`custompanel.log.mcerp-not-ready`、`custompanel.action.execute-queued`。
  其中 `execute-queued`（「动作已派发执行」）是早期异步派发语义的遗留键，与现行 `COMMAND` 主线程同步执行语义不一致，代码已不再使用它（保留未删，是否清理见待拍板）。
- 按拍板（B6）：**不抽取 Java i18n 常量类**，仍使用 `t("custompanel.xxx", ...)` 字面量 + `zh_cn.yml` 补齐漏键；前端本轮不做 i18n（保持中文文案）。
- 日志与 MC 侧文案注意：SOYS `LogKit` 在参数为 Java `null` 时可能不替换 `{n}` 占位符，插件内 `DemoItemHandler` 等处已用 `String.valueOf(...)` 规避；上游通用行为修复见待拍板事项。

## 前端壳层升级（重新同步 `web/`）

`web/` 是在 MCERP 的 RuoYi-Vue2 壳层基础上加入 `custompanel` 页面得到的。当壳层上游
（RuoYi-Vue2 模板 / MCERP 前端）升级时，按以下流程把新壳层同步进 `web/`，同时保留本插件的页面与接口：

1. **确认自有文件已提交**（升级时不能被壳层覆盖或删除）：
   - `web/src/views/custompanel/`（`page/`、`designer/`、`action/`、`render/`）
   - `web/src/api/custompanel.js`（不要恢复模板遗留的 `web/src/api/erp.js`，其 `/erp/user/*`、`/erp/group/*` 接口与本项目无关且已删除）
   - `web/src/utils/panelEvent.js`、`web/src/utils/generator/`（`adapter.js` / `render.js` / `config.js`）
   - `web/src/soys/context.js`、`web/src/router/index.js`、`web/src/router/menuAdapter.js`
   - 壳层配置改动：`web/vue.config.js`、`web/.env.*`、`web/public/`（含 `__SOYS_CONTEXT__.js`，wujie 子应用相关）
2. **同步壳层**（`<壳层目录>` 为上游新版本解压目录，排除自有页面与接口）：
   ```powershell
   robocopy <壳层目录> web /MIR /XD web\src\views\custompanel web\src\utils\generator web\src\soys /XF custompanel.js panelEvent.js /NJH /NJS /NDL /NC /NS
   ```
   `/XD`、`/XF` 保证自有文件不被删除或覆盖；`node_modules`、`dist` 由 `web/.gitignore` 控制，不受影响。
   注意 `router/index.js`、`context.js` 若被上游覆盖，需按 `git diff` 恢复本项目 `moduleRoot` / `routeBindings` 绑定与 v6 契约消费逻辑。
3. **合并壳层配置**：用 `git diff -- web/vue.config.js web/.env.development web/.env.production web/public` 复核上游改动，
   人工合入与 `custompanel` 相关的配置（`publicPath`、wujie 子应用参数、history 路由 `base`）。
4. **重新构建并同步产物**：按上文「前端构建与三层 dist 同步」执行 `npm run build:prod` → `robocopy /MIR` → SHA256 比对 → `mvn -o clean package`。
5. **验证并单次提交**：先 `mvn -o test`（确认 9 类 54 例通过），再启动服务端确认 MCERP 侧边栏入口、`custompanel` 各页面与
   `/api/plugins/CustomPanel/panel/*` 端点正常；最后把壳层、自有页面与 `src/main/resources/dist` 放在**同一个提交**中。

壳层升级幅度较大时，可先在临时分支完成第 1–4 步并与 `master` 对比，确认没有自有代码丢失后再合并。

## 开发约定

- `web/node_modules/`、`web/dist/`、`web/package-lock.json` 由 `web/.gitignore` 忽略，不提交；
- 分支策略：`master` 为唯一长期分支，前后端改动（含 `src/main/resources/dist`）放在同一个提交 / PR 中；
- 推送远端使用 SSH（`git@github.com:cocosoys/CustomPanel.git`），推送前 `git ls-remote origin master` 核对远端无他人新提交，禁止 `--force` 强推。
