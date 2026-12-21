package cn.offercheck;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Work against a width-normalized mirror of each input. Character indices still refer to
 * the original material, so the UI can show the original punctuation, spacing and digits.
 */
final class EvidenceExtractor {
    record Hit(String value, String quote, String highlight, int offset, Integer amount, boolean uncertain,
               boolean fee, StatementContext context) {}
    private static final int IGNORE_CASE = Pattern.CASE_INSENSITIVE;
    private static final String PRICE = "(?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]{1,8})(?:\\.[0-9]{1,2})?\\s*[kK千万元]?\\s*元?";
    private static final String AMOUNT = "(?<amt>" + PRICE + ")";
    private static final String JOIN = "\\s*(?:(?:为|是|约定为|人民币|税前|:|￥|¥|RMB|每月|每个月|\\(税前\\))\\s*){0,5}";
    private static final String BASE = "(?:无责底薪|固定底薪|底薪|基本工资|基本月薪|固定工资|固定薪资|固定月薪|月固定薪资|月固定工资|保底工资|基本薪资)";
    private static final Pattern SALARY = Pattern.compile(BASE + JOIN + AMOUNT, IGNORE_CASE);
    private static final Pattern REVERSED = Pattern.compile("(?<![\\d.])" + AMOUNT + "\\s*(?:的)?(?:固定底薪|底薪|基本工资|固定月薪)", IGNORE_CASE);
    private static final Pattern GENERAL = Pattern.compile(BASE + "|综合月薪|综合薪资|月薪|年薪|薪资范围|薪酬范围|[0-9.]+\\s*[kK千万元]?\\s*[-~–—至到]\\s*[0-9.]+\\s*[kK千万]");
    private static final Pattern DAILY = Pattern.compile("(?:实习日薪|日薪|日工资|日结工资|每天工资|每日补贴|日补贴)" + JOIN + AMOUNT);
    private static final Pattern DAY_SUFFIX = Pattern.compile("(?<![\\d.])" + AMOUNT + "\\s*(?:/|每)(?:天|日)");
    private static final Pattern RANGE = Pattern.compile("^\\s*(?:[-~–—至到]|起步|起薪|起[，。]|以上|左右|上下|不等|以内|以下|或\\s*\\d|\\d)");
    private static final Pattern WRONG_UNIT = Pattern.compile("^\\s*(?:/|每)(?:日|天|小时|时|年|周)");
    private static final Pattern NEGATED = Pattern.compile("(?:并非|不是|不再是|不含|不存在|不保证|没有|不提供|取消|无|并不|非)\\s*$");
    private static final Pattern FEE = Pattern.compile("培训贷款|培训贷|培训费用?|培训押金|入职押金|入职费用?|履约金|风险金|保证金|工服费|服装费|材料费|报名费|建档费|押金|体检费|自费培训|付费培训|中介费|入职前(?:需|需要|必须|要|先行|先)?缴费|先(?:行)?(?:交钱|付费|缴费|垫付)|办理?贷款|课程费|分期学费|学费分期|岗位费|考证费");
    private static final Pattern NO_FEE_BEFORE = Pattern.compile("(?:不用|不必|无需|没有(?!经验|基础|工作)|不需要|无须|不收|不会收|不向|不要求|不得|严禁|禁止|无需个人|免收|免交|免除|免缴|杜绝|不涉及|切勿|谨防|拒绝|不办理)[^，,。!！?？;；\\n]{0,16}$|(?:无|免)\\s*$");
    private static final Pattern PERSONAL_ADVANCE = Pattern.compile("(?:个人|自己|自行|本人|员工|学员|应聘者|求职者|候选人)[^。！？!?;；,\\n]{0,6}垫(?:付|资)");
    private static final Pattern NO_FEE_AFTER = Pattern.compile("^\\s*(?:全免|全部减免|免收|为?\\s*0\\s*元|(?:全部|均)?由?(?:我司|本公司|公司|单位|企业|用人单位|雇主)(?:统一|全额|全部)?(?:承担|支付|负责|负担)|无需(?:支付|缴纳)|不用交|不收取|不需要交)");
    private static final Pattern EMPLOYER_PAYS = Pattern.compile("(?:公司|单位|企业|用人单位|雇主|我司)(?:全额|统一|全部)?(?:承担|支付|负担)\\s*$");
    private static final Pattern PRICE_AFTER = Pattern.compile("^" + JOIN + AMOUNT);
    private static final Pattern PRICE_BEFORE = Pattern.compile("(?<!\\d)" + AMOUNT + "\\s*(?:的)?\\s*$");
    private static final String PERIOD = "([0-9]{1,2}|一|二|两|三|四|五|六|七|八|九|十|半)\\s*个?\\s*月";
    private static final Pattern PROBATION = Pattern.compile("试用期(?:间)?(?:长度)?" + JOIN + PERIOD);
    private static final Pattern PROBATION_REV = Pattern.compile(PERIOD + "\\s*(?:的)?试用期");
    private static final Pattern NONE = Pattern.compile("(?:无|没有|不设|免除|取消|免)试用期|试用期\\s*[:为]?\\s*(?:无|没有|免除)");
    private static final Pattern MONTHS = Pattern.compile("(?<!\\d)(1[2-9]|2[0-4])\\s*(?:个?月)?薪(?![资酬])");
    private static final Pattern REST = Pattern.compile("大小周|单双休(?:轮换|交替)?|单周双休|周末双休|双休|做五休二|上五休二|单休|做六休一|上六休一|月休\\s*\\d{1,2}\\s*天");
    private static final Pattern INSURANCE = Pattern.compile("(?:入职(?:当月|后|即|就|开始|起|首月|当天|第一天)?|转正(?:后|当月|起)|试用期(?:满后|结束后|内|间)?)[^。\\n，,；;]{0,12}?(?:社保|五险)");
    private static final Pattern CITY = Pattern.compile("(?:工作地点|工作地址|办公地点|工作城市|办公城市|工作地|办公地址|上班地点|工作区域|入职地点|上班地址|驻地|工作地在|base)" +
        "\\s*(?:在|为|是|于|:|地处|位于)?\\s*(?:中国)?(?:[\\p{IsHan}]{2,4}省)?([\\p{IsHan}]{2,12})", IGNORE_CASE);
    private static final String CITIES = "北京|上海|天津|重庆|广州|深圳|杭州|成都|南京|武汉|西安|苏州|长沙|郑州|青岛|合肥|济南|东莞|宁波|佛山|厦门|福州|无锡|大连|昆明|南宁|沈阳|长春|哈尔滨|珠海|温州|南昌|贵阳|海口|三亚|太原|兰州|石家庄|呼和浩特|乌鲁木齐|西宁|银川|拉萨|常州|南通|嘉兴|绍兴|金华|台州|惠州|中山|泉州|汕头|徐州|烟台|威海|廊坊|洛阳|桂林|保定|绵阳|扬州|镇江|盐城|芜湖|香港|澳门|远程";
    private static final Pattern CITY_NAME = Pattern.compile("^(?:" + CITIES + ")");
    private static final Pattern CITY_INLINE = Pattern.compile("(?:^|[\\n，,| ])(" + CITIES + ")(?=市?\\s*(?:[|·,，]|[上工办]班|办公|工作|$))");
    private final String original;
    private final String text;
    private final Map<Term, Hit> hits = new EnumMap<>(Term.class);

