# Study Space · 校园自习室智能预约与座位调度系统

![Java](https://img.shields.io/badge/Java-21-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2.1-6DB33F)
![Spring Security](https://img.shields.io/badge/Spring%20Security-7.2.1-6DB33F)
![MySQL](https://img.shields.io/badge/MySQL-8.0-4479A1)
![Redis](https://img.shields.io/badge/Redis-8.8.1-DC382D)
![MyBatis-Plus](https://img.shields.io/badge/MyBatis--Plus-3.5.19-blue)
![License](https://img.shields.io/badge/license-MIT-lightgrey)

> 后端服务：学生在手机上查空位、提前订座、到点四位码签到；管理员维护自习室与座位、处理违约。
> 系统只回答两个问题——**这个座位现在有没有人订**，以及**订了的人到底来没来**。

---

## 目录

- [项目简介](#项目简介)
- [功能特性](#功能特性)
- [技术栈](#技术栈)
- [系统架构](#系统架构)
- [核心设计](#核心设计)
- [接口清单](#接口清单)
- [快速开始](#快速开始)
- [快速启动（Docker Compose）](#快速启动docker-compose)
- [并发抢座测试](#并发抢座测试)
- [配置说明](#配置说明)
- [演示账号](#演示账号)
- [开发进度](#开发进度)

---

## 项目简介

图书馆和自习室最典型的三个痛点：

| 痛点 | 系统的解法 |
| --- | --- |
| 必须走到门口才知道有没有空位，经常白跑一趟 | 按日期 + 时间段实时查询空闲座位，座位图直观展示布局 |
| 有人占了座半天不来，别人干等 | 预约后必须在签到窗口内签到，超时由定时任务自动判违约、释放座位、扣信用分 |
| 多个人同时抢同一个座位，谁先谁后说不清 | 先锁座位行再判冲突，一个事务内完成"查询 → 校验 → 插入"，后到者收到"该座位已被预约" |

设计上刻意回避了"时间片表"这类重型方案：只用 `start_time` + `end_time` 两个字段配合一条重叠判断 SQL，数据量小、逻辑直观、出错好排查。校园场景一天几百次预约，这套方案完全够用。

---

## 功能特性

### 账号与安全

- 学号注册（BCrypt 加密存储）、学号 + 密码登录、退出登录
- JWT 无状态令牌 + Redis 白名单：注销、被顶下线、改密码后令牌立即失效
- 单会话控制：同一账号新登录会把旧登录顶下线
- 登录失败计数：15 分钟内累计失败 5 次锁定账号 5 分钟，防暴力破解
- 用户身份**只从令牌解析**，任何"我的数据"都不接受前端传 `userId`
- 角色权限：`STUDENT` 可预约 / 签到 / 签退，`ADMIN` 额外可维护自习室与座位、代学生取消

### 自习室与座位

- 自习室增删改查（同楼栋重名校验、开放时间校验、有进行中预约时禁止删除）
- 自习室列表直接从 MySQL 分页读取，增删改提交后可立即查询最新数据
- 按"几行几列"批量生成座位，自动编号并生成行列坐标
- 座位布局查询：一次返回整间自习室的行列结构与每个座位的实时状态
- 空闲座位查询：按日期 + 时间段筛选，已预约 / 使用中 / 停用的座位不返回
- 座位推荐：按历史类型偏好和前后空档评分，按综合分、时间分、偏好分降序及座号升序展示最多 5 个座位。历史按座位当前类型统计，管理员改类型会改变历史归类。推荐不占座，下单时重新校验。
- 使用数据统计：管理员按近 7、30、90 天（含今天）查询。预约量含取消单，违约按发生时间排除已撤销记录。签到率只计算已过签到截止且未取消的订单。系统实际使用率按签到占用分钟除以可用座位开放分钟计算，历史容量按当前布局和开放时间估算。百分数由后端返回，分母为零时返回 null，页面显示“暂无数据”。各室图表可切换预约量和系统实际使用率。[模拟实验结果表](experiment/summary/README.md)单独按成功预约时长计算利用率，不参与后台统计。

### 预约

- 查空位、推荐和下单共用时段与次数校验。预约须在今天至第 7 天的同一天内，开始严格晚于当前时间，开放时段内可约 60～240 分钟，每日最多 3 次，已取消不计。
- 电脑和手机从开门时刻起每 30 分钟列一档，接口仍接受具体时刻。服务器按完整起止时间复核，提交时另查信用、座位和本人冲突。
- 冲突判定全程以 `booking` 表为准，座位表的状态只用于页面展示
- 分页查询我的预约，支持按状态筛选
- 取消预约：开始前 15 分钟以外免费取消；以内取消扣 10 分；管理员代取消不扣分
- 新预约使用 `BK-自增主键` 作为编号，保留旧编号。4 位随机签到码单独生成

### 签到与签退

- 四位码签到先定位座位，进入事务后依次锁座位和学生，重读本单并校验本人、状态、资源、窗口和签到码。
- 提前签到时，座位仍在使用或本人尚未从原座位签退会被拦截，原码保留。上一单已到结束时刻时，即便定时任务尚未运行，签到也会按原结束时间完成上一单。
- 签到窗口：开始前 15 分钟开放，开始后 15 分钟截止，以服务端时间为准
- 签到凭证接口返回签到码、窗口起止和倒计时，前端可直接渲染
- 签退后座位立刻释放，剩余时段可被别人预订
- 定时任务每分钟两件事：把超时未签到的预约判为违约并释放座位；把已到结束时间的"使用中"预约自动置为已完成

### 信用分与违约

- 初始 100 分，违约一次扣 10 分
- 低于 60 分禁约 7 天。到期后首次查信用、预约、扣分或撤销违约时，系统恢复至 60 分，清空禁约时间，提交后通知一次。预约冲突不撤销信用恢复。
- 个人资料和管理列表直接显示到期后的有效分数。账号禁用独立判断，恢复信用不会启用账号。
- 违约记录落库，含类型、扣分、原因、发生时间，支持管理员撤销

### 消息通知

- 预约成功、开始前 15 分钟提醒、取消、超时未签到、到期自动完成与信用恢复有对应通知。手动签退只更新订单
- **业务主流程不等待通知**：预约、签到、违约模块只负责"往 RabbitMQ 发一条消息"，通知落库由消费者异步完成
- 消息在**事务提交后**才投递：事务回滚不会产生"数据库里没有预约、学生却收到预约成功"的幽灵通知
- 消费失败自动重试（首次 + 2 次，指数退避），仍失败转**死信队列** `study.notify.dlq` ，可供排查
- 消费端**幂等**：用 `messageId` 在 Redis 里 SET NX 占位，在标记有效且 Redis 可用时跳过重复投递
- 站内消息中心：分页列表、按分类筛选、只看未读、未读数角标、单条/全部标记已读
- 通知的收发都是"尽力而为"：RabbitMQ 挂掉时预约照常成功，只丢通知，不影响业务

### 工程规范

- 统一返回 `{code, message, data}`：成功 `code=0`，业务失败 HTTP 200 + 非 0 码，认证失败 401，越权 403
- 全局异常处理，业务异常与参数校验异常分别给出可读提示
- 逻辑删除 + 创建/更新时间自动填充
- 业务阈值（每日次数、最短时长、签到窗口、扣分规则）全部外置到 `application.yaml`，调参不改代码

---

## 技术栈

| 层次 | 选型 | 版本 | 说明 |
| --- | --- | --- | --- |
| 语言 | Java | 21 | — |
| 框架 | Spring Boot | 4.2.1 | Web 模块为 `spring-boot-starter-webmvc` |
| 安全 | Spring Security + JWT | 7.2.1 / 0.12.7 | 基于 JJWT 实现无状态鉴权，认证失败由 `SecurityConfig` 直接输出 JSON |
| 持久层 | MyBatis-Plus | 3.5.19 | `mybatis-plus-spring-boot4-starter` |
| 数据库 | MySQL | 8.0 | 6 张表，`booking` 表核心 |
| 缓存 | Redis | 8.8.1 | 登录白名单 / 会话快照 / 登录失败计数、通知与提醒去重 |
| 消息队列 | RabbitMQ | 4.4.1 | `spring-boot-starter-rabbitmq`（AMQP 0-9-1），预约通知异步投递 + 死信队列 |
| 校验 | Spring Validation | — | `@Valid` + 全局异常处理 |
| 构建 | Maven | 3.9.x | `mvn spring-boot:run` |

---

## 系统架构

```
客户端（Web / 小程序）
        │  HTTP + Bearer Token
        ▼
┌─────────────────────────────────────────────────┐
│  Security 层                                     │
│  JwtAuthenticationFilter → Redis 白名单校验      │
│  → SecurityContext（LoginUser: id / 学号 / 角色）│
└─────────────────────────────────────────────────┘
        ▼
┌─────────────────────────────────────────────────┐
│  Controller 层    参数校验、取当前用户、统一包装  │
└─────────────────────────────────────────────────┘
        ▼
┌─────────────────────────────────────────────────┐
│  Service 层       业务规则、事务边界、状态流转    │
│  Auth / Room / Booking / CheckIn / Credit        │
└─────────────────────────────────────────────────┘
        ▼
┌─────────────────────────────────────────────────┐
│  Mapper 层（MyBatis-Plus + 手写 SQL）            │
│  行锁 / 重叠查询 / 条件更新                       │
└─────────────────────────────────────────────────┘
        ▼
   MySQL（6 张表）   Redis（登录态 / 通知与提醒去重）

   业务模块（预约 / 签到 / 违约）
        │  事务提交后发消息
        ▼
   RabbitMQ  study.notify.exchange(topic) → study.notify.queue → 消费者
        │                                        │ 重试用尽
        │                                        ▼
        │                                  study.notify.dlq（死信留存）
        ▼
   notification 表  ◄──  通知服务（渲染正文 + 幂等落库）

   定时任务（每分钟）：超时未签到判违约 / 已到结束时间自动完成 / 提醒即将开始
```

### 目录结构

```
src/main/java/com/studyspace
├── common/        统一返回 Result、错误码 ResultCode、业务异常、全局异常处理
├── config/        SecurityConfig、MyBatis-Plus 自动填充
├── constants/     业务常量（预约编号前缀、违约类型、角色、MQ 队列与路由键）
├── controller/    Auth / User / Room / Booking / CheckIn / Violation / Notification
├── dto/           入参对象与分页包装 PageResult
├── entity/        User / Room / Seat / Booking / Violation / Notification
├── enums/         BookingStatus（含合法流转规则）、NotifyEvent、NotifyType
├── mapper/        MyBatis-Plus Mapper + 手写 SQL
├── mq/            RabbitMQ 配置、消息体、生产者、消费者、消息工厂
├── security/      JWT 工具、认证过滤器、Redis 会话仓库、当前用户工具
├── service/       业务接口与实现
├── task/          超时释放 / 到点完成 / 即将开始提醒
└── vo/            出参对象（不含密码等敏感字段）
```

---

## 核心设计

### 1. 时段重叠判定

两段时间有交集，当且仅当：

```
新的开始时间 < 已有的结束时间  且  新的结束时间 > 已有的开始时间
```

两端都是**严格小于 / 大于**。所以 `10:00–12:00` 与 `12:00–14:00` 是**不冲突**的——前后两位同学正好接上，写成 `<=` / `>=` 就会误判，这是该功能最容易出错的地方。

配合 `idx_seat_time (seat_id, start_time, end_time)` 索引，查询只扫目标座位的时间区间。

### 2. 并发预约与编号

先在独立事务内处理信用到期，再进入下单事务。下单先锁座位，再锁学生。两把锁都拿到之后才读取当前时间、查询自习室和复核次数、时段及冲突。MySQL 可重复读会沿用首次普通查询看到的数据，过早查询会漏掉排队期间刚提交的预约。

```sql
SELECT * FROM seat WHERE id = ? AND deleted = 0 FOR UPDATE;
SELECT * FROM `user` WHERE id = ? FOR UPDATE;
```

座位锁让同座请求排队，用户锁让同一学生预约不同座位时也按顺序检查。不同学生预约不同座位仍能并行。

首次切换编号前，在目标库核对下面的查询结果为空，历史数据保持原样。

```sql
SELECT id, booking_no FROM booking WHERE booking_no LIKE 'TMP-%' OR booking_no LIKE 'BK-%';
```

`booking_no` 非空且唯一。持有用户锁时先以 `TMP-用户ID` 插入，取得自增主键后在同一事务内按主键改为 `BK-预约ID`。任一步失败都回滚，提交后才发送成功通知。

### 3. 状态机：所有跳转只走一个出口

| 当前状态 | 含义 | 可流转到 |
| --- | --- | --- |
| `PENDING_CHECKIN` | 待签到 | `CHECKED_IN` / `CANCELLED` / `NO_SHOW` |
| `CHECKED_IN` | 使用中 | `COMPLETED` |
| `COMPLETED` | 已完成 | 终态 |
| `CANCELLED` | 已取消 | 终态 |
| `NO_SHOW` | 违约 | 终态 |

状态变更统一走 `BookingStatus.canTransitTo` 校验，且 UPDATE 语句一律带上 `AND status = 原状态`。并发场景下（比如学生点签到的同一秒定时任务判了违约），条件更新影响行数为 0，后到的操作直接放弃，不会把"使用中"改成"违约"这种脏数据。

### 4. 座位表状态 vs 预约表

座位表里的 `status` 只服务于座位图渲染；**能否预约永远以 `booking` 表的重叠查询为准**。两者不一致时以预约表为准——这条边界定清楚，能避免大量"座位显示空闲但订不上"的困惑。

### 5. 为什么不建时间片表

| 方案 | 数据量 | 逻辑 | 高并发性能 |
| --- | --- | --- | --- |
| 时间片（座位 × 半小时格子） | 5000 座 × 28 格 × 7 天 ≈ 98 万行 | 需定时预生成，漏生成就出错 | 好 |
| 起止时间 + 重叠 SQL（本项目） | 与真实预约数同量级 | 一条 SQL，直观可排查 | 够用 |

校园场景每天几百次预约，后者在正确性和可维护性上的收益远大于性能损失。

### 6. 自习室列表

每次查询直接从 MySQL 按状态、名称或楼栋筛选，按主键排序后分页。新增、修改、删除自习室或重新生成座位后，事务提交后的下一次查询就能看到变化。Redis 仅负责登录会话和安全计数、通知与提醒去重。

### 7. 通知为什么走 MQ，而不是在业务方法里直接写库

直接在 `create()` 里 `notificationMapper.insert()` 有两个绕不开的问题：

- **跟着业务事务走**：通知表任何异常都会把预约一起回滚，一个"附属功能"能拖垮主流程；
- **开新事务也一样**：`REQUIRES_NEW` 只是把回滚隔开，"写通知"的耗时仍然压在 HTTP 请求线程上。

走 MQ 之后，业务方法只负责把消息交给交换机然后立刻返回，落库、渲染文案、失败重试全在消费者线程完成。三个关键细节：

1. **提交后才发**：`NotifyProducer.publishAfterCommit()` 用 `TransactionSynchronization#afterCommit` 把投递挂在事务上。事务回滚时 `afterCommit` 根本不执行，不会发出"数据库里没有、学生却收到"的幽灵通知。
2. **投递失败不抛**：`convertAndSend` 外面套了 try-catch，只记 error 日志。RabbitMQ 挂掉时预约照样成功——通知是"尽力而为"，不是"必须成功"。
3. **消费去重**。用 `messageId` 在 Redis 占位 3 天。重复标记会跳过，插入过程抛错时尝试删除标记再重试。Redis 出错时继续处理，可能重复。发布没有事务发件箱，Redis 占位与数据库提交也不原子，不能保证零丢失或恰好一次。

**失败兜底**：消费抛异常 → 容器按 `spring.rabbitmq.listener.simple.retry` 重试（首次 + 2 次，1s/2s 退避）→ 仍失败则 reject 且不重回队列 → 按队列上的 `dead-letter-exchange` 转进 `study.notify.dlq`，管理台里能看到堆积，人工处理而不是悄悄丢掉。

**为什么"即将开始"提醒用定时扫描，不用延迟队列**：

- TTL + 死信只检查队头：先投"明天上午"（TTL 20h）、再投"今天下午"（TTL 2h），后者会被前者堵住，提醒直接迟到十几个小时；
- 延迟插件要额外装 `rabbitmq_delayed_message_exchange`，换台机器部署就得再装一遍。

定时扫描每分钟取 `[now+15min, now+16min)` 这一个左闭右开区间，把 `now` 截断到整分钟，正常逐分钟运行时相邻两轮首尾相接，停机可能漏提醒；重复执行的风险用 Redis 的 `notify:remind:{bookingId}` 标记兜住。

---

## 接口清单

统一前缀 `/api`，除注册和登录外均需 `Authorization: Bearer <token>`。

### 账号

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| POST | `/api/register` | 学号注册 | 公开 |
| POST | `/api/login` | 登录，返回 token | 公开 |
| POST | `/api/logout` | 退出，清除登录态使令牌立即失效 | 登录 |
| GET | `/api/users/me` | 查看本人资料 | 登录 |
| PUT | `/api/users/me` | 修改昵称 / 邮箱 / 手机号 | 登录 |
| PUT | `/api/users/me/password` | 修改密码（需原密码，改后旧令牌失效、需重新登录） | 登录 |

### 自习室与座位

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| GET | `/api/rooms?page=&size=&status=&keyword=` | 自习室列表（分页） | 登录 |
| GET | `/api/rooms/{id}` | 自习室详情 | 登录 |
| POST | `/api/rooms` | 新增自习室 | 管理员 |
| PUT | `/api/rooms/{id}` | 修改自习室 | 管理员 |
| DELETE | `/api/rooms/{id}` | 删除自习室 | 管理员 |
| GET | `/api/rooms/{id}/seats` | 座位布局与实时状态 | 登录 |
| POST | `/api/rooms/{id}/seats/batch` | 按行列批量生成座位 | 管理员 |
| GET | `/api/rooms/{id}/free-seats?date=&startTime=&endTime=` | 查询指定时段空闲座位 | 登录 |
| GET | `/api/rooms/{roomId}/recommended-seats?date=&startTime=&endTime=&limit=5` | 查询指定时段座位推荐 | 登录 |
| PUT | `/api/admin/seats/{id}` | 修改单座类型或启停状态 | 管理员 |
| GET | `/api/admin/bookings?page=&size=&date=&status=&keyword=` | 按预约日期、状态、学号或昵称筛选 | 管理员 |
| GET | `/api/admin/users?page=&size=&keyword=&status=` | 按学号、昵称或账号状态筛选 | 管理员 |
| GET | `/api/admin/users/{id}/credit` | 查看信用与近期违约 | 管理员 |
| PUT | `/api/admin/users/{id}/status` | 启用或禁用学生账号 | 管理员 |
| GET | `/api/admin/statistics?days=30` | 使用数据统计（近 7、30 或 90 天，含今天） | 管理员 |

### 预约

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| POST | `/api/bookings` | 创建预约 | 登录 |
| GET | `/api/bookings?page=&size=&status=` | 我的预约（分页） | 登录 |
| GET | `/api/bookings/{id}` | 预约详情 | 本人 / 管理员 |
| DELETE | `/api/bookings/{id}?reason=` | 取消预约 | 本人 / 管理员 |

### 签到签退

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| GET | `/api/bookings/{id}/check-in-code` | 获取签到码与窗口倒计时 | 本人 / 管理员 |
| POST | `/api/bookings/{id}/check-in` | 签到（需提交签到码） | 本人 |
| POST | `/api/bookings/{id}/check-out` | 签退 | 本人 |

### 违约与信用分

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| GET | `/api/violations/me/credit` | 查看信用分、禁约状态与可预约提示 | 登录 |
| GET | `/api/violations/me?page=&size=&type=` | 我的违约记录（分页） | 登录 |
| GET | `/api/violations?page=&size=&type=&revoked=&keyword=` | 全量违约记录（可搜学号 / 昵称） | 管理员 |
| POST | `/api/violations/{id}/revoke` | 撤销违约并返还信用分 | 管理员 |
| POST | `/api/violations/manual` | 管理员手动扣分 | 管理员 |

### 消息通知

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| GET | `/api/notifications?page=&size=&type=&unreadOnly=` | 我的通知（分页，可按分类筛选、只看未读） | 登录 |
| GET | `/api/notifications/unread-count` | 未读条数（消息中心角标） | 登录 |
| PUT | `/api/notifications/{id}/read` | 单条标记已读 | 本人 |
| PUT | `/api/notifications/read-all` | 全部标记已读，返回本次处理条数 | 登录 |

> 通知**只能由 MQ 消费端产生**，没有"新建通知"接口，避免前端伪造系统消息。接收人一律从令牌取，看不到别人的通知。

### 响应示例

```json
{ "code": 0, "message": "预约成功", "data": { "id": 12, "bookingNo": "BK20261125093015" } }
{ "code": 3004, "message": "该座位在所选时段已被预约", "data": null }
```

---

## 快速开始

### 快速启动（Docker Compose）

已有服务或数据卷时，请先按[虚拟机隔离验收说明](docs/acceptance/boot4.md)使用独立容器、端口和卷。

只在本机演示。使用 Docker Desktop 的 Linux 容器或 Docker Engine 和 Compose v2，确保能拉取镜像并访问 Maven、npm 仓库。主机的 3306、6379、5672、15672、8080、5173 端口应空闲，按北京时间演示。仓库根目录包含 `docker-compose.yml`，以下命令从这里执行。

1. 首次下载和构建可提前做。推荐先构建再启动，让签到窗口留给现场操作。

```bash
docker compose version
docker compose config --quiet
docker compose pull mysql redis rabbitmq
docker compose build app frontend
docker compose up -d
docker compose ps
docker compose logs --tail 60 app
```

2. 新 MySQL 卷第一次启动时自动执行 [sql/init.sql](sql/init.sql)，一次创建六张表并导入演示数据。等 MySQL、Redis、RabbitMQ 均为 healthy，后端日志显示 Started StudySpaceApplication 后，访问 [电脑端](http://127.0.0.1:5173/login) 或 [移动网页](http://127.0.0.1:5173/m/login)。如需一条命令从零构建并启动，使用 `docker compose up -d --build`。
3. Nginx 监听宿主机 5173 并将 `/api` 转发到 app:8080。MySQL 8 使用库 study_space，Redis 8.8.1 和 RabbitMQ 4.4.1-management 分别使用 6379 和 5672。[管理台](http://127.0.0.1:15672) 用本地样例账号 `guest / guest`，查看 `study.notify.queue` 是否有消费者。所有端口仅发布到本机回环地址。默认 MySQL root 密码 `123456`，首次创建卷前可设置 `MYSQL_ROOT_PASSWORD`、`RABBITMQ_USERNAME` 和 `RABBITMQ_PASSWORD`。不要将默认凭据或演示库用于公网部署。
4. 在根目录查看本次窗口和订单数。用完执行 `docker compose down`，保留数据卷。重启已有卷不会重新生成样例。

```bash
docker compose exec mysql mysql -uroot -p study_space -e "SELECT NOW(),start_time,start_time - INTERVAL 15 MINUTE AS opens,start_time + INTERVAL 15 MINUTE AS deadline FROM booking WHERE id=3; SELECT status,COUNT(*) FROM booking GROUP BY status"
```

**重新演示前注意数据安全。** `sql/init.sql` 会删除并重建 study_space 的六张业务表。仅对确认可丢弃的独立演示库使用。以下命令用于已运行的本地演示容器，先停写入端，在 MySQL 容器中执行已挂载脚本。重新登录，避免使用旧会话。若旧消息队列还有待消费数据，应先处理完再重置。不要在真实库运行，也不需要删除数据卷。

```bash
docker compose stop frontend app
docker compose exec mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" < /docker-entrypoint-initdb.d/001-init.sql'
docker compose up -d app frontend
```

### 在宿主机运行前后端

这是另一种启动方式。准备 JDK 21、Maven 3.9、Node.js 22 或 24 和 npm。不要同时运行占用同一端口的 app、frontend 容器。

```bash
docker compose up -d mysql redis rabbitmq
docker compose ps
# 等三项均健康后，在第一个终端运行
mvn spring-boot:run
```

```bash
# 第二个终端从仓库根目录运行
cd frontend
npm ci
npm run dev
```

本地环境默认连接 127.0.0.1，Vite 代理 5173 → 8080。如果覆盖了 Compose 默认密码，启动 Maven 前给本机进程设置对应的 `SPRING_DATASOURCE_PASSWORD`、`RABBITMQ_USERNAME`、`RABBITMQ_PASSWORD`。其他可覆盖项包括 `SPRING_DATASOURCE_URL`、`SPRING_DATASOURCE_USERNAME`、`REDIS_HOST`、`REDIS_PORT`、`REDIS_DB`、`REDIS_PASSWORD`、`RABBITMQ_HOST`、`RABBITMQ_PORT` 和 `RABBITMQ_VHOST`。不使用容器时，在空的本地演示环境启动上述同版本服务，在 MySQL 客户端从项目根目录执行 `source sql/init.sql`，再按这两个终端的步骤启动。

### 现场演示

- **校验数据。** 首次导入有 9 个账号、6 间自习室、68 个座位、16 笔预约和 8 条违约记录。预约覆盖待签到、使用中、已完成、已取消、未签到违约。违约含已撤销的临近取消。定时任务运行后状态会改变。以下均为本地虚拟数据。
- **先比较推荐。** 在两个独立浏览器会话中分别用张三和新同学登录，进入“三座对比室”，选导入次日 14:00–16:00，先不下单。张三只有一次靠窗记录，前三名为 B01 62、B03 55、A01 46。新同学依次为 B03 60、B01 52、A01 36。下单或签到改变占用与历史，先完成对比再操作。
- **同一新单走完全程。** 用新同学进入“签到演示室”，选择脚本末尾 first_slot 所在日期、对应开始时间和 60 分钟时长。取任一可用推荐座位并确认，在“我的预约”找到刚生成的单，使用本单四位码签到，确认变为使用中，再签退查看已完成和消息。预约开始必须在未来。常规时段请在导入后约 9 分钟内下单。若要展示冲突，先在三座对比室让两人都选中次日 14:00–16:00 的 B01，张三先提交，新同学随后提交。张三在签到演示室首档已有 A02 预约，该档用新同学下单。
- **时间边界。** 建议在北京时间 08:00–22:40 执行导入。脚本按导入分钟加 10 分钟排档。22:50–23:49 导入时，本日无法容纳该档一小时，改用次日 00:00，23:45 才进入签到窗口。23:50 后档位自然跨到次日。凌晨开门前签到的部分不计占用。错过新单的下单时间，可改用张三的预置 BK-3（A02）在开始前后 15 分钟内签到。超过截止请在独立演示库重新导入。
- **管理核对。** 用 A0001 进入预约管理，按学号找到新单，核查已完成。数据概览选 7 天，切换预约量与系统实际使用率。未过截止的订单暂不计入签到率，数秒使用可能显示为 0%，可在接口查看 usedMinutes。演示代取消时另选一笔未来待签到单。用到期同学查询信用，核对 50 分恢复为 60 分和一条通知。禁用、恢复可选无有效预约的学生。
- [论文图表与截图清单](docs/thesis/README.md) · [17 题答辩口述稿与五分钟演示](docs/thesis/defense.md)
- [本轮分项验收与执行范围](docs/acceptance/phase4.md)。本机实际运行了原生服务及前后端。Docker 镜像标签已查询，尚未在 Docker 环境启动验证。

### 并发抢座测试

`ConcurrentBookingTest` 用线程池和 `CountDownLatch` 同时发起请求，核对同座互斥、同人互斥、每日上限、相邻时段接续和 12 个不同座位的编号。另预置正式编号冲突，验证回滚后没有临时编号和成功通知。测试数据按本次创建的用户及房间清理。

测试使用本机 MySQL 的独立库 `study_space_test` 和 Redis 第 15 库。测试替换 RabbitMQ 发送端，关闭队列监听和定时任务，避免影响业务消息。首次运行时，可从已初始化的 `study_space` 复制六张空表。

```sql
CREATE DATABASE study_space_test CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
USE study_space_test;
CREATE TABLE user LIKE study_space.user;
CREATE TABLE room LIKE study_space.room;
CREATE TABLE seat LIKE study_space.seat;
CREATE TABLE booking LIKE study_space.booking;
CREATE TABLE violation LIKE study_space.violation;
CREATE TABLE notification LIKE study_space.notification;
```

在项目根目录运行以下命令。

```bash
mvn test
node --test frontend/test/*.test.js
npm --prefix frontend run build
```

## 前端界面（frontend）

前端在 `frontend/` 目录，Vue 3 + Vite + Element Plus，接口通过 5173 → 8080 的代理转发，无需额外配置跨域。

```bash
cd frontend
npm ci
npm run dev      # http://localhost:5173
npm run build    # 产物在 frontend/dist
```

学生端：自习室列表（带实时空闲统计）、选座预约（日期 + 时段 + 座位图）、我的预约（签到 / 签退 / 取消）、签到页（倒计时 + 4 位签到码）、信用分、消息中心、个人中心。

管理端支持查看概览、维护自习室与座位、检索预约和用户、处理违约。

- 在座位图点选单座可改类型、停用或启用。停用座位、禁用学生、关闭、维护或删除自习室前先锁定相关记录，存在待签到或使用中的预约时拒绝操作。缩短开放时间只检查落到新时段之外的有效预约。重建座位要求从未产生预约。
- 管理员可在预约开始前代取消待签到订单。提交后释放座位并通知学生，信用分不变。
- 只有学生账号能启停。禁用成功后清除登录会话，重新启用后需要重新登录。查看信用不会修改分数或触发恢复通知。

移动网页：学生端的手机布局在 `/m` 下，手机浏览器打开站点根路径会自动进入，电脑上可在用户菜单里点「手机版预览」。包含登录注册、自习室列表、选座预约、我的预约、签到签退、信用分、消息、我的等九个页面，底部标签栏导航，选座页用底部操作条和确认抽屉。

前端细节（目录结构、页面与接口对应关系、移动端说明、设计说明）见 [`frontend/README.md`](frontend/README.md)。

---

## 配置说明

业务阈值配置在 `application.yaml`。调整后需同步前端规则提示。

| 配置项 | 默认值 | 含义 |
| --- | --- | --- |
| `booking.daily-limit` | 3 | 每人每天最多预约次数 |
| `booking.min-duration-minutes` | 60 | 单次预约最短时长（分钟） |
| `booking.max-duration-minutes` | 240 | 单次预约最长时长（分钟） |
| `booking.advance-days` | 7 | 最多提前几天，含今天共 8 个日期 |
| `booking.cancel-free-minutes` | 15 | 开始前多少分钟以外取消免费 |
| `booking.check-in-early-minutes` | 15 | 签到窗口：开始前多少分钟开放 |
| `booking.check-in-late-minutes` | 15 | 签到窗口：开始后多少分钟截止 |
| `booking.credit-limit` | 60 | 低于该信用分禁止预约 |
| `booking.ban-days` | 7 | 低信用分解禁所需天数 |
| `violation.no-show-deduct` | 10 | 超时未签到扣分 |
| `violation.late-cancel-deduct` | 10 | 临近开始取消扣分 |
| `violation.manual-max-points` | 100 | 管理员手动扣分单次上限 |
| `notify.remind-minutes` | 15 | 预约开始前多少分钟发"即将开始"提醒 |
| `spring.rabbitmq.listener.simple.prefetch` | 10 | 消费者单次预取条数 |
| `spring.rabbitmq.listener.simple.retry.max-retries` | 2 | 首次失败后的重试次数，合计最多尝试 3 次 |
| `spring.rabbitmq.listener.simple.retry.initial-interval` | 1000 | 首次重试间隔，之后按 `multiplier` 递增 |
| `login.max-fail-times` | 5 | 连续登录失败几次锁定 |
| `login.lock-minutes` | 5 | 锁定时长 |
| `login.single-session` | true | 是否只允许一个有效会话 |
| `jwt.expire-minutes` | 120 | 令牌有效期 |

> 生产环境请把 `jwt.secret` 与数据库密码移到环境变量。

---

## 演示账号

**仅供本地演示。** 以下均为虚拟账号，仅在专用演示库使用。新同学和到期同学需手动输入学号。不同学生对比时使用两个浏览器会话。

| 学号 | 密码 | 角色 | 说明 |
| --- | --- | --- | --- |
| `A0001` | `123456` | ADMIN | 系统管理员 |
| `20230101001` | `123456` | STUDENT | 张三，信用分 100 |
| `20230101002` | `123456` | STUDENT | 李四，信用分 90 |
| `20230101003` | `123456` | STUDENT | 王五，信用分 50（禁约中，可演示信用分拦截） |
| `20230101004` | `123456` | STUDENT | 新同学，零历史，同一新单全流程 |
| `20230101005` | `123456` | STUDENT | 到期同学，首次查询信用触发恢复 |
| `20230101006` 至 `20230101008` | `123456` | STUDENT | 邻座甲、乙、丙，构造三座算例 |

---

## 开发进度

| 模块 | 状态 |
| --- | --- |
| 注册 / 登录 / 退出、JWT + Redis 会话 | ✅ |
| 个人资料、信用分查询 | ✅ |
| 自习室 CRUD、批量生成座位、座位布局 | ✅ |
| 空闲座位查询 | ✅ |
| 创建预约（冲突 / 重复 / 次数 / 信用分校验） | ✅ |
| 取消预约与扣分规则 | ✅ |
| 签到（窗口 + 签到码）、签退 | ✅ |
| 超时未签到自动违约、到点自动完成 | ✅ |
| 管理端单座编辑、预约筛选与代取消、用户信用与账号启停 | ✅ |
| 管理端违约记录查询与撤销 | ✅ |
| 修改密码（校验原密码，改后旧令牌立即失效） | ✅ |
| 自习室列表实时查询 | ✅ |
| 站内通知：MQ 异步投递、消息中心、已读管理 | ✅ |
| 预约提醒（开始前 15 分钟定时扫描 + MQ） | ✅ |
| 座位推荐（加权评分） | ✅ |
| 使用数据统计图表 | ✅ |
| Vue 3 前端页面 | ✅ |
