package cn.offercheck;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Only run on an isolated demo database. Every test rolls its business data back.
 * Use mvn "-Dtest=*Test,*IT" test with OFFER_CHECK_TEST_MYSQL=true.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIfEnvironmentVariable(named="OFFER_CHECK_TEST_MYSQL", matches="true")
class WorkflowIT {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate db;

    private JsonNode request(MockHttpServletRequestBuilder builder, String token, Object body, int code) throws Exception {
        if (token != null) builder.header("Authorization","Bearer " + token);
        if (body != null) builder.contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsBytes(body));
        var response = mvc.perform(builder).andExpect(status().is(code)).andReturn().getResponse();
        return mapper.readTree(response.getContentAsByteArray());
    }

    private String demo(String role) throws Exception {
        return request(post("/api/auth/demo/" + role), null, null, 200).get("token").asText();
    }

    private String student() throws Exception {
        var form = Map.of("login","user" + UUID.randomUUID().toString().substring(0,8),
                          "name","接口测试同学","password",UUID.randomUUID().toString());
        return request(post("/api/auth/register"), null, form, 200).get("token").asText();
    }

    private Map<String, Object> material(int version, String letter) {
        return Map.of("version",version, "company","私密企业名", "position","测试实习", "city","广州",
            "ad","内部原文 不能发给老师。日薪220元。","chat","日薪 220元；私人信息。","letter",letter);
    }

    private long create(String token) throws Exception {
        JsonNode report = request(post("/api/offers"), token, material(0,"日薪180元。"), 200);
        assertThat(report.at("/items/0/status").asText()).isEqualTo("DIFF");
        return report.at("/offer/id").asLong();
    }

    private Map<String,Object> share(long id) {
        return Map.of("offerId",id, "version",1, "question","请帮忙核对日薪，联系方式 138 0000 1234",
            "excerpt","日薪 180 元，曾经说 220 元。abc@example.org 微信号:demo12345");
    }

    private long submit(String token, long id) throws Exception {
        return request(post("/api/reviews"), token, share(id), 200).get("id").asLong();
    }

    private int count(String table, long offerId) {
        return db.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE offer_id=?", Integer.class, offerId);
    }

    @Test void registrationLoginLogoutAndRoleChecks() throws Exception {
        String login = "s" + UUID.randomUUID().toString().substring(0,8);
        var data = Map.of("login", login, "password", "Random_1234", "name", "林同学");
        var session = request(post("/api/auth/register"), null, data, 200);
        assertThat(session.at("/account/role").asText()).isEqualTo("STUDENT");
        String token = session.get("token").asText();
        assertThat(db.queryForObject("SELECT password_hash FROM accounts WHERE login=?",String.class,login))
            .isNotEqualTo(data.get("password"));
        assertThat(db.queryForObject("SELECT COUNT(*) FROM user_sessions WHERE token_hash=?",Integer.class,token)).isZero();
        request(post("/api/auth/logout"),token,null,200);
        request(get("/api/auth/me"),token,null,401);
        request(get("/api/offers"),null,null,401);
        request(post("/api/auth/login"),null,Map.of("login",login,"password","oops"),401);
        request(post("/api/auth/login"),null,data,200);
        request(post("/api/auth/register"),null,Map.of("role","REVIEWER","login","user","name","x","password","12345678"),400);
        request(get("/api/offers"),demo("reviewer"),null,403);
    }

    @Test void editsInvalidateOldConfirmationsAndPendingShares() throws Exception {
        String owner = student();
        long id = create(owner);
        String path = "/api/offers/" + id;
        var note = Map.of("version",1, "note","HR 书面确认按 220 元发放");
        request(put(path + "/confirmations/daily"),owner,note,200);
        assertThat(count("confirmations",id)).isOne();
        assertThat(request(get("/api/offers"),owner,null,200).at("/0/open").asInt()).isZero();
        request(delete(path + "/confirmations/daily?version=1"),owner,null,200);
        assertThat(count("confirmations",id)).isZero();
        request(put(path + "/confirmations/daily"),owner,note,200);
        submit(owner,id);
        JsonNode report = request(put(path), owner, material(1,"日薪220元。"),200);
        assertThat(report.at("/items/0/status").asText()).isEqualTo("SAME");
        assertThat(report.at("/offer/version").asInt()).isEqualTo(2);
        assertThat(count("confirmations",id)).isZero();
        assertThat(count("reviews",id)).isZero();
        request(put(path),owner,material(1,"日薪300元。"),409);
        request(delete(path + "?version=1"),owner,null,409);
        request(delete(path + "?version=2"),owner,null,200);
        request(get(path),owner,null,404);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM offers WHERE id=?", Integer.class,id)).isZero();
    }

    @Test void reviewRoundTripSharesOnlySelectedTextAndSupportsRevocation() throws Exception {
        String owner = student(), teacher = demo("reviewer");
        long id = create(owner);
        long review = submit(owner,id);
        String path="/api/reviews/" + review;
        request(post("/api/reviews"),owner,share(id),409);
        var list = request(get("/api/reviews"),teacher,null,200);
        assertThat(list.toString()).contains("日薪 180 元","[电话]","[邮箱]","[联系方式]")
            .doesNotContain("内部原文","私密企业名","私人信息","138 0000 1234","abc@example.org","demo12345");
        var response = Map.of("reply","请先向 HR 取得书面更正。");
        request(post(path + "/reply"),owner,response,403);
        request(post(path + "/reply"),teacher,response,200);
        request(post(path + "/reply"),teacher,response,409);
        assertThat(request(get("/api/reviews/signals"),owner,null,200).get("unread").asInt()).isOne();
        assertThat(request(get("/api/reviews"),owner,null,200).at("/0/reply").asText()).isEqualTo(response.get("reply"));
        request(post(path + "/read"),owner,null,200);
        assertThat(request(get("/api/reviews/signals"),owner,null,200).get("unread").asInt()).isZero();
        long next = submit(owner,id);
        request(delete("/api/reviews/" + next),owner,null,200);
        request(post("/api/reviews/" + next + "/reply"),teacher,response,409);
        assertThat(count("reviews",id)).isOne();
        request(delete("/api/offers/" + id + "?version=1"),owner,null,200);
        assertThat(count("reviews",id)).isZero();
    }

    @Test void anotherStudentCannotReadModifyDeleteOrSharePrivateRecords() throws Exception {
        String owner = student(), other = student();
        long id = create(owner), review = submit(owner,id);
        String path = "/api/offers/" + id;
        request(get(path),other,null,404);
        request(put(path),other,material(1,"日薪111元"),404);
        request(delete(path + "?version=1"),other,null,404);
        request(post("/api/reviews"),other,share(id),404);
        request(delete("/api/reviews/" + review),other,null,404);
        assertThat(request(get("/api/reviews"),other,null,200)).isEmpty();
        assertThat(request(get("/api/offers"),other,null,200)).isEmpty();
    }

    @Test void malformedDocumentsNeverPersist() throws Exception {
        String owner = student();
        for (var body : List.of(Map.of("company","A","position","B"),Map.of("ad","测试"),
            Map.of("company","A","position","B","letter","a".repeat(10001)))) {
            request(post("/api/offers"),owner,body,400);
        }
        assertThat(request(get("/api/offers"),owner,null,200)).isEmpty();
    }
}
