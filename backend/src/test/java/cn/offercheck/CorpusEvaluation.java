package cn.offercheck;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Opt-in, local evaluation. One target field per line, counts every line,
 * and reports only opaque example IDs and labels, never the source text.
 * Run with mvn -f backend/pom.xml -Dtest=CorpusEvaluation test
 */
class CorpusEvaluation {
    private static final List<String> LABELS = List.of("DIFF", "MISSING", "FEE", "SAME", "NONE");
    private static final Set<String> OPEN = Set.of("DIFF", "MISSING", "FEE");

    @Test void measure() throws Exception {
        Path file = Path.of(System.getProperty("casesFile", "src/test/resources/scenarios.tsv"));
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        assertTrue(lines.size() > 1, "A header and at least one sample are required");
        assertEquals("id\tkey\texpected\tad\tchat\tletter", lines.get(0).replace("\uFEFF",""));
        Set<String> ids = new HashSet<>();
        int matched = 0, tp = 0, fp = 0, fn = 0;
        int[][] matrix = new int[LABELS.size()][LABELS.size()];
        var engine = new ComparisonEngine();
        var errors = new StringBuilder();
        for (int row=1; row<lines.size(); row++) {
            String[] fields = lines.get(row).split("\t",-1);
            String where = "Invalid row " + (row + 1);
            assertEquals(6, fields.length, where);
            assertTrue(fields[0].matches("[\\w-]{1,40}") && ids.add(fields[0]), where);
            assertTrue(Arrays.stream(Term.values()).anyMatch(t -> t.key.equals(fields[1])), where);
            String expected = fields[2];
            assertTrue(LABELS.contains(expected),where);
            for (int col=3; col<6; col++) {
                if (fields[col].equals("〈空〉")) fields[col] = "";
                fields[col] = fields[col].replace("\\n","\n");
                assertTrue(fields[col].length() <= 10000, where);
            }
            String actual = engine.analyze(fields[3], fields[4], fields[5]).stream()
                .filter(item -> item.key().equals(fields[1])).map(ComparisonEngine.Item::status)
                .findFirst().orElse("NONE");
            matrix[LABELS.indexOf(expected)][LABELS.indexOf(actual)]++;
            if (expected.equals(actual)) matched++;
            else errors.append("| ").append(fields[0]).append(" | ").append(expected)
                .append(" | ").append(actual).append(" |\n");
            if (OPEN.contains(actual)) {
                if (OPEN.contains(expected)) tp++;
                else fp++;
            } else if (OPEN.contains(expected)) fn++;
        }
        StringBuilder report = new StringBuilder("# 核对规则离线评测\n\n");
        report.append("样例数 ").append(ids.size()).append("，目标字段分类一致 ").append(matched).append(" 条。\n\n");
        report.append("需追问为正类。TP = ").append(tp).append("，FP = ").append(fp).append("，FN = ").append(fn)
            .append("。精确率 ").append(percent(tp,tp+fp)).append("，召回率 ").append(percent(tp,tp+fn))
            .append("，F1 ").append(percent(2*tp,2*tp+fp+fn)).append("。\n\n");
        report.append("行是预期类别，列是实际类别。只计该行指定的字段。\n\n| 预期 / 实际 | ")
            .append(String.join(" | ",LABELS)).append(" |\n|---|" + "---|".repeat(LABELS.size()) + "\n");
        for (int i=0; i<LABELS.size(); i++) {
            report.append("| ").append(LABELS.get(i)).append(" |");
            for (int count : matrix[i]) report.append(' ').append(count).append(" |");
            report.append('\n');
        }
        if (!errors.isEmpty()) report.append("\n| 编号 | 预期 | 实际 |\n|---|---|---|\n").append(errors);
        report.append("\n结果只描述本次输入。随仓库提供的虚构样例用于开发和回归，不能代表真实求职材料的准确率。\n");
        Files.createDirectories(Path.of("target"));
        Files.writeString(Path.of("target/evaluation.md"),report,StandardCharsets.UTF_8);
        System.out.println("Evaluated " + ids.size() + " rows, " + matched + " exact matches. See target/evaluation.md");
        // Alternate labelled files are for measurement; a mismatch should not stop a study.
        if (System.getProperty("casesFile") == null) assertEquals(ids.size(),matched,"Review target/evaluation.md");
    }

    private String percent(int n, int d) {
        return d == 0 ? "无定义" : String.format(Locale.ROOT,"%.1f%%",100.0*n/d);
    }
}
