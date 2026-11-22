package com.example.csagent.ai.tool;

import com.example.csagent.ai.rag.WeatherVectorService;
import com.example.csagent.ai.service.WeatherService;
import com.example.csagent.ai.trace.ToolTraceStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 天气工具：地址解析（规则优先、向量兜底）→ 实时接口 → 翻译成配送影响。
 */
@Component
public class WeatherTools {

    private static final Logger log = LoggerFactory.getLogger(WeatherTools.class);

    private final WeatherService weatherService;
    private final WeatherVectorService weatherVectorService;
    private final ToolTraceStore traceStore;
    private final ObjectMapper objectMapper;

    public WeatherTools(WeatherService weatherService,
                        WeatherVectorService weatherVectorService,
                        ToolTraceStore traceStore,
                        ObjectMapper objectMapper) {
        this.weatherService = weatherService;
        this.weatherVectorService = weatherVectorService;
        this.traceStore = traceStore;
        this.objectMapper = objectMapper;
    }

    @Tool(description = """
            查询客户所在地址的实时天气（当前温度、今天与未来两天的预报、空气质量），
            以及降雨、降雪、大风、极端温度对配送和上门安装的影响。
            当客户提到自己所在地区，并询问「天气怎么样 / 会不会下雨 / 明天能上门装吗 /
            雨天送货会不会延迟 / 结冰还能不能送」时调用。
            address 直接传客户原话里的地址，城市、省份、区县都可以，例如「杭州市西湖区」
            「朝阳区」「我在滨江」。目前覆盖 18 个主要城市：北京、天津、上海、重庆、广州、
            深圳、石家庄、郑州、武汉、长沙、南京、杭州、成都、西安、沈阳、长春、哈尔滨、太原。
            注意：客户没说地址时先追问一句，不要自己猜城市；地址对应多个城市时先问清楚；
            也不要一次问多个问题。返回结果末尾的「匹配方式」仅供你判断可信度，不要原样告诉客户。
            """)
    public String queryWeather(
            @ToolParam(description = "客户提供的地址或城市，例如「杭州市西湖区」「北京朝阳」「我在滨江」", required = true)
            String address,
            ToolContext toolContext) {

        long start = System.currentTimeMillis();
        String args = toJson(Map.of("address", String.valueOf(address)));
        String result;

        try {
            result = answer(address);
        } catch (Exception e) {
            // 工具异常要消化成文本，抛出去会中断整轮对话
            log.error("queryWeather 执行失败, address={}", address, e);
            result = "天气查询失败：" + e.getMessage() + "，请稍后再试或转人工客服。";
        }

        trace(toolContext, "queryWeather", args, result, start);
        return result;
    }

    /** 真正的取数流程。抽出来是为了让工具方法只有「兜异常 + 写 trace」两件事 */
    private String answer(String address) {
        String text = address == null ? "" : address.trim();
        if (text.isEmpty()) {
            // 铁律：信息不足就说不足，别让模型编一个城市出来
            return "客户没有提供地址。请先询问客户所在的城市或区县，再查询当地天气。";
        }

        WeatherService.AddressMatch resolved = weatherService.resolve(text);
        WeatherService.City city = resolved.city();
        String source = city == null ? null : "精确匹配「" + resolved.matched() + "」";

        if (resolved.isAmbiguous()) {
            return ambiguousText(text, resolved.candidates());
        }

        if (city == null) {
            Optional<WeatherVectorService.Match> match = weatherVectorService.match(text);
            if (match.isPresent()) {
                WeatherVectorService.Match hit = match.get();
                if (hit.isAmbiguous()) {
                    return ambiguousText(text, hit.candidates());
                }
                city = hit.city();
                source = String.format("语义匹配「%s」，相似度 %.2f", hit.alias(), hit.score());
            }
        }

        if (city == null) {
            return String.format(
                    "暂未覆盖「%s」的天气数据，请不要编造当地天气。目前已支持：%s。"
                            + "可以请客户提供所在城市，或如实说明暂时查不到当地天气。",
                    text, String.join("、", weatherService.coveredCities()));
        }

        try {
            WeatherService.Weather weather = weatherService.weatherOf(city.code());
            log.debug("queryWeather address={} -> {} ({})", text, city.name(), source);
            return weather.report() + "\n（匹配方式：" + source + "，仅内部参考）";
        } catch (Exception e) {
            log.warn("天气接口不可用 city={}：{}", city.name(), e.getMessage());
            return String.format(
                    "已识别到城市是%s，但实时天气接口暂时不可用（%s）。"
                            + "请如实告诉客户暂时查不到，不要编造天气，可建议稍后再试或转人工。",
                    city.name(), e.getMessage());
        }
    }

    /** 同一个区县名落在多个城市时，把选择权交回客户，别替他挑一个 */
    private String ambiguousText(String text, List<WeatherService.City> candidates) {
        String names = candidates.stream().map(WeatherService.City::name).collect(Collectors.joining("、"));
        return String.format(
                "「%s」对应多个城市（%s），无法确定是哪一个，请不要自行选一个。"
                        + "请让客户补充所在城市后再查询。",
                text, names);
    }

    private void trace(ToolContext toolContext, String tool, String args, String result, long start) {
        String traceId = toolContext == null || toolContext.getContext() == null
                ? null : String.valueOf(toolContext.getContext().get("traceId"));
        String brief = result == null ? "" : (result.length() > 500 ? result.substring(0, 500) + "..." : result);
        traceStore.record(traceId, tool, args, brief, System.currentTimeMillis() - start);
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return String.valueOf(value);
        }
    }

    /** 供 GET /api/ai/tools 使用：反射出本类所有 @Tool 方法名 */
    public static List<String> toolNames() {
        return java.util.Arrays.stream(WeatherTools.class.getDeclaredMethods())
                .filter(m -> m.isAnnotationPresent(Tool.class))
                .map(java.lang.reflect.Method::getName)
                .sorted()
                .collect(Collectors.toList());
    }
}
