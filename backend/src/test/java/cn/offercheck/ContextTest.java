package cn.offercheck;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;

class ContextTest {
    private final ComparisonEngine engine = new ComparisonEngine();
    private ComparisonEngine.Item item(String key, String chat, String letter) {
        return engine.analyze("",chat,letter).stream().filter(i -> i.key().equals(key)).findFirst().orElseThrow();
    }

    @ParameterizedTest @CsvSource({
        "salary,试用期底薪 5000 元,转正后底薪 8000 元",
        "salary,转正后底薪 8000 元,试用期底薪 5000 元",
        "salary,试用期底薪 5000 元,底薪 8000 元",
        "salary,底薪税前 8000 元,税后底薪 6500 元",
        "salary,底薪 6000 元（税后）,底薪 9000 元（税前）",
        "salary,我：底薪为 9000 元吗？,底薪 6000 元",
        "salary,候选人：底薪 9000 元,底薪 6000 元",
        "salary,请问固定底薪 8K 吗,底薪 6000 元",
        "salary,固定底薪 8K 起,底薪 6000 元",
        "salary,底薪 8000 元含提成,底薪 6000 元",
        "daily,实习津贴为150-200元/天,日薪 180 元",
        "daily,每天 200 至 300 元/天,日薪 300 元",
        "city,工作地点杭州或上海,工作地点杭州",
        "months,最高 14 薪,13 薪",
        "rest,请问是双休吗？,单休"
    })
    void unlikeConditionsShouldNotBeSubtracted(String key, String chat, String letter) {
        assertThat(item(key,chat,letter).status()).isEqualTo("MISSING");
    }

    @ParameterizedTest @CsvSource({
        "salary,试用期固定底薪 8K,试用期底薪 6千,DIFF",
        "salary,税后底薪 8000 元,底薪 8000 元（税后）,SAME",
        "salary,转正后底薪 8000 元,转正后底薪 5000 元,DIFF",
        "daily,日薪 200 元,200元/天,SAME",
        "insurance,试用期不交社保,入职即缴社保,DIFF",
        "insurance,转正后缴纳五险一金,试用期满后购买社保,SAME",
        "rest,周末大小周,单休,DIFF"
    })
    void compareMatchingConditions(String key,String chat,String letter,String status) {
        assertThat(item(key,chat,letter).status()).isEqualTo(status);
    }

    @Test void actualAnswerOverridesApplicantsQuestion() {
        var row = item("salary","我：固定月薪 9000 元吗？\nHR：底薪 7500 元。","底薪 7500 元。");
        assertThat(row.status()).isEqualTo("SAME");
        assertThat(row.evidence().get(1).highlight()).contains("7500");
    }

    @ParameterizedTest @ValueSource(strings={"请问需要交培训费吗？","我：入职有押金吗","入职前无需缴费","岗前培训费公司承担",
        "培训费用为0元","不需要缴纳任何押金","入职前不需要办理贷款","公司全额负担培训费"})
    void separateQuestionsAndNegations(String text) {
        assertThat(engine.analyze("",text,"")).noneMatch(i->i.status().equals("FEE"));
    }

    @ParameterizedTest @ValueSource(strings={"不要押金但要交培训费","不收押金但是需要培训费 500 元",
        "先垫付培训费之后由公司报销","不会收押金，仅收取工服费 300 元","入职前需要缴费","不通过培训不退还培训费",
        "先交 300 元材料费，试用期后退还","培训费 2000 元，可以分期"})
    void retainRealPaymentRequirement(String text) {
        assertThat(item("fee",text,"").status()).isEqualTo("FEE");
    }

    @Test void noWarningForNoEvidenceDoesNotImplyAnAllClear() {
        assertThat(engine.analyze("五险一金，团队氛围好","欢迎沟通","")).isEmpty();
    }
}
