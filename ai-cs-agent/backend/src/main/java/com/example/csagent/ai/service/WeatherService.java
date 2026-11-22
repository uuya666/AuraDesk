package com.example.csagent.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 天气数据源：地址解析、HTTP 拉取、结果转成模型可读的中文。
 *
 * <p>10 分钟缓存避免客户连续追问时重复打外部接口；请求失败先退回缓存，
 * 无缓存时如实报错，不让模型编造天气。
 */
@Service
public class WeatherService {

    private static final Logger log = LoggerFactory.getLogger(WeatherService.class);

    /** 城市：编码是接口的入参，name/province 用于展示，aliases 是客户可能说的区县和简称 */
    public record City(String code, String name, String province, List<String> aliases) {
    }

    /** 单日预报 */
    public record Daily(String ymd, String week, String type, int low, int high, String wind) {
        public String line() {
            return ymd.substring(5) + " " + week + " " + type + " " + low + "~" + high + "℃";
        }
    }

    /**
     * 一次查询的结果。给模型看的信息都在 {@link #report()} 里，不要再另拼 DTO。
     *
     * @param current 当前温度（接口的 wendu 带一位小数，这里四舍五入）
     * @param stale   是否是「接口失败后退回的缓存」，回话时要让客户知道可能不新鲜
     */
    public record Weather(City city,
                          String condition,
                          int current,
                          int low,
                          int high,
                          int humidity,
                          String wind,
                          String air,
                          int aqi,
                          String tip,
                          List<Daily> forecast,
                          String observedAt,
                          boolean stale) {

        /** 给模型读的自然语言，别返回 JSON —— 模型对中文句子的理解比对字段名更稳 */
        public String report() {
            StringBuilder sb = new StringBuilder();
            sb.append(city.name()).append("（").append(city.province()).append("）实时天气：")
                    .append(condition).append("，当前 ").append(current).append("℃，今天 ")
                    .append(low).append("~").append(high).append("℃，湿度 ").append(humidity).append("%，")
                    .append(wind).append("，空气质量：").append(air).append("（AQI ").append(aqi).append("）。");
            sb.append("\n数据时间：").append(observedAt)
                    .append(stale ? "（实时接口暂时不通，这里是缓存数据，可能不是最新）" : "");
            if (!forecast.isEmpty()) {
                sb.append("\n未来两天：")
                        .append(String.join("；", forecast.stream().map(Daily::line).toList()))
                        .append("。");
            }
            sb.append("\n配送与上门建议：").append(tip);
            return sb.toString();
        }

        /** 缓存回退时改个标记，其余字段原样复用 */
        public Weather asStale() {
            return new Weather(city, condition, current, low, high, humidity, wind, air, aqi,
                    tip, forecast, observedAt, true);
        }
    }

    /**
     * 地址解析结果。
     *
     * @param city       命中的城市，null 表示没命中
     * @param matched    命中的词（城市名 / 省份 / 区县），用于回话术和排查
     * @param candidates 有歧义时的候选城市（「朝阳区」在北京和长春都有）
     */
    public record AddressMatch(City city, String matched, List<City> candidates) {
        static AddressMatch hit(City city, String matched) {
            return new AddressMatch(city, matched, List.of());
        }

        static AddressMatch ambiguous(List<City> candidates) {
            return new AddressMatch(null, null, candidates);
        }

        static AddressMatch miss() {
            return new AddressMatch(null, null, List.of());
        }

        public boolean isAmbiguous() {
            return city == null && !candidates.isEmpty();
        }
    }

