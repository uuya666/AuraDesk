package com.example.csagent.report.mapper;

import com.example.csagent.report.dto.SalesDayAgg;
import com.example.csagent.report.dto.SalesDetailRow;
import com.example.csagent.report.dto.SalesQtyAgg;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

/**
 * 售货报表的读模型。
 *
 * <p>三处口径要一致，所以状态集合写成常量拼进 SQL（不走 {@code #{} }，它只能传值不能传列/列表）：
 * 售货 = 已付款及之后的所有状态，退款中单独统计成一列，不进净销售额。
 *
 * <p>归日一律用 {@code DATE(COALESCE(pay_time, created_at))}：
 * 售货看的是成交那天，不是下单那天；早期数据没有 pay_time 时退回下单时间，保证不丢单。
 */
public interface SalesReportMapper {

    /** 计入报表的订单状态 */
    String SALES_STATUSES = "'PAID','SHIPPED','DELIVERED','COMPLETED','REFUNDING'";

    /** 按天汇总金额、单数、客户数 */
    @Select("""
            SELECT DATE(COALESCE(pay_time, created_at))                            AS day,
                   COUNT(*)                                                        AS order_count,
                   COUNT(DISTINCT customer_id)                                     AS customer_count,
                   COALESCE(SUM(amount), 0)                                        AS amount,
                   COALESCE(SUM(CASE WHEN status = 'REFUNDING' THEN amount END), 0) AS refund_amount
            FROM orders
            WHERE status IN (""" + SALES_STATUSES + """
            )
              AND DATE(COALESCE(pay_time, created_at)) BETWEEN #{start} AND #{end}
            GROUP BY day
            ORDER BY day
            """)
    List<SalesDayAgg> dailyAgg(@Param("start") LocalDate start, @Param("end") LocalDate end);

    /**
     * 按粒度（日/周/月/年）汇总金额、单数、客户数。
     *
     * <p>分组键统一归一成「周期起始日」：周=周一、月=1 号、年=1 月 1 号，
     * 前端拿它当横坐标、再按粒度自己生成展示标签即可。客户数在组内 {@code COUNT(DISTINCT)}，
     * 跨天不会重复计。{@code g} 是枚举名（DAY/WEEK/MONTH/YEAR），
     * SQL 里用 {@code <choose>} 选表达式，不接受或拼接用户原始输入，无注入风险。
     */
    @Select("""
            <script>
            SELECT
            <choose>
              <when test='g == "WEEK"'>DATE_SUB(DATE(COALESCE(pay_time, created_at)), INTERVAL WEEKDAY(COALESCE(pay_time, created_at)) DAY)</when>
              <when test='g == "MONTH"'>DATE_SUB(DATE(COALESCE(pay_time, created_at)), INTERVAL (DAYOFMONTH(COALESCE(pay_time, created_at)) - 1) DAY)</when>
              <when test='g == "YEAR"'>STR_TO_DATE(CONCAT(YEAR(COALESCE(pay_time, created_at)), '-01-01'), '%Y-%m-%d')</when>
              <otherwise>DATE(COALESCE(pay_time, created_at))</otherwise>
            </choose>                                                              AS day,
                   COUNT(*)                                                        AS order_count,
                   COUNT(DISTINCT customer_id)                                     AS customer_count,
                   COALESCE(SUM(amount), 0)                                        AS amount,
                   COALESCE(SUM(CASE WHEN status = 'REFUNDING' THEN amount END), 0) AS refund_amount
            FROM orders
            WHERE status IN (""" + SALES_STATUSES + """
            )
              AND DATE(COALESCE(pay_time, created_at)) BETWEEN #{start} AND #{end}
            GROUP BY 1
            ORDER BY 1
            </script>
            """)
    List<SalesDayAgg> periodAgg(@Param("start") LocalDate start,
                                @Param("end") LocalDate end,
                                @Param("g") String granularity);

