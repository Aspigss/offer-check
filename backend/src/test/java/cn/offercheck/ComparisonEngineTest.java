package cn.offercheck;

import static org.assertj.core.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ComparisonEngineTest {
    private final ComparisonEngine engine = new ComparisonEngine();

    private ComparisonEngine.Item row(String key, String ad, String chat, String letter) {
        return engine.analyze(ad, chat, letter).stream().filter(r -> r.key().equals(key)).findFirst().orElseThrow();
    }

    @Test void demonstrationHasExactlyThreeActionableItems() {
        var result = engine.analyze("Java 后端开发工程师，工作城市：杭州。综合月薪 8–12K，13 薪，周末双休。",
            "咱们这边的固定底薪是 8000 元。试用期 3 个月。入职前需要交培训费 2000 元。工作地点在杭州，双休，13 薪。",
            "每月底薪 5000 元，绩效最高 3000 元。工作地点：杭州。周末双休，全年 13 薪。");
        assertThat(result).extracting(ComparisonEngine.Item::key).containsExactly("salary","fee","probation","city","rest","months");
        assertThat(result).extracting(ComparisonEngine.Item::status).containsExactly("DIFF","FEE","MISSING","SAME","SAME","SAME");
        assertThat(result.get(0).summary()).contains("少了 3,000 元");
        assertThat(result.get(0).evidence().get(0).value()).isEqualTo("未明确");
        assertThat(result.get(0).evidence().get(2).quote()).contains("绩效最高 3000 元");
        assertThat(result.get(0).evidence().get(2).highlight()).isEqualTo("5000 元");
        assertThat(result.get(1).evidence().get(1).value()).isEqualTo("培训费 2,000 元");
    }

    @ParameterizedTest @ValueSource(strings = {"固定底薪是 8K", "底薪为8千元", "基本工资：0.8万元/月",
        "无责底薪 ８０００ 元", "固定工资 8,000 元", "底薪人民币8000元", "月基本工资为 8000"})
    void equivalentAmounts(String chat) {
        var item = row("salary", "", chat, "固定月薪：8000 元");
        assertThat(item.status()).isEqualTo("SAME");
        assertThat(item.evidence().get(1).value()).isEqualTo("8,000 元");
        assertThat(chat).contains(item.evidence().get(1).highlight());
    }

    @ParameterizedTest @ValueSource(strings = {"综合月薪 8–12K", "月薪8000元（含绩效）", "年薪 20 万元",
        "底薪 6K-8K", "底薪面议", "底薪8000到12000元", "固定月薪最高 10000 元", "月薪8K，绩效另计"})
    void noDishonestDifferenceWithIncompatibleBasis(String ad) {
        var item = row("salary", ad, "", "底薪 5000元，绩效 3000 元");
        assertThat(item.status()).isEqualTo("MISSING");
        assertThat(item.summary()).doesNotContain("少了","多了");
    }

    @Test void aSingleSourceMayNotHideConflictingQuotes() {
        var item = row("salary", "", "入职底薪 5000 元，转正后底薪 8000 元。", "底薪8000元");
        assertThat(item.status()).isEqualTo("MISSING");
        assertThat(item.summary()).contains("多种");
    }

    @Test void dayRateHasItsOwnUnit() {
        var rows = engine.analyze("实习日薪220元", "月薪6000元", "实习津贴180元/天");
        assertThat(rows).filteredOn(r -> r.status().equals("DIFF")).extracting(ComparisonEngine.Item::key)
            .containsExactly("daily");
        assertThat(row("daily", "日薪220元", "", "日薪 180 元").summary()).contains("40 元");
    }

    @ParameterizedTest @ValueSource(strings = {"无需缴纳培训费", "不收取任何保证金", "公司承担培训费", "培训费由公司承担",
        "免收培训费", "不会收取押金", "免费培训，无需支付任何费用", "入职不需要缴纳任何费用", "培训费为0元", "不收押金和工服费"})
    void negativeFeeStatementsAreNotAlerts(String text) {
        assertThat(engine.analyze("", text, "")).noneMatch(r -> r.status().equals("FEE"));
    }

    @ParameterizedTest @ValueSource(strings = {"缴纳2000元培训费", "先办理培训贷，入职后按月还", "入职需交押金 300 元",
        "岗位需要支付 500 元保证金", "培训费不退", "不收培训费，但要交押金", "入职前交工服费", "先自费培训再入职",
        "培训费可报销，请先垫付 2000 元", "入职前需缴费 300 元"})
    void alertsOnFeesWithoutCallingFraud(String text) {
        var item = row("fee", "", text, "");
        assertThat(item.status()).isEqualTo("FEE");
        assertThat(item.summary()).doesNotContain("已确认诈骗","一定违法");
        assertThat(text).contains(item.evidence().get(1).highlight());
    }

    @ParameterizedTest @CsvSource({
        "probation,试用期为三个月,试用期3个月,SAME", "probation,无试用期,试用期1个月,DIFF",
        "rest,周末双休,大小周,DIFF", "rest,做五休二,双休,SAME", "months,13薪,14 薪,DIFF",
        "city,工作地点在杭州市滨江区,工作城市：杭州,SAME", "city,工作地点上海,工作地点北京,DIFF",
        "insurance,入职即缴纳社保,转正后缴纳社保,DIFF", "probation,试用期3个月,薪酬另议,MISSING"
    })
    void commonPromises(String key, String chat, String offer, String status) {
        assertThat(row(key, "", chat, offer).status()).isEqualTo(status);
    }

    @Test void noRecognizablePromises() {
        assertThat(engine.analyze("这是一条招聘公告", "欢迎加入我们。", "")).isEmpty();
    }

    @Test void questionContainsActualSources() {
        var item = row("salary", "底薪 7000 元", "底薪 5000 元", "");
        assertThat(item.status()).isEqualTo("DIFF");
        assertThat(item.summary()).contains("HR 沟通").contains("2,000 元").doesNotContain("录用通知中");
        assertThat(item.question()).contains("7,000","5,000");
    }

    @Test void reportDoesNotInventAgreementWhenNothingIsWrittenDown() {
        assertThat(row("salary", "底薪8k", "底薪 8000", "").status()).isEqualTo("MISSING");
    }

    @Test void highlightingIsAlwaysTraceableToRealText() {
        String doc = "第一段。\n固定月薪：８，０００ 元。\n工作地点：上海，入职前要交材料押金 300 元。周末双休，14薪。";
        assertThat(engine.analyze(doc, "", "")).isNotEmpty().allSatisfy(row -> {
            var e = row.evidence().get(0);
            assertThat(doc).contains(e.quote());
            assertThat(e.quote()).contains(e.highlight());
        });
    }
}
