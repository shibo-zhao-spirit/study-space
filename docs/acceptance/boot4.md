# 在虚拟机中隔离验收

仓库原有 Compose 文件指定了固定容器名和卷名。只改项目名仍会复用原卷。请在虚拟机中的独立源码目录执行以下 Bash 命令，始终同时指定两个文件。覆盖配置只向虚拟机回环地址开放网页和 RabbitMQ 管理台。验收不需要手工导入 SQL，原卷也不需要清理。

建议使用 Docker Compose v2.26.1 或更新版本，需支持 `!override` 和 `!reset`。先确认虚拟机上的 Docker 上下文、端口和卷名。若出现同名资源或端口占用，停止操作并换用空闲资源，不要移除已有资源。

```bash
docker context show
docker compose version
project="studycheck$(date +%Y%m%d%H%M%S)"
echo "$project"
dc() { docker compose -p "$project" -f docker-compose.yml -f compose.acceptance.yaml "$@"; }
dc config --quiet
dc config --volumes
docker volume ls --filter "name=${project}-check-"
docker ps -a --filter "name=${project}-check-"
ss -lnt | grep -E ':(15173|25673) ' || true
```

确认检查命令没有列出现有同名卷、容器或监听端口后，在同一个终端执行以下命令。

```bash
dc up -d --build
dc ps
dc logs --tail=100 app
dc exec app java -version
dc exec rabbitmq rabbitmqctl list_queues name consumers messages_ready
curl -fsS http://127.0.0.1:15173/login
curl -i http://127.0.0.1:15173/api/users/me
```

1. 确认三个中间件 healthy，应用已打印 Started StudySpaceApplication，Java 为 21。前端应返回 HTML，匿名请求应返回 401 JSON，study.notify.queue 至少有一个消费者。
2. 在虚拟机浏览器打开 [电脑端](http://127.0.0.1:15173/login) 和 [移动端](http://127.0.0.1:15173/m/login)。若使用 SSH，在本机转发 15173 到虚拟机的 127.0.0.1:15173。使用 README 中不同的演示账号或新注册学生，避免同账号互踢。
3. 两名学生同时预约明天同一座位的相同时段，核对仅一人成功、占用状态及成功通知。成功方取消后应释放座位并收到一条取消通知。另选处于签到窗口内的演示订单测试签到、签退。退出后访问个人接口应重新要求登录。
4. 管理员登录检查概览及预约列表。确认学生不能访问管理接口，正常消息无死信积压。记录页面结果、容器状态和日志。
5. 保存项目名。验收结束后在同一个终端执行 `dc stop`，保留所有数据卷。需要恢复时用同一项目名和两个配置文件执行 `dc start`。

## 依赖说明

- 根据 [Spring Boot 迁移指南](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide) 使用 Web MVC 和专用测试 starter。MVC 与通知采用 Jackson 3，日期注解仍属于 com.fasterxml.jackson.annotation。JJWT 0.12.7 的运行时适配器继续使用 Jackson 2。
- 按 [4.2 发布说明](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.2-Release-Notes) 使用 spring-boot-starter-rabbitmq 维持 AMQP 0-9-1。消费重试次数为 2，加首次共 3 次。队列、交换机和路由键沿用原设置。
- [MyBatis-Plus 官方安装说明](https://baomidou.com/getting-started/install/) 提供 Boot 4 对应的 starter。原有批量查询调用改为同一接口的 selectByIds。业务表结构、登录与预约规则、缓存键和前端代码保持原样。
