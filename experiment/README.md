# 座位推荐对比实验

在项目根目录运行以下命令。已保存输入时可直接运行第二条。实验只读写实验目录的 CSV，无需数据库。

```shell
mvn -Dtest=ExperimentDataTest test
mvn -Dtest=SeatRecommendationExperimentTest,OriginalScoreTest test
```

[输入与随机顺序](input/README.md) · [原版依据](baseline/README.md) · [历史查询日志摘录](recommendation-sql.txt) · [结果表](summary/README.md)

## 复核方法

1. 每个种子、每档负载只读取一份请求，按文件顺序重放。各组每天从空座开始，采用相同的冲突判断。首尾相接允许接续，有空位时总是接受第一名且用到结束。用户历史不变，评分看不到预设偏好标签。每次容量为 60 × 14 × 60 × 7 = 352,800 座位分钟。
2. A 使用页面的 SeatScoreCalculator 和同分顺序。B 只比偏好分，C 只比时间分，两组同分按座号。D 使用原频次加位置分，同分按行列，CSV 的双因素权重留空。只需选第一名，因此逐个比较候选即可。
3. 对每条原始记录，用 candidates / requests 算预约成功率，也就是有候选请求占比。用 hits / candidates 算偏好满足率，也就是首位命中率。用 hits / requests 算全请求偏好满足率。三者按单次实验核对乘积关系。分母为零显示“暂无数据”。
4. 日终逐座检查开门到首单、相邻订单之间、末单到关门的空档。只统计大于 0 且短于 60 分钟的空档，七天合计 fragments 除以 7。利用率为 bookedMinutes / capacityMinutes。
5. 先执行调权，按三档各自的五次均值等权选择。程序在读取评价种子前检查默认权重是否已同步。汇总 CSV 保留八位小数，筛选使用内存中的完整精度。重新运行会覆盖原始和汇总 CSV，下方中文结果表记录此次运行。

样本标准差按方案留到论文阶段。实验期间类型固定，实际系统按座位当前类型汇总历史，管理员改变类型会影响历史归类。
