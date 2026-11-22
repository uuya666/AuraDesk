package com.example.csagent.agent.impl;

import com.example.csagent.agent.core.AbstractAgent;
import com.example.csagent.agent.core.AgentContext;
import com.example.csagent.agent.core.AgentDescriptor;
import com.example.csagent.agent.core.AgentRequest;
import com.example.csagent.agent.core.AgentResult;
import com.example.csagent.agent.core.AgentStep;
import com.example.csagent.common.PageResult;
import com.example.csagent.product.service.ProductService;
import com.example.csagent.product.service.ProductVectorService;
import com.example.csagent.product.vo.ProductVO;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 商品购买模块：把「我要买 X 两件」变成一份可确认的购买方案。
 *
 * <p>为什么只出方案、不直接建单：订单必须绑客户，而 {@link AgentContext#userId()} 是后台登录人，
 * 不是下单客户；用错身份会把订单挂到别人名下。所以这里做到「核对商品 → 查库存 → 算金额」为止，
 * 确认后再由结算台（已有客户会话）落单，扣库存与支付也在那一步走事务。
 *
 * <p>识别商品用的是向量检索而不是关键词 LIKE：客户说的是「能泡脚的」而不是「足浴盆」，
 * 关键词匹配不到，语义能。
 */
@Component
public class ProductOrderAgent extends AbstractAgent {

    public static final String AGENT_ID = "product-order";

    private static final AgentDescriptor DESCRIPTOR = new AgentDescriptor(
            AGENT_ID, "商品购买",
            "核对商品、价格与库存，生成待确认的购买方案（含单价、数量、合计）；确认后由结算台下单",
            List.of("product.order.preview"), 25);

    /** 数量 + 量词：3 件 / 两件 / 1 台。量词跟单位对不上也没关系，客户说「两个咖啡机」照样能懂 */
    private static final Pattern QUANTITY = Pattern.compile(
            "([0-9]{1,2}|[一二两三四五六七八九十]{1,2})\\s*(件|个|台|只|套|箱|瓶|盒|支|把|条)");

    /** 从原话里剥掉的动词与客套话，剩下的才是商品描述 */
    private static final Pattern NOISE = Pattern.compile(
            "麻烦|请|帮我|给我|我想|我要|想要|能不能|可以|下单|购买|买|来|拍|要|一下|一个|谢谢|吗|呢|吧");

    private final ProductService productService;
    private final ProductVectorService productVectorService;

    public ProductOrderAgent(ProductService productService, ProductVectorService productVectorService) {
        this.productService = productService;
        this.productVectorService = productVectorService;
    }

    @Override
    public AgentDescriptor descriptor() {
        return DESCRIPTOR;
    }

    @Override
    protected AgentResult doInvoke(AgentRequest request, AgentContext context, List<AgentStep> steps) {
        int quantity = parseQuantity(request.text());
        String query = request.text();

        long t0 = System.currentTimeMillis();
        ProductVO product = resolveProduct(request, query);
        if (product == null) {
            steps.add(AgentStep.fail("识别商品", "没有匹配的在售商品", System.currentTimeMillis() - t0));
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("query", query);
            data.put("quantity", quantity);
            data.put("found", false);
            return new AgentResult(
                    "没找到对应的在售商品。可以再说得具体一点（比如「足浴盆」「全自动咖啡机」），"
                            + "或者告诉我大概的预算，我帮你挑。",
                    data, List.copyOf(steps), null);
        }
        steps.add(AgentStep.ok("识别商品", product.name() + "（" + product.productNo() + "）",
                System.currentTimeMillis() - t0));

        long t1 = System.currentTimeMillis();
        int stock = product.stock() == null ? 0 : product.stock();
        boolean onSale = "ON_SALE".equals(product.status());
        boolean enough = onSale && stock >= quantity;
        BigDecimal total = product.price() == null ? BigDecimal.ZERO
                : product.price().multiply(BigDecimal.valueOf(quantity)).setScale(2, RoundingMode.HALF_UP);
        steps.add(AgentStep.ok("核对库存", "在售 " + stock + product.unit() + "，需要 " + quantity,
                System.currentTimeMillis() - t1));

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("found", true);
        data.put("productId", product.id());
        data.put("productNo", product.productNo());
        data.put("name", product.name());
        data.put("category", product.categoryName());
        data.put("unitPrice", product.price());
        data.put("quantity", quantity);
        data.put("unit", product.unit());
        data.put("total", total);
        data.put("stock", stock);
        data.put("onSale", onSale);
        data.put("stockEnough", enough);
        data.put("needsConfirm", true);

        String priceText = money(product.price());
        StringBuilder answer = new StringBuilder();
        answer.append("帮你核对好了：").append(product.name())
                .append("（").append(product.productNo()).append("），单价 ").append(priceText)
                .append(" 元/").append(product.unit())
                .append("，数量 ").append(quantity).append(product.unit())
                .append("，合计 ").append(money(total)).append(" 元。");

        if (!onSale) {
            answer.append("\n这件商品已下架，暂时不能下单，可以看看同类的其他型号。");
            data.put("needsConfirm", false);
        } else if (!enough) {
            answer.append("\n当前库存 ").append(stock).append(product.unit())
                    .append("，不够 ").append(quantity).append(product.unit())
                    .append("。可以少买几件，或者换个型号。");
            data.put("needsConfirm", false);
        } else {
            answer.append("\n确认的话回复「确认下单」，结算台会生成订单并安排发货；价格与库存以提交时为准。");
        }

        return new AgentResult(answer.toString(), data, List.copyOf(steps), null);
    }

    /**
     * 找商品：显式 productId > 语义检索 > 名称/编号模糊匹配。
     *
     * <p>三级是有意为之——向量库没建索引（新环境）时，后两级仍然能用，不至于整条链路不可用。
     */
    private ProductVO resolveProduct(AgentRequest request, String text) {
        String explicitId = request.param("productId");
        if (explicitId != null && !explicitId.isBlank()) {
            try {
                return productService.detail(Long.parseLong(explicitId.trim()));
            } catch (RuntimeException ignored) {
                // 传了不存在的 id 不报错，继续按文本找，避免后台传错参数时整单失败
            }
        }

        String query = toQuery(text);
        if (query.isBlank()) {
            return null;
        }

        List<ProductVectorService.Hit> hits = productVectorService.search(query, 3);
        for (ProductVectorService.Hit hit : hits) {
            try {
                ProductVO product = productService.detail(hit.productId());
                if ("ON_SALE".equals(product.status())) {
                    return product;
                }
            } catch (RuntimeException ignored) {
                // 向量库里有、主库已删：跳过
            }
        }

        PageResult<ProductVO> page = productService.page(1, 1, null, "ON_SALE", query);
        return page.list().isEmpty() ? null : page.list().get(0);
    }

    /** 去掉动词、客套话与数量片段，剩下的当检索词 */
    static String toQuery(String text) {
        if (text == null) {
            return "";
        }
        String cleaned = QUANTITY.matcher(text).replaceAll(" ");
        cleaned = NOISE.matcher(cleaned).replaceAll(" ");
        return cleaned.replaceAll("[\\p{Punct}，。！？、；：]", " ").replaceAll("\\s+", " ").trim();
    }

    /** 数量：显式「3 件 / 两件」优先，没有就默认 1；上限 99，防止一句话下 9999 件 */
    static int parseQuantity(String text) {
        if (text == null || text.isBlank()) {
            return 1;
        }
        Matcher matcher = QUANTITY.matcher(text);
        if (!matcher.find()) {
            return 1;
        }
        String raw = matcher.group(1);
        int value = raw.chars().allMatch(Character::isDigit) ? Integer.parseInt(raw) : chineseNumber(raw);
        return Math.min(Math.max(value, 1), 99);
    }

    private static int chineseNumber(String raw) {
        String digits = "零一二三四五六七八九";
        // 「两」在口语里就是 2，统一成「二」再算
        String normalized = raw.replace('两', '二');
        if ("十".equals(normalized)) {
            return 10;
        }
        if (normalized.startsWith("十")) {
            // 十二 → 12
            return 10 + Math.max(digits.indexOf(normalized.charAt(1)), 0);
        }
        int first = digits.indexOf(normalized.charAt(0));
        if (first < 0) {
            return 1;
        }
        if (normalized.length() > 1 && normalized.charAt(1) == '十') {
            // 二十 → 20、二十三 → 23
            int value = (first == 0 ? 1 : first) * 10;
            if (normalized.length() > 2) {
                value += Math.max(digits.indexOf(normalized.charAt(2)), 0);
            }
            return value;
        }
        return first == 0 ? 1 : first;
    }

    private static String money(BigDecimal value) {
        return value == null ? "0.00" : value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
