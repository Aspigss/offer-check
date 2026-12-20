package cn.offercheck;

import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class SeedData implements ApplicationRunner {
    private final AuthService auth;
    private final JdbcTemplate jdbc;
    private final String reviewerLogin;
    private final String reviewerPassword;

    SeedData(AuthService auth, JdbcTemplate jdbc,
             @Value("${offer.reviewer-login}") String reviewerLogin,
             @Value("${offer.reviewer-password}") String reviewerPassword) {
        this.auth = auth;
        this.jdbc = jdbc;
        this.reviewerLogin = reviewerLogin;
        this.reviewerPassword = reviewerPassword;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!reviewerPassword.isBlank()) {
            if (reviewerPassword.length() < 12 || reviewerLogin.toLowerCase(java.util.Locale.ROOT).startsWith("demo-")) {
                throw new IllegalArgumentException("Configure a non-demo reviewer and a password of at least 12 characters.");
            }
            auth.seed(reviewerLogin, "就业指导老师", reviewerPassword, "REVIEWER");
        }
        if (!auth.isDemoEnabled()) return;
        boolean seeded = Boolean.TRUE.equals(jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM accounts WHERE login='demo-student')", Boolean.class));
        auth.seed("demo-reviewer", "陈老师", UUID.randomUUID().toString(), "REVIEWER");
        Account student = auth.seed("demo-student", "林同学", UUID.randomUUID().toString(), "STUDENT");
        if (seeded) return;
        long now = System.currentTimeMillis();
        sample(student.id(), "星桥科技", "Java 后端开发工程师", "杭州",
            "Java 后端开发工程师，工作城市：杭州。\n综合月薪 8–12K，13 薪，周末双休。",
            "咱们这边的固定底薪是 8000 元。\n试用期 3 个月。入职前需要交培训费 2000 元。\n工作地点在杭州，双休，13 薪。",
            "每月底薪 5000 元，绩效最高 3000 元。\n工作地点：杭州。周末双休，全年 13 薪。", now);
        sample(student.id(), "橙屿设计", "交互设计实习生", "上海",
            "工作地点：上海，双休，实习日薪 220 元。",
            "实习日薪 220 元，周末双休。工作城市上海。无需支付任何培训费。",
            "实习日薪 180 元，工作地点上海，双休。", now - 86_400_000L);
        sample(student.id(), "远帆数据", "数据分析师", "深圳",
            "工作地点深圳，固定月薪 10K，14 薪，双休。",
            "底薪 1 万元，工作地点在深圳。试用期三个月，14 薪，周末双休。",
            "基本工资 10000 元/月，试用期 3 个月。工作城市：深圳。双休，14 薪。", now - 2 * 86_400_000L);
    }

    private void sample(long id, String company, String position, String city, String ad, String chat,
                        String letter, long time) {
        jdbc.update("""
            INSERT INTO offers(owner_id,company,position_name,city,ad,chat,letter,created_at,updated_at)
              VALUES(?,?,?,?,?,?,?,?,?)
            """, id, company, position, city, ad, chat, letter, time, time);
    }
}
