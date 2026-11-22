package com.example.csagent.agent.impl;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 购买意图里的数量与检索词解析。
 *
 * <p>这两个方法纯字符串处理，不需要 Spring / 数据库，适合做「改一行就能验一行」的快测。
 * 数量算错会直接算错金额，所以边界值都列在这里。
 */
class ProductOrderAgentTest {

    @Test
    @DisplayName("数量：阿拉伯数字、中文数字、量词混写都能识别")
    void parsesQuantity() {
        assertThat(ProductOrderAgent.parseQuantity("我要买两台咖啡机")).isEqualTo(2);
        assertThat(ProductOrderAgent.parseQuantity("来3个足浴盆")).isEqualTo(3);
        assertThat(ProductOrderAgent.parseQuantity("买十件")).isEqualTo(10);
        assertThat(ProductOrderAgent.parseQuantity("十二个")).isEqualTo(12);
        assertThat(ProductOrderAgent.parseQuantity("二十台")).isEqualTo(20);
    }

    @Test
    @DisplayName("数量：没说就是 1，说了离谱值也不让过")
    void clampsQuantity() {
        assertThat(ProductOrderAgent.parseQuantity("帮我下单")).isEqualTo(1);
        assertThat(ProductOrderAgent.parseQuantity("")).isEqualTo(1);
        assertThat(ProductOrderAgent.parseQuantity("来999个")).isEqualTo(99);
        assertThat(ProductOrderAgent.parseQuantity("来0个")).isEqualTo(1);
    }

    @Test
    @DisplayName("检索词：剥掉动词、客套话与数量，只留商品描述")
    void stripsNoise() {
        assertThat(ProductOrderAgent.toQuery("我要买两台全自动咖啡机")).isEqualTo("全自动咖啡机");
        assertThat(ProductOrderAgent.toQuery("麻烦帮我下单一个足浴盆")).isEqualTo("足浴盆");
        assertThat(ProductOrderAgent.toQuery("可以给我来一件桌面暖风机吗")).isEqualTo("桌面暖风机");
    }

    @Test
    @DisplayName("检索词：全是客套话时返回空串，调用方据此走「没找到」分支")
    void blankQueryWhenNothingLeft() {
        assertThat(ProductOrderAgent.toQuery("帮我下单")).isBlank();
    }
}