    EvidenceExtractor(String raw) {
        original = raw;
        StringBuilder mirror = new StringBuilder(raw.length());
        for (char ch : raw.toCharArray()) {
            mirror.append(ch == '\u3000' ? ' ' : ch >= '！' && ch <= '～' ? (char)(ch - 0xFEE0) : ch);
        }
        text = mirror.toString();
    }

    Map<Term, Hit> extract() {
        money(Term.SALARY, SALARY);
        money(Term.SALARY, REVERSED);
        money(Term.DAILY, DAILY);
        money(Term.DAILY, DAY_SUFFIX);
        Matcher general = GENERAL.matcher(text);
        if (!hits.containsKey(Term.SALARY) && general.find()) {
            put(Term.SALARY, "未明确", general.start(), general.end(), null, true, false);
        }
        fees();
        monthsAndProbation();
        cities();
        Matcher rest = REST.matcher(text);
        while (rest.find()) {
            if (negated(rest.start())) continue;
            String type = rest.group();
            String value = type.startsWith("单周") || type.startsWith("单双") ? "大小周" :
                type.contains("五休二") || type.contains("双休") ? "双休" : type.contains("六休一") ? "单休" : type.replace(" ", "");
            put(Term.REST, value, rest.start(), rest.end(), null, false, false);
        }
        Matcher insurance = INSURANCE.matcher(text);
        while (insurance.find()) {
            String phrase = insurance.group();
            if (negated(insurance.start())) continue;
            boolean negative = phrase.contains("不交") || phrase.contains("不缴") || phrase.contains("无社保") || phrase.contains("不买") || phrase.contains("没有社保");
            String value = negative ? (phrase.startsWith("试用期") ? "试用期不缴" : "明确不缴") : phrase.startsWith("转正") || phrase.contains("满后") || phrase.contains("结束后")
                ? "转正后" : phrase.startsWith("试用期") ? "试用期内" : phrase.contains("次月") ? "入职次月" : "入职起";
            put(Term.INSURANCE, value, insurance.start(), insurance.end(), null, phrase.contains("个月"), false);
        }
        return hits;
    }