    /** 接口支持的城市。要加城市，往这里加一行即可，向量索引会自动跟着重建 */
    private static final List<City> CITIES = List.of(
            new City("101010100", "北京", "北京市",
                    List.of("朝阳区", "海淀区", "东城区", "西城区", "丰台区", "通州区", "昌平区", "大兴区", "北京朝阳")),
            new City("101030100", "天津", "天津市",
                    List.of("和平区", "南开区", "河西区", "滨海新区", "河北区", "红桥区")),
            new City("101020100", "上海", "上海市",
                    List.of("浦东新区", "徐汇区", "静安区", "闵行区", "黄浦区", "长宁区", "浦东")),
            new City("101040100", "重庆", "重庆市",
                    List.of("渝中区", "江北区", "渝北区", "沙坪坝区", "九龙坡区", "南岸区")),
            new City("101280101", "广州", "广东省",
                    List.of("天河区", "越秀区", "海珠区", "番禺区", "白云区", "荔湾区")),
            new City("101280601", "深圳", "广东省",
                    List.of("南山区", "福田区", "罗湖区", "宝安区", "龙岗区", "龙华区")),
            new City("101090101", "石家庄", "河北省",
                    List.of("长安区", "桥西区", "新华区", "裕华区", "正定")),
            new City("101180101", "郑州", "河南省",
                    List.of("金水区", "二七区", "中原区", "管城区", "郑东新区")),
            new City("101200101", "武汉", "湖北省",
                    List.of("武昌区", "江汉区", "洪山区", "汉阳区", "江岸区", "光谷")),
            new City("101250101", "长沙", "湖南省",
                    List.of("岳麓区", "芙蓉区", "天心区", "开福区", "雨花区")),
            new City("101190101", "南京", "江苏省",
                    List.of("鼓楼区", "玄武区", "建邺区", "江宁区", "秦淮区", "栖霞区")),
            new City("101210101", "杭州", "浙江省",
                    List.of("西湖区", "滨江区", "余杭区", "萧山区", "拱墅区", "上城区", "西湖", "滨江")),
            new City("101270101", "成都", "四川省",
                    List.of("武侯区", "锦江区", "高新区", "天府新区", "青羊区", "成华区")),
            new City("101110101", "西安", "陕西省",
                    List.of("雁塔区", "碑林区", "未央区", "莲湖区", "长安区")),
            new City("101070101", "沈阳", "辽宁省",
                    List.of("沈河区", "铁西区", "皇姑区", "浑南区", "大东区")),
            new City("101060101", "长春", "吉林省",
                    List.of("南关区", "宽城区", "二道区", "净月", "朝阳区")),
            new City("101050101", "哈尔滨", "黑龙江省",
                    List.of("南岗区", "道里区", "松北区", "香坊区", "道外区")),
            new City("101100101", "太原", "山西省",
                    List.of("小店区", "迎泽区", "杏花岭区", "万柏林区", "晋源区"))
    );

    private static final Map<String, City> BY_CODE = new LinkedHashMap<>();
    private static final Pattern NUMBER = Pattern.compile("-?\\d+");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    static {
        CITIES.forEach(city -> BY_CODE.put(city.code(), city));
    }

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String baseUrl;
    private final int timeoutMs;
    private final long cacheTtlMs;

    /** 缓存：城市编码 -> 上次结果。量级固定（城市数），不用考虑淘汰 */
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    private record Cached(Weather weather, long expireAt) {
    }

    public WeatherService(ObjectMapper objectMapper,
                          @Value("${app.ai.weather.base-url:http://t.weather.itboy.net}") String baseUrl,
                          @Value("${app.ai.weather.timeout-ms:2000}") int timeoutMs,
                          @Value("${app.ai.weather.cache-ttl-seconds:600}") long cacheTtlSeconds) {
        this.objectMapper = objectMapper;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.timeoutMs = timeoutMs;
        this.cacheTtlMs = cacheTtlSeconds * 1000L;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(timeoutMs))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    public List<City> allCities() {
        return CITIES;
    }

    public City byCode(String code) {
        return code == null ? null : BY_CODE.get(code);
    }

    public City byName(String name) {
        if (name == null) {
            return null;
        }
        return CITIES.stream()
                .filter(c -> c.name().equals(name) || c.province().equals(name))
                .findFirst()
                .orElse(null);
    }

    /** 给「未覆盖」话术用的城市清单，模型可以据此告诉客户能查哪些 */
    public List<String> coveredCities() {
        return CITIES.stream().map(City::name).toList();
    }

