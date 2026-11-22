# -*- coding: utf-8 -*-
"""生成「每日售货」演示订单（近 14 天），输出 sql/03-demo-sales.sql 并直接导库。

订单号形如 SO20261108017：与既有种子数据同一套命名，靠 3 位流水避开冲突。
每个订单 1~2 个商品，订单金额 = Σ price × qty，保证报表的件数与金额都对得上。
"""
import random
import subprocess
from datetime import date, datetime, timedelta

random.seed(20261121)

PRODUCTS = {
    1: ("智能咖啡机 Pro K3", 1299.00),
    2: ("无线降噪耳机 Air", 899.00),
    3: ("智能手环 S5", 349.00),
    4: ("桌面空气净化器", 599.00),
    6: ("陶瓷马克杯 350ml", 39.00),
}
CUSTOMERS = [1, 2, 3, 11]
CARRIERS = ["顺丰速运", "京东物流", "中通快递"]

TODAY = date(2026, 11, 21)
DAYS = 14  # 含今天

rows_orders = []
rows_items = []

seq = 10
for offset in range(DAYS - 1, -1, -1):          # 从最早的一天开始生成
    day = TODAY - timedelta(days=offset)
    # 每天 2~4 单，周末略多一点，看起来像真实流量
    count = random.choice([2, 3, 3, 4])
    for _ in range(count):
        seq += 1
        order_no = "SO%s%03d" % (day.strftime("%Y%m%d"), seq)

        # 60% 单品，40% 两件
        if random.random() < 0.6:
            picks = [(random.choice(list(PRODUCTS)), random.choice([1, 1, 1, 2]))]
        else:
            p1, p2 = random.sample(list(PRODUCTS), 2)
            picks = [(p1, 1), (p2, random.choice([1, 1, 2]))]

        amount = sum(PRODUCTS[pid][1] * qty for pid, qty in picks)
        if len(picks) == 1:
            product_name = PRODUCTS[picks[0][0]][0]
        else:
            product_name = "%s 等 %d 件" % (PRODUCTS[picks[0][0]][0], len(picks))

        # 状态分布：大部分已完成/已签收，少量在路上与待发货，个别退款中
        status = random.choices(
            ["COMPLETED", "DELIVERED", "SHIPPED", "PAID", "REFUNDING"],
            weights=[40, 25, 20, 10, 5])[0]
        logistics_status = {
            "PAID": "PENDING", "SHIPPED": "IN_TRANSIT",
            "DELIVERED": "DELIVERED", "COMPLETED": "DELIVERED", "REFUNDING": "RETURNING",
        }[status]

        hour = random.randint(9, 21)
        minute = random.randint(0, 59)
        pay_time = datetime(day.year, day.month, day.day, hour, minute, 0)
        created_at = pay_time - timedelta(minutes=random.randint(5, 40))

        carrier = random.choice(CARRIERS)
        tracking = "SF%d" % random.randint(10 ** 11, 10 ** 12 - 1)
        info = {
            "PENDING": "商家已接单，等待揽收",
            "IN_TRANSIT": "快件已到达【杭州转运中心】",
            "DELIVERED": "快件已签收，签收人：本人",
            "RETURNING": "客户申请退款，快件退回中",
        }[logistics_status]

        rows_orders.append(dict(
            order_no=order_no, customer_id=random.choice(CUSTOMERS),
            product_name=product_name, amount=amount, status=status,
            pay_time=pay_time, carrier=carrier, tracking=tracking,
            logistics_status=logistics_status, info=info, created_at=created_at,
        ))

        for pid, qty in picks:
            name, price = PRODUCTS[pid]
            rows_items.append(dict(order_no=order_no, product_id=pid, name=name,
                                   price=price, qty=qty, subtotal=price * qty))


def q(value):
    return "'" + str(value).replace("'", "''") + "'"


lines = []
lines.append("-- 每日售货演示数据：近 14 天的订单与明细（可选导入）")
lines.append("-- 生成脚本：tools/gen-demo-sales.py；金额、件数、状态都能在「每日售货」页面直接看到")
lines.append("-- 可重复执行：order_no 唯一 + INSERT IGNORE，重复导入不会产生重复行")
lines.append("")
lines.append("INSERT IGNORE INTO orders (order_no, customer_id, product_name, amount, status, pay_time,")
lines.append("                           logistics_company, tracking_no, logistics_status, logistics_info, created_at)")
lines.append("VALUES")
values = []
for o in rows_orders:
    values.append("(%s, %d, %s, %.2f, %s, %s, %s, %s, %s, %s, %s)" % (
        q(o["order_no"]), o["customer_id"], q(o["product_name"]), o["amount"], q(o["status"]),
        q(o["pay_time"].strftime("%Y-%m-%d %H:%M:%S")), q(o["carrier"]), q(o["tracking"]),
        q(o["logistics_status"]), q(o["info"]), q(o["created_at"].strftime("%Y-%m-%d %H:%M:%S"))))
lines.append(",\n".join(values) + ";")
lines.append("")
lines.append("-- 明细：order_id 用订单号反查，product_id 直接用商品主键")
lines.append("INSERT IGNORE INTO order_item (order_id, product_id, product_name, price, quantity, subtotal)")
lines.append("VALUES")
values = []
for it in rows_items:
    values.append("((SELECT id FROM orders WHERE order_no = %s), %d, %s, %.2f, %d, %.2f)" % (
        q(it["order_no"]), it["product_id"], q(it["name"]), it["price"], it["qty"], it["subtotal"]))
lines.append(",\n".join(values) + ";")
lines.append("")

sql = "\n".join(lines)
out = "G:/super-ai/ai-cs-agent/sql/03-demo-sales.sql"
open(out, "w", encoding="utf-8").write(sql)

print("orders:", len(rows_orders), "items:", len(rows_items), "->", out)
print("日期范围:", min(o["pay_time"] for o in rows_orders), "~", max(o["pay_time"] for o in rows_orders))

# 导库（utf8mb4，避免中文乱码）
with open(out, "rb") as f:
    subprocess.run(["mysql", "-uroot", "-p123456", "-D", "cs_agent", "--default-character-set=utf8mb4"],
                   stdin=f, check=True)
print("imported")
