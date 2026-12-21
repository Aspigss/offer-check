package cn.offercheck;

import java.util.regex.Pattern;

/** Narrow, auditable context checks. Incompatible amounts are kept as evidence, never subtracted. */
record StatementContext(String stage, String tax, String caveat) {
    static final String QUESTION = "疑问句或求职者一方的表述";
    static final StatementContext PLAIN = new StatementContext("", "", "");
    private static final Pattern SPEAKER = Pattern.compile("(?:^|\\s)(?:我|本人|应聘者|求职者|应聘人|候选人|学生|本人提问)\\s*:");
    private static final Pattern QUERY = Pattern.compile("请问|想问|想确认|是否|是不是|[吗么呢]\\s*[?。!]*$|[?]");
    private static final Pattern CONDITIONAL = Pattern.compile("最高|最低|至多|至少|不超过|视情况|据绩效|根据绩效|不保证|上限|下限|有机会|约为");
    private static final Pattern BUNDLED = Pattern.compile("(?<!不)(?:含绩效|含提成|含奖金|含补贴|包含绩效|包含提成|综合计算)");
    private static final Pattern BEFORE_RANGE = Pattern.compile("[\\d千万kK元]\\s*(?:[-~–—至到]|或)\\s*$");
    private static final Pattern AFTER_RANGE = Pattern.compile("^\\s*(?:起(?:$|[，。！？,!?\\s])|左右|以上|以下|以内|不等|起算)");
    private static final Pattern TRIAL = Pattern.compile("试用(?:期|阶段)|转正前|试岗期");
    private static final Pattern REGULAR = Pattern.compile("转正(?:之后|后|时)|正式期|试用期(?:后|满后|结束后)");
    private static final Pattern AFTER_TAX = Pattern.compile("税后|到手|实发");
    private static final Pattern BEFORE_TAX = Pattern.compile("税前|应发");

    static StatementContext read(Term term, String text, int a, int b, int left, int right) {
        String sentence = text.substring(left, right);
        if (SPEAKER.matcher(sentence).find() || QUERY.matcher(sentence).find()) {
            return new StatementContext("", "", QUESTION);
        }
        if (!term.money() && term != Term.MONTHS && term != Term.PROBATION) return PLAIN;
        int begin = a, end = b;
        while (begin > left && text.charAt(begin - 1) != ',') begin--;
        while (end < right && text.charAt(end) != ',') end++;
        String clause = text.substring(begin, end);
        String prefix = text.substring(begin, a);
        String suffix = text.substring(b, end);
        String warning = "";
        if (BEFORE_RANGE.matcher(prefix).find() || AFTER_RANGE.matcher(suffix).find()
                || CONDITIONAL.matcher(clause).find()) warning = "区间或附条件的数值";
        if (term.money() && BUNDLED.matcher(clause).find()) warning = "可能含绩效、提成或补贴";
        if (!term.money()) return new StatementContext("", "", warning);
        String stage = REGULAR.matcher(clause).find() ? "转正后" : TRIAL.matcher(clause).find() ? "试用期" : "";
        String tax = AFTER_TAX.matcher(clause).find() ? "税后" : BEFORE_TAX.matcher(clause).find() ? "税前" : "";
        return new StatementContext(stage, tax, warning);
    }

    String distinction(StatementContext other) {
        if (!stage.equals(other.stage)) return "试用期与转正后的适用阶段不同，或有一份材料未说明阶段。";
        if (!tax.equals(other.tax)) return "两份材料的税前、税后口径不一致或未写明。";
        return "";
    }
}