    /**
     * 地址解析。顺序有讲究，不要调换：
     *
     * <ol>
     *     <li><b>城市名</b>：客户说了「杭州」「石家庄」，这是最可靠的信号，取最长命中；</li>
     *     <li><b>省份</b>：唯一才认。广州和深圳同属广东，只说「广东」等于没给够信息；</li>
     *     <li><b>区县</b>：只报「西湖区」「滨江」时再猜，且必须唯一命中；</li>
     *     <li><b>有歧义就不猜</b>：「朝阳区」在北京和长春都有、「长安区」在石家庄和西安都有，
     *         这时返回候选让模型反问客户 —— 猜错城市比说查不到更糟。</li>
     * </ol>
     */
    public AddressMatch resolve(String address) {
        if (address == null || address.isBlank()) {
            return AddressMatch.miss();
        }
        String text = address.replaceAll("\\s+", "");

        City best = null;
        String bestKey = null;
        for (City city : CITIES) {
            if (text.contains(city.name()) && (bestKey == null || city.name().length() > bestKey.length())) {
                best = city;
                bestKey = city.name();
            }
        }
        if (best != null) {
            return AddressMatch.hit(best, bestKey);
        }

        List<City> provinceHits = CITIES.stream().filter(c -> text.contains(c.province())).toList();
        if (provinceHits.size() == 1) {
            return AddressMatch.hit(provinceHits.get(0), provinceHits.get(0).province());
        }
        if (provinceHits.size() > 1) {
            return AddressMatch.ambiguous(provinceHits);
        }

        Map<City, String> districtHits = new LinkedHashMap<>();
        for (City city : CITIES) {
            for (String alias : city.aliases()) {
                if (text.contains(alias)) {
                    districtHits.putIfAbsent(city, alias);
                }
            }
        }
        if (districtHits.size() == 1) {
            Map.Entry<City, String> only = districtHits.entrySet().iterator().next();
            return AddressMatch.hit(only.getKey(), only.getValue());
        }
        if (districtHits.size() > 1) {
            return AddressMatch.ambiguous(new ArrayList<>(districtHits.keySet()));
        }
        return AddressMatch.miss();
    }

    /**
     * 取某城市的实时天气。
     *
     * <p>三级策略：缓存有效 → 直接返回；缓存过期 → 调接口；接口失败 → 退回旧缓存并标记 stale。
     * 只有「接口失败且没有任何缓存」才抛异常，由 Tool 转成一句人话。
     */
    public Weather weatherOf(String code) {
        City city = byCode(code);
        if (city == null) {
            throw new IllegalArgumentException("未知城市编码：" + code);
        }

        Cached cached = cache.get(code);
        long now = System.currentTimeMillis();
        if (cached != null && cached.expireAt() > now) {
            return cached.weather();
        }

        try {
            Weather weather = fetch(city);
            cache.put(code, new Cached(weather, now + cacheTtlMs));
            return weather;
        } catch (Exception e) {
            log.warn("天气接口查询失败 city={}({})：{}", city.name(), code, e.toString());
            if (cached != null) {
                return cached.weather().asStale();
            }
            throw new IllegalStateException(reasonOf(e), e);
        }
    }

    /** 真正发 HTTP 的地方。解析都在这里，上面的缓存/降级逻辑对调用方透明 */
    private Weather fetch(City city) throws Exception {
        URI uri = URI.create(baseUrl + "/api/weather/city/" + city.code());
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofMillis(timeoutMs))
                .header("Accept", "application/json")
                .GET()
                .build();

        long start = System.currentTimeMillis();
        HttpResponse<String> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        long cost = System.currentTimeMillis() - start;

        if (response.statusCode() != 200) {
            throw new IllegalStateException("接口返回 HTTP " + response.statusCode());
        }

        JsonNode root = objectMapper.readTree(response.body());
        JsonNode data = root.path("data");
        JsonNode today = data.path("forecast").path(0);
        if (data.isMissingNode() || today.isMissingNode()) {
            throw new IllegalStateException("接口返回的数据结构不完整");
        }

        String condition = today.path("type").asText("未知");
        int high = parseNumber(today.path("high").asText());
        int low = parseNumber(today.path("low").asText());
        int current = Math.round((float) parseDouble(data.path("wendu").asText()));
        int humidity = parseNumber(data.path("shidu").asText());
        String wind = windOf(today);
        String air = data.path("quality").asText("未知");
        int aqi = today.path("aqi").asInt(0);

        List<Daily> forecast = new ArrayList<>();
        JsonNode list = data.path("forecast");
        for (int i = 1; i < Math.min(list.size(), 3); i++) {
            JsonNode day = list.get(i);
            forecast.add(new Daily(
                    day.path("ymd").asText(""),
                    day.path("week").asText(""),
                    day.path("type").asText(""),
                    parseNumber(day.path("low").asText()),
                    parseNumber(day.path("high").asText()),
                    windOf(day)));
        }

        String observedAt = formatTime(root.path("time").asText(""));
        String tip = buildTip(condition, low, high, parseNumber(today.path("fl").asText()), aqi);

