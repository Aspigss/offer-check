package cn.offercheck;

import cn.offercheck.EvidenceExtractor.Hit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
class ComparisonEngine {
    private static final String[] SOURCE = {"招聘广告", "HR 沟通", "录用通知"};
    record Evidence(String value, String quote, String highlight, int offset, String caveat) {}
    record Item(String key, String label, String status, String summary, String question, List<Evidence> evidence) {
        boolean needsAction() { return !status.equals("SAME"); }
    }

    List<Item> analyze(String ad, String chat, String letter) {
        var texts = List.of(new EvidenceExtractor(ad).extract(), new EvidenceExtractor(chat).extract(),
                            new EvidenceExtractor(letter).extract());
        List<Item> result = new ArrayList<>();
        for (Term term : Term.values()) {
            Hit[] hits = texts.stream().map(source -> source.get(term)).toArray(Hit[]::new);
            Item item = compare(term, hits);
            if (item != null) result.add(item);
        }
        result.sort(Comparator.comparingInt(item -> switch (item.status) {
            case "DIFF" -> 0; case "FEE" -> 1; case "MISSING" -> 2; default -> 3;
        }));
        return List.copyOf(result);
    }

    private Item compare(Term term, Hit[] hits) {
        List<Integer> known = new ArrayList<>();
        List<Evidence> evidence = new ArrayList<>();
        boolean mentioned = false, ambiguous = false, fee = false;
        String caveat = "";
        String distinction = "";
        for (int i = 0; i < hits.length; i++) {
            Hit h = hits[i];
            if (h == null) {
                evidence.add(new Evidence("未提及", "", "", -1, ""));
                continue;
            }
            mentioned = true;
            fee |= h.fee();
            ambiguous |= h.uncertain() && !h.value().equals("未明确");
            if (!h.context().caveat().isEmpty()) caveat = h.context().caveat();
            if (!h.uncertain()) {
                if (term.money() && !known.isEmpty() && distinction.isEmpty()) {
                    distinction = hits[known.get(0)].context().distinction(h.context());
                }
                known.add(i);
            }
            evidence.add(new Evidence(h.value(), h.quote(), h.highlight(), h.offset(), h.context().caveat()));
        }
        if (!mentioned) return null;
        String status;
        String summary;
        String question = "您好，想进一步确认，" + term.ask;
        if (!distinction.isEmpty()) {
            status = "MISSING";
            summary = distinction + "暂不计算差额。";
            question = "您好，请问能否按试用期和转正后分别列出薪资，注明税前或税后、固定部分与浮动部分？";
        } else if (term == Term.FEE && (fee || !ambiguous)) {
            status = fee ? "FEE" : "SAME";
            summary = fee ? "发现涉及个人付费或贷款的表述，请在付款前核实。"
                          : "识别到免交或由单位承担费用的表述，请留存原文。";
        } else if (ambiguous) {
            status = "MISSING";
            summary = caveat.isEmpty() ? "同一份材料中有多种表述或附加条件，请先确认适用情形。"
                : "识别到" + caveat + "，暂不作为明确承诺对比。";
        } else {
            int last = known.isEmpty() ? -1 : known.get(known.size() - 1);
            int previous = -1;
            for (int i : known) {
                if (!hits[i].value().equals(hits[last].value())) previous = i;
            }
            if (previous >= 0) {
                status = "DIFF";
                Hit earlier = hits[previous], later = hits[last];
                String pair = SOURCE[previous] + "中是 " + earlier.value() + "，" + SOURCE[last] + "中是 " + later.value();
                if (term.money()) {
                    int delta = later.amount() - earlier.amount();
                    summary = SOURCE[last] + "中的" + term.label + (delta < 0 ? "少了 " : "多了 ")
                        + EvidenceExtractor.format(Math.abs(delta)) + " 元";
                } else {
                    summary = term.label + "的表述不同，" + pair + "。";
                }
                question = "您好，想确认一下" + term.label + "。" + pair + "，请问以哪个为准？能否写入录用文件？";
            } else if (known.size() < 2 || last != 2) {
                status = "MISSING";
                if (term == Term.SALARY && (known.isEmpty() || (hits[0] != null && hits[0].uncertain()))) {
                    summary = "综合薪资与固定底薪的口径可能不同，未找到可直接对比的两份固定月薪。";
                } else if (last != 2) {
                    summary = "录用通知中未识别到明确的" + term.label + "，建议取得书面确认。";
                } else {
                    summary = "只在录用通知中识别到明确的" + term.label + "，缺少其他可对照的表述。";
                }
            } else {
                status = "SAME";
                summary = "可比较的" + term.label + "均为 " + hits[last].value() + "，请留意原文的适用条件。";
            }
        }
        return new Item(term.key, term.label, status, summary, question, List.copyOf(evidence));
    }
}
