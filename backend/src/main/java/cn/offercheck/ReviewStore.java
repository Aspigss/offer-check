package cn.offercheck;

import java.util.List;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ReviewStore {
    record Request(long offerId, int version, String excerpt, String question) {}
    record Response(String reply) {}
    record Review(long id, Long offerId, String position, String company, int version,
                  String excerpt, String question, long submittedAt, String reply, Long repliedAt, Long readAt) {}
    record Signals(long pending, long unread, long newestId, long latestReply, long total) {}

    private static final Pattern EMAIL = Pattern.compile("(?i)(?<![\\w._%+-])[a-z0-9._%+-]{1,64}@[a-z0-9.-]{1,100}\\.[a-z]{2,20}");
    private static final Pattern ID_CARD = Pattern.compile("(?<!\\d)\\d{17}[0-9xX](?!\\d)");
    private static final Pattern MOBILE = Pattern.compile("(?<!\\d)(?:\\+?86[ -]?)?1[3-9]\\d[ -]?\\d{4}[ -]?\\d{4}(?!\\d)");
    private static final Pattern SOCIAL = Pattern.compile("(?i)(?:微信号?|微[信訊]|WeChat|QQ|VX)[：:\\s]*[a-zA-Z0-9_@.-]{5,32}");
    private final JdbcTemplate jdbc;
    ReviewStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    // The original ad, chat and letter never enter a reviewer query.
    static String redact(String value) {
        value = EMAIL.matcher(value).replaceAll("[邮箱]");
        value = ID_CARD.matcher(value).replaceAll("[证件号]");
        value = MOBILE.matcher(value).replaceAll("[电话]");
        return SOCIAL.matcher(value).replaceAll("[联系方式]");
    }

    private static Review read(java.sql.ResultSet rs, boolean own) throws java.sql.SQLException {
        return new Review(rs.getLong("id"), own ? Long.valueOf(rs.getLong("offer_id")) : null,
            own ? rs.getString("position_name") : null, own ? rs.getString("company") : null,
            rs.getInt("offer_version"), rs.getString("excerpt"), rs.getString("question"),
            rs.getLong("submitted_at"), rs.getString("reply"), rs.getObject("replied_at", Long.class),
            own ? rs.getObject("read_at", Long.class) : null);
    }

    List<Review> forOffer(Account actor, Long offerId) {
        actor.requireStudent();
        String query = """
            SELECT r.*,o.position_name,o.company FROM reviews r JOIN offers o ON o.id=r.offer_id
            WHERE o.owner_id=?
            """ + (offerId != null ? " AND o.id=?" : "") + " ORDER BY r.submitted_at DESC,r.id DESC";
        Object[] params = offerId == null ? new Object[]{actor.id()} : new Object[]{actor.id(), offerId};
        return jdbc.query(query, (row, i) -> read(row, true), params);
    }

    List<Review> list(Account actor) {
        if (actor.role().equals("STUDENT")) return forOffer(actor, null);
        actor.requireReviewer();
        return jdbc.query("""
            SELECT id, offer_version, excerpt, question, submitted_at, reply, replied_at FROM reviews
            ORDER BY (replied_at IS NULL) DESC,COALESCE(replied_at,submitted_at) DESC,id DESC
            """, (row, i) -> read(row, false));
    }

    Signals signals(Account actor) {
        boolean student = actor.role().equals("STUDENT");
        String query = """
            SELECT COALESCE(SUM(r.replied_at IS NULL),0) AS pending,
            COALESCE(SUM(r.replied_at IS NOT NULL AND r.read_at IS NULL),0) AS unread,
            COALESCE(MAX(r.id),0) AS newest, COALESCE(MAX(r.replied_at),0) AS latest, COUNT(*) AS total FROM reviews r
            """ + (student ? " JOIN offers o ON o.id=r.offer_id WHERE o.owner_id=?" : "");
        return jdbc.queryForObject(query, (rs, i) -> new Signals(rs.getLong(1), student ? rs.getLong(2) : 0,
            rs.getLong(3), rs.getLong(4), rs.getLong(5)), student ? new Object[]{actor.id()} : new Object[0]);
    }

    @Transactional
    public Review submit(Account actor, Request input) {
        actor.requireStudent();
        String question = ApiError.field(redact(ApiError.field(input.question, "复核问题", 600, true)), "复核问题", 600, true);
        String excerpt = ApiError.field(redact(ApiError.field(input.excerpt, "分享片段", 3000, true)), "分享片段", 3000, true);
        Integer current = jdbc.query("SELECT version FROM offers WHERE id=? AND owner_id=? FOR UPDATE",
            (rs, i) -> rs.getInt(1), input.offerId, actor.id()).stream().findFirst().orElseThrow(ApiError::missing);
        if (current != input.version) throw ApiError.conflict();
        if (Boolean.FALSE.equals(jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM accounts WHERE role='REVIEWER')", Boolean.class))) {
            throw new ApiError(409, "服务尚未开通老师复核，请联系维护人员");
        }
        if (Boolean.TRUE.equals(jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM reviews WHERE offer_id=? AND pending_slot=1)", Boolean.class, input.offerId))) {
            throw new ApiError(409, "已有复核申请正在处理，请先撤回或等待回复");
        }
        jdbc.update("""
            INSERT INTO reviews(offer_id,offer_version,excerpt,question,submitted_at) VALUES(?,?,?,?,?)
            """, input.offerId, input.version, excerpt, question, System.currentTimeMillis());
        return forOffer(actor, input.offerId).get(0);
    }

    @Transactional
    public void reply(Account actor, long id, Response input) {
        actor.requireReviewer();
        String message = ApiError.field(input.reply, "复核意见", 2000, true);
        int count = jdbc.update("""
            UPDATE reviews SET reviewer_id=?,reply=?,replied_at=?,pending_slot=NULL
            WHERE id=? AND pending_slot=1
            """, actor.id(), message, System.currentTimeMillis(), id);
        if (count != 1) throw new ApiError(409, "学生已撤回或申请已处理，请刷新列表");
    }

    @Transactional
    public void withdraw(Account actor, long id) {
        actor.requireStudent();
        int count = jdbc.update("""
            DELETE r FROM reviews r JOIN offers o ON r.offer_id=o.id
            WHERE r.id=? AND o.owner_id=?
            """, id, actor.id());
        if (count != 1) throw ApiError.missing();
    }

    @Transactional
    public void markRead(Account actor, long id) {
        actor.requireStudent();
        jdbc.update("""
            UPDATE reviews r JOIN offers o ON r.offer_id=o.id
            SET r.read_at=? WHERE r.id=? AND o.owner_id=? AND r.replied_at IS NOT NULL AND r.read_at IS NULL
            """, System.currentTimeMillis(), id, actor.id());
    }
}
