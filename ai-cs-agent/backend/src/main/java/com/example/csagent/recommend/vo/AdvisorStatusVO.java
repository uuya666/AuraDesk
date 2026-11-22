package com.example.csagent.recommend.vo;

/**
 * 智能导购自检信息：运营排查「为什么推不出来」时先看这里。
 *
 * @param indexed 商品向量条数，为 0 说明索引没建起来，任何查询都会空
 */
public record AdvisorStatusVO(
        boolean ready,
        int indexed,
        String model,
        int dimensions,
        double similarityThreshold,
        String provider
) {
}
