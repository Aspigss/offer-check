package cn.offercheck;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;

class FeeContextTest {
    private final ComparisonEngine engine = new ComparisonEngine();

    @ParameterizedTest @ValueSource(strings = {
        "岗前培训费全部由公司承担，个人无须垫付。",
        "培训费公司支付，无需个人先垫付。",
        "应聘者不用自己先垫付培训费。",
        "公司不要求办理贷款，不收取课程费。",
        "不用办贷款，培训费全免。",
        "本公司无押金，免缴报名费。",
        "报名费由单位支付，不用员工垫资。",
        "我：入职要办贷款交课程费吗？"
    })
    void doNotInventPersonalExpenses(String text) {
        assertThat(engine.analyze("", text, "")).noneMatch(item -> item.status().equals("FEE"));
    }

    @ParameterizedTest @ValueSource(strings = {
        "不用交培训费，但是报到要办贷款。",
        "公司不要求办理贷款，但需支付 500 元课程费。",
        "培训费由公司承担，要个人先垫付。",
        "培训费用公司全额负担，需员工垫资后报销。",
        "无经验可入职但要交押金。",
        "无经验学员需缴纳培训费。",
        "没有经验需要缴纳材料费。",
        "无责底薪 5000 元另收工服费。"
    })
    void keepConditionsInTheRightClause(String text) {
        assertThat(engine.analyze("", text, "")).anyMatch(item -> item.status().equals("FEE"));
    }
}