    /** 按天汇总件数：单独一条 SQL，避免和金额 join 后金额被重复累加 */
    @Select("""
            SELECT DATE(COALESCE(o.pay_time, o.created_at)) AS day,
                   COALESCE(SUM(it.quantity), 0)            AS quantity
            FROM orders o
                     JOIN order_item it ON it.order_id = o.id
            WHERE o.status IN (""" + SALES_STATUSES + """
            )
              AND DATE(COALESCE(o.pay_time, o.created_at)) BETWEEN #{start} AND #{end}
            GROUP BY day
            ORDER BY day
            """)
    List<SalesQtyAgg> dailyQty(@Param("start") LocalDate start, @Param("end") LocalDate end);

    /** 按粒度（日/周/月/年）汇总件数，分组键同 {@link #periodAgg} */
    @Select("""
            <script>
            SELECT
            <choose>
              <when test='g == "WEEK"'>DATE_SUB(DATE(COALESCE(o.pay_time, o.created_at)), INTERVAL WEEKDAY(COALESCE(o.pay_time, o.created_at)) DAY)</when>
              <when test='g == "MONTH"'>DATE_SUB(DATE(COALESCE(o.pay_time, o.created_at)), INTERVAL (DAYOFMONTH(COALESCE(o.pay_time, o.created_at)) - 1) DAY)</when>
              <when test='g == "YEAR"'>STR_TO_DATE(CONCAT(YEAR(COALESCE(o.pay_time, o.created_at)), '-01-01'), '%Y-%m-%d')</when>
              <otherwise>DATE(COALESCE(o.pay_time, o.created_at))</otherwise>
            </choose>                                              AS day,
                   COALESCE(SUM(it.quantity), 0)                   AS quantity
            FROM orders o
                     JOIN order_item it ON it.order_id = o.id
            WHERE o.status IN (""" + SALES_STATUSES + """
            )
              AND DATE(COALESCE(o.pay_time, o.created_at)) BETWEEN #{start} AND #{end}
            GROUP BY 1
            ORDER BY 1
            </script>
            """)
    List<SalesQtyAgg> periodQty(@Param("start") LocalDate start,
                                @Param("end") LocalDate end,
                                @Param("g") String granularity);

    /** 区间内涉及的客户数（去重；不能把每天的客户数相加，同一个客户会重复计） */
    @Select("""
            SELECT COUNT(DISTINCT customer_id)
            FROM orders
            WHERE status IN (""" + SALES_STATUSES + """
            )
              AND DATE(COALESCE(pay_time, created_at)) BETWEEN #{start} AND #{end}
            """)
    long countCustomers(@Param("start") LocalDate start, @Param("end") LocalDate end);

    /**
     * 明细：date 为空按整个区间查，非空只看那一天。
     *
     * <p>用 {@code (#{date} IS NULL OR ...)} 而不是动态 SQL，少一层 {@code <script>} 解析，
     * 参数为 null 时 MySQL 会直接短路。
     */
    @Select("""
            SELECT o.order_no,
                   c.name                                                              AS customer_name,
                   o.product_name,
                   COALESCE((SELECT SUM(it.quantity) FROM order_item it WHERE it.order_id = o.id), 0) AS quantity,
                   o.amount,
                   o.status,
                   o.pay_time,
                   o.created_at
            FROM orders o
                     LEFT JOIN customer c ON c.id = o.customer_id
            WHERE o.status IN (""" + SALES_STATUSES + """
            )
              AND DATE(COALESCE(o.pay_time, o.created_at)) BETWEEN #{start} AND #{end}
              AND (#{date,jdbcType=DATE} IS NULL OR DATE(COALESCE(o.pay_time, o.created_at)) = #{date,jdbcType=DATE})
            ORDER BY COALESCE(o.pay_time, o.created_at) DESC, o.id DESC
            LIMIT #{limit}
            """)
    List<SalesDetailRow> details(@Param("start") LocalDate start,
                                 @Param("end") LocalDate end,
                                 @Param("date") LocalDate date,
                                 @Param("limit") int limit);
}
