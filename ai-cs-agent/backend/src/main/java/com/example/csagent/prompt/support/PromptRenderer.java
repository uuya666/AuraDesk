package com.example.csagent.prompt.support;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 极简占位符渲染器：只认 <code>{{name}}</code>，不做表达式、条件、循环。
 *
 * <p>为什么不支持表达式：模板一旦能写判断，逻辑就散到数据库里了，
 * 改一个条件得改库、没法单测、也没法 review。需要判断的地方由调用方准备变量。
 *
 * <p>缺变量不抛异常：保留 {{name}} 原样并把名字收集起来，让前端提示「还差哪几项」，
 * 比直接 400 更好用（用户填一半能看到进度）。
 */
public final class PromptRenderer {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*([a-zA-Z_][a-zA-Z0-9_]*)\\s*}}");

    private PromptRenderer() {
    }

    /**
     * @param template      正文
     * @param vars          变量值
     * @param optionalNames 选填变量：留空时替换成空串，而不是留占位符
     */
    public static Result render(String template, Map<String, String> vars, Set<String> optionalNames) {
        if (template == null || template.isEmpty()) {
            return new Result("", List.of());
        }
        Map<String, String> values = vars == null ? Map.of() : vars;
        Set<String> optional = optionalNames == null ? Set.of() : optionalNames;

        Matcher matcher = PLACEHOLDER.matcher(template);
        StringBuffer out = new StringBuffer();
        Set<String> missing = new LinkedHashSet<>();

        while (matcher.find()) {
            String name = matcher.group(1);
            String value = values.get(name);
            String replacement;
            if (value != null && !value.isBlank()) {
                replacement = value.trim();
            } else if (optional.contains(name)) {
                replacement = "";
            } else {
                // 保留占位符：用户能一眼看出漏了哪一段，而不是拿到一句断掉的话
                replacement = matcher.group(0);
                missing.add(name);
            }
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(out);
        return new Result(out.toString(), new ArrayList<>(missing));
    }

    /** 正文里出现过的变量名，按首次出现顺序去重。 */
    public static List<String> placeholders(String template) {
        List<String> names = new ArrayList<>();
        if (template == null) {
            return names;
        }
        Matcher matcher = PLACEHOLDER.matcher(template);
        while (matcher.find()) {
            String name = matcher.group(1);
            if (!names.contains(name)) {
                names.add(name);
            }
        }
        return names;
    }

    public record Result(String text, List<String> missing) {
    }
}