    private String before(int at, int length) { return text.substring(Math.max(0, at - length), at); }
    private String after(int at, int length) { return text.substring(at, Math.min(text.length(), at + length)); }
    private boolean negated(int at) { return NEGATED.matcher(before(at, 8)).find(); }

    private void money(Term term, Pattern pattern) {
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) {
            int from = matcher.start("amt"), to = matcher.end("amt");
            while (to > from && Character.isWhitespace(text.charAt(to - 1))) to--;
            String tail = after(to, 18);
            if (negated(matcher.start()) || RANGE.matcher(tail).find()) continue;
            if (term == Term.SALARY && WRONG_UNIT.matcher(tail).find()) continue;
            Integer amount = parsePrice(matcher.group("amt"));
            if (amount == null) continue;
            if (amount < 100 && term == Term.SALARY && amount > 0) continue;
            put(term, format(amount) + " 元", from, to, amount, false, false);
        }
    }

    private static Integer parsePrice(String raw) {
        String number = raw.replaceAll("[,\\s元]", "").toLowerCase(Locale.ROOT);
        int factor = number.endsWith("万") ? 10000 : (number.endsWith("千") || number.endsWith("k")) ? 1000 : 1;
        try {
            int value = new BigDecimal(number.replaceAll("[k千万]", "")).multiply(BigDecimal.valueOf(factor)).intValueExact();
            return value <= 9_999_999 ? value : null;
        } catch (NumberFormatException | ArithmeticException ex) {
            return null;
        }
    }

    static String format(int value) { return String.format(Locale.ROOT, "%,d", value); }

    private static boolean requiresAdvance(String suffix) {
        Matcher advance = PERSONAL_ADVANCE.matcher(suffix);
        while (advance.find()) {
            // A company may cover the final cost yet still require a personal advance.
            String beforeAdvance = suffix.substring(0, advance.end() - 2);
            if (!NO_FEE_BEFORE.matcher(beforeAdvance).find()) return true;
        }
        return false;
    }

    private void fees() {
        Matcher fee = FEE.matcher(text);
        while (fee.find()) {
            String prefix = before(fee.start(), 35);
            int boundary = Math.max(prefix.lastIndexOf("但"), Math.max(prefix.lastIndexOf("却"),prefix.lastIndexOf("另需")));
            if (boundary >= 0) prefix = prefix.substring(boundary + 1);
            String suffix = after(fee.end(), 38);
            boolean free = NO_FEE_AFTER.matcher(suffix).find() || EMPLOYER_PAYS.matcher(prefix).find()
                || NO_FEE_BEFORE.matcher(prefix).find();
            if (free && requiresAdvance(suffix)) free = false;
            if (free) {
                if (!hits.containsKey(Term.FEE)) put(Term.FEE, "无须缴费", fee.start(), fee.end(), null, false, false);
                continue;
            }
            Matcher after = PRICE_AFTER.matcher(suffix), before = PRICE_BEFORE.matcher(prefix);
            Integer amount = after.find() ? parsePrice(after.group("amt")) : before.find() ? parsePrice(before.group("amt")) : null;
            String label = fee.group().replace("培训费用", "培训费");
            String value = label + (amount == null ? "" : " " + format(amount) + " 元");
            put(Term.FEE, value, fee.start(), fee.end(), amount, false, true);
            if (hits.get(Term.FEE).fee()) return;
        }
    }

    private void monthsAndProbation() {
        Matcher none = NONE.matcher(text);
        while (none.find()) put(Term.PROBATION, "无试用期", none.start(), none.end(), null, false, false);
        for (Pattern p : new Pattern[]{PROBATION, PROBATION_REV}) {
            Matcher trial = p.matcher(text);
            while (trial.find()) {
                if (negated(trial.start())) continue;
                String count = trial.group(1).replace('两', '二');
                int digit = "零一二三四五六七八九十".indexOf(count);
                String length = digit > 0 ? String.valueOf(digit) : count;
                String value = length.equals("0") ? "无试用期" : length + " 个月";
                put(Term.PROBATION, value, trial.start(), trial.end(), null, false, false);
            }
        }
        Matcher months = MONTHS.matcher(text);
        while (months.find()) {
            if (!negated(months.start())) put(Term.MONTHS, months.group(1) + " 薪", months.start(), months.end(), null, false, false);
        }
    }

    private void cities() {
        for (Pattern pattern : new Pattern[]{CITY, CITY_INLINE}) {
            Matcher match = pattern.matcher(text);
            while (match.find()) {
                String raw = match.group(1);
                Matcher common = CITY_NAME.matcher(raw);
                String city = common.find() ? common.group() : raw.split("市|可选|办公|上班|工作|城区|公司|或", 2)[0];
                if (city.length() < 2 || city.length() > 6 || city.matches(".*(待定|不限|面议|确定|另行|未定|安排|灵活|多个|全国|就近|待分配).*")) continue;
                int pos = match.start(1);
                String tail = after(pos + city.length(), 12);
                put(Term.CITY, city, pos, pos + city.length(), null, tail.matches("^(或|、|/).*"), false);
            }
        }
    }

    private void put(Term term, String value, int a, int b, Integer amount, boolean uncertain, boolean fee) {
        int left = a, right = b;
        while (left > 0 && a - left < 70 && "。！？!?;；\r\n".indexOf(text.charAt(left - 1)) < 0) left--;
        while (right < text.length() && right - b < 90 && "。！？!?;；\r\n".indexOf(text.charAt(right)) < 0) right++;
        if (right < text.length() && "。！？!?;；".indexOf(text.charAt(right)) >= 0) right++;
        String highlight = original.substring(a, b);
        String quote = original.substring(left, right).strip();
        StatementContext context = StatementContext.read(term, text, a, b, left, right);
        boolean question = StatementContext.QUESTION.equals(context.caveat());
        if (question) fee = false;
        Hit prior = hits.get(term);
        if (prior != null && term != Term.FEE && !StatementContext.QUESTION.equals(prior.context.caveat())) {
            if (question || prior.uncertain) return;
            if (prior.value.equals(value) && prior.context.equals(context)) return;
            uncertain = true;
            value = "多种表述";
            amount = null;
        }
        uncertain |= !context.caveat().isEmpty();
        hits.put(term, new Hit(value, quote, highlight, a, amount, uncertain, fee, context));
    }
}