        log.info("天气接口查询成功 city={} 耗时 {}ms 条件={} {}~{}℃", city.name(), cost, condition, low, high);
        return new Weather(city, condition, current, low, high, humidity, wind, air, aqi,
                tip, forecast, observedAt, false);
    }

    /**
     * 把天气翻译成「对送装有什么影响」。
     *
     * <p>这段规则就是业务知识：降雪结冰要改约、下雨室外安装顺延、极端温度影响商品状态。
     * 以前这些是手写进每个城市数据里的，换成实时数据后必须由指标算出来，
     * 否则天气变了、建议还是那句旧的，模型会说出自相矛盾的话。
     */
    private String buildTip(String condition, int low, int high, int windLevel, int aqi) {
        List<String> tips = new ArrayList<>();
        if (condition.contains("雪") || condition.contains("冰")) {
            tips.add("有降雪或道路结冰，跨区配送可能延迟 1 天，建议改约并提醒客户注意收货路面安全");
        } else if (condition.contains("雨") || condition.contains("雷")) {
            tips.add("有降水，室外安装可能顺延 1-2 小时，建议改约室内时段或另行改期");
        }
        if (windLevel >= 6) {
            tips.add("风力 " + windLevel + " 级，大件外包装卸与高空作业可能顺延");
        }
        if (high >= 35) {
            tips.add("高温天气，空调类商品安装需求集中、排期较紧，建议尽早预约");
        }
        if (low <= -5) {
            tips.add("气温低于零下 5℃，涉及水路的商品请提醒客户验收后放空存水、注意防冻");
        }
        if (aqi >= 200) {
            tips.add("空气重度污染，建议改为室内调试或与客户协商改期");
        }
        if (tips.isEmpty()) {
            return "天气对配送与安装影响不大，可按约定时段上门；温差较大时提醒客户当面验机后再签收。";
        }
        return String.join("；", tips) + "。";
    }

    /** 「西北风」+「2级」→「西北风 2 级」：数字和单位之间留空格，模型抄过去更像人话 */
    private String windOf(JsonNode day) {
        String fx = day.path("fx").asText("");
        String fl = day.path("fl").asText("");
        if (fl.isEmpty()) {
            return fx;
        }
        return (fx.isEmpty() ? "" : fx + " ") + fl.replace("级", " 级");
    }

    private int parseNumber(String raw) {
        if (raw == null) {
            return 0;
        }
        Matcher matcher = NUMBER.matcher(raw);
        return matcher.find() ? Integer.parseInt(matcher.group()) : 0;
    }

    private double parseDouble(String raw) {
        if (raw == null || raw.isBlank()) {
            return 0;
        }
        try {
            return Double.parseDouble(raw.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** 接口给的是 "2026-11-20 07:42:51"，只留到分钟 */
    private String formatTime(String raw) {
        try {
            LocalDateTime time = LocalDateTime.parse(raw.trim(), DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
            return time.format(TIME_FMT);
        } catch (Exception e) {
            return raw;
        }
    }

    /**
     * 把底层异常翻成一句人话。ConnectException 的 message 常常是 null，
     * 直接拼进话术会变成「天气服务暂时不可用（null）」—— 这种输出给客户看很糟。
     */
    private String reasonOf(Exception e) {
        if (e instanceof java.net.http.HttpTimeoutException) {
            return "请求超时";
        }
        if (e instanceof java.net.ConnectException) {
            return "连不上天气服务";
        }
        if (e instanceof java.net.UnknownHostException) {
            return "域名解析失败";
        }
        String message = e.getMessage();
        if (message == null || message.isBlank()) {
            return e.getClass().getSimpleName();
        }
        return message.length() > 60 ? message.substring(0, 60) + "…" : message;
    }

    /** 供调试：缓存里该城市还剩多少秒有效期 */
    public Optional<Long> cacheRemainSeconds(String code) {
        Cached cached = cache.get(code);
        if (cached == null) {
            return Optional.empty();
        }
        long remain = (cached.expireAt() - System.currentTimeMillis()) / 1000;
        return Optional.of(Math.max(remain, 0));
    }

    /** 地址别名全集，向量索引按这个建库 */
    public Set<String> allAliases() {
        Set<String> aliases = new LinkedHashSet<>();
        CITIES.forEach(city -> {
            aliases.add(city.name());
            aliases.add(city.province());
            aliases.addAll(city.aliases());
        });
        return aliases;
    }
}
