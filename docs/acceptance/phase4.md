# 第四阶段验收记录

2026-12-26，基线 `517dfe4`。本次测试在 Windows、JDK 21（编译目标 17）、Maven 3.9.4、Node 24.18.0、MySQL 8.0.42、Redis 8.8.1、RabbitMQ 4.4.1 / Erlang 27.3.4.20 下运行。Chrome 桌面浏览器逐页操作，移动端走 `/m` 网页，未做真机兼容性测试。页面编号按 [路由表](../../frontend/src/router/index.js) 排列，重定向没有单独页面。

## 自动测试与构建

| 运行入口 | 本轮实测 | 覆盖范围 |
|---|---|---|
| `mvn -o -Dspring.data.redis.port=16389 -Dspring.data.redis.password= test` | 88 通过，失败、错误、跳过均 0 | 独立库 study_space_test，临时 Redis 第 15 库。常规测试替换 RabbitTemplate，不用于证明 MQ 联通 |
| `node --test frontend/test/*.test.js` | 修复文案前后均 10 通过 | 时段、选座请求、图表和百分数 |
| frontend 中 `npm run build` | 两次均成功，修正后 9.58 秒 | Vite 5.4.21 |
| `mvn -o -DskipTests package` | 构建成功 | 下方联调用此包启动，无测试替身。离线运行要求本机已有依赖 |

## RabbitMQ 实际链路

在独立样例库 study_space_p4_517 启动后端，使用独立 RabbitMQ 节点 15673、Redis 16390 和 Vite 5173 代理。初始化通知最大编号为 5。使用学生会话调用业务接口，实际从 `study.notify.exchange` 经 `notify.#` 到 `study.notify.queue`。逐条匹配 NotifyProducer 和 NotifyConsumer 的 messageId，再比对 NotificationServiceImpl 日志与 MySQL 通知行。时间为北京时间，以下为当时记录，不是演示脚本的固定编号。

| 编号和准备 | 操作和预期 | 生产、消费同一 messageId | 实际通知行 |
|---|---|---|---|
| Q1 李四，次日 10–11 时，座位 103 | POST /api/bookings，预约成功 | BOOKING_CREATED · 4d8471ee-4533-414a-b156-4a913205bfae | 20:58:57，id 6，user 3，BOOKING，预约成功，BK-10 |
| Q2 同一人，距开始超过 15 分钟 | DELETE /api/bookings/10，取消免扣 | BOOKING_CANCELLED · cbf8bbd3-38c9-467b-a3b9-3d6886e9c921 | 20:58:57，id 7，user 3，BOOKING，预约已取消，订单变 CANCELLED |
| Q3 王五 50 分，预置禁约已到期 | 登录并查 GET /api/violations/me/credit，预期恢复一次 | CREDIT_CHANGED · 0f78f198-df43-4ad7-bd3f-307e4a68d831 | 20:58:57，id 8，user 4，CREDIT，信用分变动，60 分、ban_until 为空 |

三类各新增一行。notification 表没有 messageId 列，消息编号只能在收发日志之间核对。该结果仅覆盖正常链路。复现时在独立库记录起始 id，完成上述操作后按以下两条 SQL 检查。Q3 需在查询前将低分测试账号的禁约时间设为过去，隔离后续的超时扣分场景。

```sql
SELECT id, user_id, title, type, create_time FROM notification WHERE id > 5 ORDER BY id;
SELECT id, credit_score, ban_until FROM user WHERE id = 4;
```

## Chrome 逐页走查

仅列实际执行的操作。预约时选择次日，签到签退使用另外准备的窗口内订单。表内没有标注问题的项目在该范围内通过。注册只验证空表单，不创建账号。

| 编号与页面 | 输入、操作和预期 | 实际结果与证据 |
|---|---|---|
| P1 /login | 选张三并登录，应回首页 | 登录成功，显示张三、学号和房间 |
| P2 /register | 空表单注册应拦截 | 提示学号、昵称、密码和确认密码 |
| P3 /home | 查看开放房间和待办 | 3 间可约，显示三楼待签到入口 |
| P4 /rooms/1 | 当天无时段，切次日 08–10 时，选首位 A01 下单 | 5 项推荐，A01 56 分，回执成功，座位变已约，新增 BK-13 |
| P5 /bookings | 核对状态与入口 | 原 2 单，可去签到。下单后 3 单，含次日 A01 |
| P6 /bookings/3/checkin | 预置窗口内 A02，填码签到再签退 | 使用中转已完成，数据库 21:00:44 签到、21:01:07 签退 |
| P7 /credit | 查看满分学生 | 100 分，允许预约，无违约 |
| P8 /notifications | 查看张三初始消息 | 2 条，含预约成功与已完成 |
| P9 /profile | 核对可编辑范围 | 学号禁用，昵称等可编辑，未改资料 |
| M1 /m/login | 李四手动登录 | 进入移动首页，重新登录后可回消息页 |
| M2 /m/register | 空表单提交应拦截 | 提示学号需 4–20 位字母或数字 |
| M3 /m/home | 核对开放列表和当前安排 | 3 间，四楼 A04 待签到 |
| M4 /m/rooms/2 | 明天 08–10 时，点首位推荐后确认 | 5 项推荐，A03 为 68 分，回执成功，生成 BK-15 |
| M5 /m/bookings | 查看已完成、取消、违约和新单 | 显示上述状态，新增 A03 待签到。取消提示发现 D1，已改，弹窗未逐秒重测 |
| M6 /m/bookings/11/checkin | A04 输入本单四位码，确认签退 | 已完成，数据库 21:02:56 签到、21:03:05 签退 |
| M7 /m/credit | 核对取消规则与明细 | 发现 D1。复测显示扣 10 分，90 降至 80，近 2 条违约 |
| M8 /m/notifications | 查看 Q1、Q2 和临近取消 | 4 条未读，含预约成功、免费取消及扣 10 分的取消提醒 |
| M9 /m/profile | 核对学号对应的信用与入口 | 李四信用详情可达，分值随扣分变为 80，退出回登录 |
| A1 /admin/dashboard | 管理员 A0001，切到系统实际使用率 | 近 30 天 11 单、签到率 40%、取消率 9.1%、违约 8 条。三楼 0.1%，全系统四舍五入为 0%，维护室显示暂无数据 |
| A2 /admin/rooms | 核对列表与维护状态 | 三间开放、一间维护，显示编辑和座位入口 |
| A3 /admin/bookings | 搜索 20230101001 | 只显示张三 3 条，BK-13 有代取消入口。实际代取消由 AdminHttpTest 验证 |
| A4 /admin/users | 对比两种角色操作 | 管理员仅信用详情，学生有查预约、禁用等入口。写操作由 AdminHttpTest 验证 |
| A5 /admin/violations | 核对两笔新违约类型 | 李四临近取消、王五超时未签到，显示撤销和手动扣分入口，未撤销 |

