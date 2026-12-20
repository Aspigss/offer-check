package cn.offercheck;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static cn.offercheck.ApiError.field;

@Service
class OfferStore {
    record Input(String company, String position, String city, String ad, String chat, String letter, Integer version) {
        Input checked() {
            var parsed = new Input(field(company, "公司名称", 80, true), field(position, "岗位名称", 80, true),
                field(city, "城市", 40, false), field(ad, "招聘广告", 10000, false),
                field(chat, "HR 沟通", 10000, false), field(letter, "录用通知", 10000, false), version);
            if (parsed.ad.isBlank() && parsed.chat.isBlank() && parsed.letter.isBlank()) {
                throw ApiError.bad("至少填写一份材料才能核对");
            }
            return parsed;
        }
    }
    record Offer(long id, String company, String position, String city, String ad, String chat,
                 String letter, int version, long createdAt, long updatedAt) {}
    record Confirmation(String key, String note, long updatedAt) {}
    record Resolution(int version, String note) {}
    record Detail(Offer offer, List<ComparisonEngine.Item> items, List<Confirmation> confirmations,
                  List<ReviewStore.Review> reviews) {}
    record Summary(long id, String company, String position, String city, int version, long updatedAt,
                   int total, int open, boolean reviewing, int unread) {}

    private final JdbcTemplate jdbc;
    private final ComparisonEngine engine;
    private final ReviewStore reviews;

    OfferStore(JdbcTemplate jdbc, ComparisonEngine engine, ReviewStore reviews) {
        this.jdbc = jdbc;
        this.engine = engine;
        this.reviews = reviews;
    }

    private static Offer read(java.sql.ResultSet row, int i) throws java.sql.SQLException {
        return new Offer(row.getLong("id"), row.getString("company"), row.getString("position_name"),
            row.getString("city"), row.getString("ad"), row.getString("chat"), row.getString("letter"),
            row.getInt("version"), row.getLong("created_at"), row.getLong("updated_at"));
    }

    private Offer owned(Account owner, long id, boolean lock) {
        owner.requireStudent();
        String sql = "SELECT * FROM offers WHERE id=? AND owner_id=?" + (lock ? " FOR UPDATE" : "");
        return jdbc.query(sql, OfferStore::read, id, owner.id()).stream().findFirst().orElseThrow(ApiError::missing);
    }

    private Offer forUpdate(Account owner, long id, Integer expected) {
        Offer current = owned(owner, id, true);
        if (expected == null || current.version != expected) throw ApiError.conflict();
        return current;
    }

    private List<ComparisonEngine.Item> analyze(Offer data) {
        return engine.analyze(data.ad, data.chat, data.letter);
    }

    @Transactional(readOnly = true)
    public List<Summary> list(Account owner) {
        owner.requireStudent();
        Map<Long, Set<String>> confirmed = jdbc.query("""
            SELECT c.offer_id, c.field_key FROM confirmations c JOIN offers o ON c.offer_id=o.id
            WHERE o.owner_id=?
            """, (rs, i) -> Map.entry(rs.getLong(1), rs.getString(2)), owner.id()).stream()
            .collect(Collectors.groupingBy(Map.Entry::getKey, Collectors.mapping(Map.Entry::getValue, Collectors.toSet())));
        return jdbc.query("""
            SELECT o.*,
            EXISTS(SELECT 1 FROM reviews r WHERE r.offer_id=o.id AND r.replied_at IS NULL) AS reviewing,
            (SELECT COUNT(*) FROM reviews r WHERE r.offer_id=o.id AND r.replied_at IS NOT NULL AND r.read_at IS NULL) AS unread
            FROM offers o WHERE owner_id=? ORDER BY updated_at DESC,id DESC
            """, (rs, i) -> {
                Offer o = read(rs, i);
                var results = analyze(o);
                var done = confirmed.getOrDefault(o.id, Set.of());
                int open = (int) results.stream().filter(row -> row.needsAction() && !done.contains(row.key())).count();
                return new Summary(o.id, o.company, o.position, o.city, o.version, o.updatedAt, results.size(),
                    open, rs.getBoolean("reviewing"), rs.getInt("unread"));
            }, owner.id());
    }

    @Transactional(readOnly = true)
    public Detail get(Account owner, long id) {
        Offer data = owned(owner, id, false);
        var confirmations = jdbc.query("""
            SELECT field_key,note,updated_at FROM confirmations WHERE offer_id=? ORDER BY updated_at
            """, (row, i) -> new Confirmation(row.getString(1), row.getString(2), row.getLong(3)), id);
        return new Detail(data, analyze(data), confirmations, reviews.forOffer(owner, id));
    }

    @Transactional
    public Detail create(Account owner, Input raw) {
        owner.requireStudent();
        Input data = raw.checked();
        long now = System.currentTimeMillis();
        var generated = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement ps = connection.prepareStatement("""
                INSERT INTO offers(owner_id,company,position_name,city,ad,chat,letter,created_at,updated_at)
                VALUES(?,?,?,?,?,?,?,?,?)
                """, Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, owner.id());
            ps.setString(2, data.company);
            ps.setString(3, data.position);
            ps.setString(4, data.city);
            ps.setString(5, data.ad);
            ps.setString(6, data.chat);
            ps.setString(7, data.letter);
            ps.setLong(8, now);
            ps.setLong(9, now);
            return ps;
        }, generated);
        return get(owner, java.util.Objects.requireNonNull(generated.getKey()).longValue());
    }

    @Transactional
    public Detail edit(Account owner, long id, Input raw) {
        Input data = raw.checked();
        Offer old = forUpdate(owner, id, data.version);
        boolean changed = !old.ad.equals(data.ad) || !old.chat.equals(data.chat) || !old.letter.equals(data.letter);
        if (changed) {
            // Confirmation notes and unanswered shares are associated with the previous evidence.
            jdbc.update("DELETE FROM confirmations WHERE offer_id=?", id);
            jdbc.update("DELETE FROM reviews WHERE offer_id=? AND replied_at IS NULL", id);
        }
        jdbc.update("""
            UPDATE offers SET company=?,position_name=?,city=?,ad=?,chat=?,letter=?,version=version+1,updated_at=?
            WHERE id=? AND owner_id=?
            """, data.company, data.position, data.city, data.ad, data.chat, data.letter,
            System.currentTimeMillis(), id, owner.id());
        return get(owner, id);
    }

    @Transactional
    public void remove(Account owner, long id, int version) {
        forUpdate(owner, id, version);
        jdbc.update("DELETE FROM offers WHERE id=? AND owner_id=?", id, owner.id());
    }

    @Transactional
    public Detail confirm(Account owner, long id, String key, Resolution input) {
        Offer data = forUpdate(owner, id, input.version);
        if (analyze(data).stream().noneMatch(row -> row.key().equals(key) && row.needsAction())) {
            throw ApiError.bad("该项目无需确认，或材料已发生变化");
        }
        String note = field(input.note, "确认记录", 600, true);
        long now = System.currentTimeMillis();
        jdbc.update("""
            INSERT INTO confirmations(offer_id,field_key,note,updated_at) VALUES(?,?,?,?)
            ON DUPLICATE KEY UPDATE note=?,updated_at=?
            """, id, key, note, now, note, now);
        return get(owner, id);
    }

    @Transactional
    public Detail reopen(Account owner, long id, String key, int version) {
        forUpdate(owner, id, version);
        jdbc.update("DELETE FROM confirmations WHERE offer_id=? AND field_key=?", id, key);
        return get(owner, id);
    }
}
