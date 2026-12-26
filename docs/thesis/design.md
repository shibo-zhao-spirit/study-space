# 设计与实现配图

以下图号是论文排版建议。可在支持 Mermaid 的 Markdown 编辑器中直接改节点文字和连线。第 3 章说明设计，第 4 章配合真实操作说明实现。依据为 [服务层](../../src/main/java/com/studyspace/service)、[映射层](../../src/main/java/com/studyspace/mapper)、[路由](../../frontend/src/router/index.js) 和 [六表定义](../../sql/init.sql)。

## 图 3-1　系统架构

```mermaid
flowchart TB
  PC[学生电脑网页] --> Vue[Vue 3 · Pinia · Element Plus]
  Mobile[学生移动网页] --> Vue
  Admin[管理员电脑网页] --> Vue
  Vue -->|Axios 请求 /api| Proxy[开发用 Vite 代理 / 部署用 Nginx]
  Proxy --> Auth[Spring Security · JWT 校验与权限控制]
  Auth -->|会话白名单| Cache[(Redis)]
  Auth --> Web[Spring MVC 控制器]
  Web --> Logic[预约、签到、信用、推荐与统计服务]
  Job[定时任务] -->|超时判定与到期完成| Logic
  Job -->|提醒去重| Cache
  Logic --> Mapper[MyBatis-Plus 与 SQL]
  Mapper --> DB[(MySQL · 六张业务表)]
  Logic -->|登录失败计数与会话| Cache
  Logic -->|事务提交后投递| Pub[NotifyProducer]
  Job -->|签到提醒| Pub
  Pub --> MQ[RabbitMQ 主题交换机]
  MQ -->|notify.#| Queue[study.notify.queue]
  Queue --> Consumer[NotifyConsumer 与通知服务]
  Consumer -->|消息编号去重| Cache
  Consumer -->|写入 notification| Mapper
  Queue -->|消费失败且拒绝重入| Dead[死信交换机与死信队列]
```

消息中心通过 HTTP 查询本人的通知。图中实线表示调用或消息流向，响应沿请求方向返回。主业务写入与异步通知分别提交。

## 图 3-2　功能模块

```mermaid
flowchart TB
  Root[自习室预约与座位调度系统] --> S[学生网页]
  Root --> A[管理员网页]
  Root --> T[后台自动处理]
  S --> S1[注册、登录、资料与密码]
  S --> S2[检索房间、查空位与查看推荐]
  S --> S3[自主选座、预约记录与取消]
  S --> S4[四位码签到与签退]
  S --> S5[信用、违约记录与站内通知]
  A --> A1[数据概览与各室对比]
  A --> A2[自习室、布局与单座维护]
  A --> A3[预约检索与代取消]
  A --> A4[用户启停与信用查询]
  A --> A5[违约撤销与手动扣分]
  T --> T1[签到提醒与超时释放]
  T --> T2[到期自动完成]
  T --> T3[异步通知入库]
```

信用到期恢复由业务调用触发。对照实验在测试目录离线运行，不是用户菜单功能。

## 图 3-3　六张表的逻辑关系

```mermaid
erDiagram
  ROOM ||--o{ SEAT : contains
  SEAT ||--o{ BOOKING : reserved_for
  USER ||--o{ BOOKING : places
  USER ||--o{ NOTIFICATION : receives
  USER ||--o{ VIOLATION : incurs
  USER o|--o{ VIOLATION : operates
  BOOKING o|--o{ VIOLATION : relates_to
  USER {
    bigint id PK
    varchar student_no UK
    varchar password
    varchar nickname
    varchar email
    varchar phone
    varchar role
    int credit_score
    datetime ban_until
    tinyint status
  }
  ROOM {
    bigint id PK
    varchar name
    varchar building
    int floor
    time open_time
    time close_time
    int seat_count
    varchar status
    varchar description
    tinyint deleted
  }
  SEAT {
    bigint id PK
    bigint room_id
    varchar seat_no
    int row_no
    int col_no
    varchar seat_type
    varchar status
    tinyint deleted
  }
  BOOKING {
    bigint id PK
    varchar booking_no UK
    bigint user_id
    bigint seat_id
    datetime start_time
    datetime end_time
    varchar status
    varchar check_in_code
    datetime check_in_time
    datetime check_out_time
    varchar cancel_reason
  }
  VIOLATION {
    bigint id PK
    bigint user_id
    bigint booking_id
    varchar type
    int deduct_score
    datetime happen_time
    varchar reason
    tinyint revoked
    datetime revoke_time
    bigint operator_id
  }
  NOTIFICATION {
    bigint id PK
    bigint user_id
    varchar title
    varchar content
    varchar type
    tinyint is_read
    datetime read_time
  }
```

省略各表共有的 create_time 和 update_time。seat 在同一 room_id 下的 seat_no 唯一。连线表示逻辑关联，脚本未声明物理外键。violation.user_id 是被扣分人，operator_id 是可空的操作人。手动扣分可无 booking_id。通知仅通过 user_id 关联接收人，没有预约外键或消息编号列。