## 权限、超时与并发

- S1 张三通过接口读取李四订单 15，预期无权，实际业务码 403。将李四的通知 6 标为已读，接口返回 false，库中 user_id=3、is_read=0 前后不变。
- S2 预置超过签到截止的订单 12，定时任务处理后实际为 NO_SHOW，扣 10 分，21:00 通知 9 入库。王五在 Q3 后因此回到 50 分。
- S3 [AdminHttpTest](../../src/test/java/com/studyspace/AdminHttpTest.java) 9 项通过，含未登录 401、学生访问管理接口 403、禁用后失效、代取消免罚及座位状态校验。[CheckInConflictTest](../../src/test/java/com/studyspace/CheckInConflictTest.java) 8 项通过，[CreditRecoveryTest](../../src/test/java/com/studyspace/CreditRecoveryTest.java) 9 项通过。

[ConcurrentBookingTest](../../src/test/java/com/studyspace/ConcurrentBookingTest.java) 本轮 6 项通过。下表来自测试通过的断言，终态取清理前的有效单数，不是生产吞吐量。

| 场景 | 并发请求 | 成功 | 业务失败 | 数据库终态 |
|---|---:|---:|---|---|
| 同座同时 | 12 | 1 | 11 × 3004 | 1 单 |
| 同人同时不同座 | 2 | 1 | 1 × 3005 | 1 单 |
| 已有两单争最后一次 | 2 | 1 | 1 × 3006 | 当日 3 单 |
| 同座相邻时段 | 2 | 2 | 无 | 2 单 |
| 不同人不同座 | 12 | 12 | 无 | 12 个不同正式编号，无临时号 |

第六项人为制造正式编号冲突，事务回滚，仅余原单，无成功消息。

## 缺陷及范围

D1 移动信用说明及取消弹窗默认显示 5 分，两端弹窗用“不足”漏掉恰好 15 分钟。隔离库直接预置开始前 8 分钟的单 14 后调用取消，实际 LATE_CANCEL 扣 10 分，通知 11 入库。此单仅测取消，预置结束跨日，未走下单校验。前端按现行默认配置统一显示 10 分和“不超过”，不改变后端扣分。阈值在前后端分开维护，配置变化时需同步。

D2 Compose 原用 Redis 7 与 RabbitMQ 3，现按实际运行值固定为 8.8.1 与 4.4.1-management，Docker Hub 官方标签查询均为 active。本机无 Docker，未运行容器。D3 原预置待签到时间固定 15 点，晚间无法演示，后续由演示数据解决。

## 最终演示数据复验

第 2 步使用最终版 [初始化脚本](../../sql/init.sql) 创建独立库 study_space_p4_final。测试只替换目标库名并令重名创建失败。为覆盖白天的首档场景，导入会话与测试 JVM 统一用 UTC，未改机器时间。以下时刻为 UTC，实际部署按 Asia/Shanghai。通过 Vite 代理请求真实接口，未把这轮记成第二次浏览器走查。

- 初始 9 人、6 室、68 座。待签到 7、使用中 1、已完成 1、未签到违约 5、已取消 2。违约表为 5 条未签到、2 条人工扣分和 1 条已撤销的临近取消。查询跨日、超出房间开放时间及不在 60–240 分钟范围的订单，返回 0 行。
- 次日三座对比室 14–16 时，张三 B01/B03/A01 得 62/55/46 分，新同学 B03/B01/A01 得 60/52/36 分。
- 15:20:54 导入，首档 15:30。新同学登录，先查空位与推荐，再选签到演示室 A01，创建 15:30–16:30 的 BK-17。15:21:08 使用本单码签到，15:21:20 签退。订单从 PENDING_CHECKIN 经 CHECKED_IN 到 COMPLETED，管理端 7 天接口该室 2 单，累计 0.2 座位分钟，使用率按一位小数舍入为 0%。到期同学查询信用后 60 分、允许预约，通知 7 已入库。
- 对最终 SQL 的时间计算分别传入 00:01、08:11、22:49、22:50、23:45、23:59，起点依次为 00:11、08:21、22:59、次日 00:00、次日 00:00、次日 00:09。另用已有 SnakeYAML 解析出 Compose 的 5 项服务。未执行 Docker 容器启动。