## 图 3-4　预约状态

```mermaid
stateDiagram-v2
  [*] --> PENDING_CHECKIN : 下单提交
  PENDING_CHECKIN --> CANCELLED : 开始前取消
  PENDING_CHECKIN --> NO_SHOW : 超过截止仍未签到
  PENDING_CHECKIN --> CHECKED_IN : 签到成功
  CHECKED_IN --> COMPLETED : 主动签退或到期完成
  CANCELLED --> [*]
  NO_SHOW --> [*]
  COMPLETED --> [*]
```

## 图 4-1　学生预约与提交复核

```mermaid
flowchart TD
  A[登录后选房间、日期与时段] --> B[查询空位和推荐]
  B --> C{有可选空位吗}
  C -->|否| A
  C -->|是| D[选择推荐座位或手动选座]
  D --> E[提交座位和起止时刻，取登录人身份]
  E --> F[单独提交到期信用恢复]
  F --> G[下单事务先锁座位，再锁学生]
  G --> H{账号、信用、房间和座位可用吗}
  H -->|否| R[拒绝并回滚下单事务]
  H -->|是| I{时间、每日上限、座位及本人冲突检查通过吗}
  I -->|否| R
  R --> A
  I -->|是| J[插入待签到单，取得自增主键]
  J --> K[正式编号改为 BK- 加主键]
  K --> L[事务提交，尝试投递预约通知]
  L --> M[页面显示预约结果与四位签到码]
```

推荐失败时仍能手选已返回的空位。插入或编号回写失败时整个下单事务回滚，已独立提交的信用恢复保留。

## 图 4-2　签到、签退与超时

```mermaid
flowchart TD
  P[待签到] --> A[提交本人预约号与四位码]
  A --> B[定位座位，锁座位和学生，重新读单]
  B --> C{本人、状态、资源、签到窗口及码均通过吗}
  C -->|否| X[本次签到失败，不变更本单]
  C -->|是| D{同人或同座有未到期的使用中订单吗}
  D -->|是| X
  D -->|否| E[将已到期的前单按原结束时间完成]
  E --> F{待签到条件更新成功吗}
  F -->|否| X
  F -->|是| G[记录实际签到时间，进入使用中]
  G --> H[本人签退，时间不超过预约结束]
  G --> I[到点自动完成或由接续签到收尾]
  H --> J[按使用中条件更新为已完成]
  I --> J
  P -->|开始前取消| K[已取消，学生临近取消扣分，管理员代取消免扣]
  P -->|严格超过截止且仍待签到| L[定时任务锁学生并按原状态更新]
  L -->|成功| M[未签到违约、扣分、释放座位并尝试通知]
```

签到窗口为开始前后各 15 分钟，端点都能签到。每次状态更新仍检查原状态。本人手动签退与自动完成的通知行为有区别。

## 图 4-3　可用座位推荐

```mermaid
flowchart TD
  A[输入登录人、房间、日期与时段] --> B[校验开放状态、时段规则和当日次数]
  B --> C[查未停用座位、本人历史类型次数和本室当日有效预约]
  C --> D[按座位归集当日预约]
  D --> E{还有候选座位吗}
  E -->|有| F{与待签到或使用中订单重叠吗}
  F -->|是| E
  F -->|否| G[找最近前单结束和后单开始]
  G --> H[结合开关门与当天可约起点计算左右空档]
  H --> I[按短空档与相接情况给时间分]
  I --> J[偏好分为 100 乘该类型次数加一，再除以总次数加三]
  J --> K[综合分为偏好分乘 0.6 加时间分乘 0.4]
  K --> E
  E -->|无| L[按综合分、时间分、偏好分降序，再按座号升序]
  L --> M[最多返回五项及理由，由学生决定]
```

偏好分 = 100 × (该类型次数 + 1) ÷ (总次数 + 3)。使用中和已完成订单计入历史，按座位当前类型归类。同分前不舍入。两个短空档得 20 分，一个得 40 分。没有短空档时，两侧相接得 100 分、单侧相接得 80 分、其余得 60 分。当天左边界需考虑下一可预约档。

## 图 4-4　两人竞争同一座位的时序

```mermaid
sequenceDiagram
  participant A as 学生甲请求
  participant DB as MySQL
  participant B as 学生乙请求
  participant MQ as 通知交换机
  A->>DB: 事务甲锁定目标座位行
  B->>DB: 事务乙请求同一座位行，等待
  A->>DB: 锁甲的学生行，检查时段、次数与冲突
  A->>DB: 插入待签到单并回写编号，提交释放锁
  DB-->>B: 获得目标座位行锁
  A->>MQ: 提交后尝试投递
  B->>DB: 锁乙的学生行，再查重叠
  DB-->>B: 同座重叠数大于零
  B->>DB: 回滚，不新增订单
  Note over B,DB: 乙收到业务码 3004
```

这是甲先获得锁时的一种执行顺序。若请求来自同一学生的不同座位，串行复核发生在学生行。消息投递和乙获得锁之间没有先后保证。
