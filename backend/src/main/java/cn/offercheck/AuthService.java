package cn.offercheck;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class AuthService {
    record Config(boolean demo, boolean registration, boolean reviewerAvailable) {}
    record Credentials(String login, String password, String name) {}
    record Session(String token, Account account) {}
    private record Window(long start, int requests) {}

    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(11);
    private final SecureRandom random = new SecureRandom();
    private final String dummyHash = passwords.encode("never-authenticate-" + random.nextLong());
    private final JdbcTemplate jdbc;
    private final Map<String, Window> attempts = new ConcurrentHashMap<>();
    private final boolean demo;
    private final boolean registration;

    AuthService(JdbcTemplate jdbc, @Value("${offer.demo}") boolean demo,
                @Value("${offer.registration}") boolean registration, @Value("${server.address}") String bind) {
        if (demo && !bind.equals("127.0.0.1") && !bind.equals("::1")) {
            throw new IllegalStateException("Demo accounts are restricted to the loopback interface");
        }
        this.jdbc = jdbc;
        this.demo = demo;
        this.registration = registration;
    }

    boolean isDemoEnabled() { return demo; }

    Config config() {
        return new Config(demo, registration, Boolean.TRUE.equals(jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM accounts WHERE role='REVIEWER')", Boolean.class)));
    }

    // Small local limiter. Public deployments also limit request rates at the reverse proxy.
    void limit(String client) {
        long now = System.currentTimeMillis();
        if (attempts.size() > 2000) attempts.entrySet().removeIf(e -> now - e.getValue().start > 60_000);
        Window window = attempts.compute(client, (key, old) -> old == null || now - old.start >= 60_000
            ? new Window(now, 1) : new Window(old.start, old.requests + 1));
        if (window.requests > 30) throw new ApiError(429, "操作过于频繁，请一分钟后再试");
    }

    private String normalize(String login) {
        String clean = ApiError.field(login, "账号", 32, true).toLowerCase(Locale.ROOT);
        if (!clean.matches("[a-z0-9][a-z0-9_-]{2,31}")) {
            throw ApiError.bad("账号需为 3–32 位英文字母、数字、下划线或短横线，首位为字母或数字");
        }
        return clean;
    }

    private String securePassword(String value) {
        if (value == null || value.isBlank() || value.length() < 8 || value.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw ApiError.bad("密码至少 8 个字符，最多 72 字节");
        }
        return passwords.encode(value);
    }

    private Account byLogin(String login) {
        return jdbc.query("SELECT id,login,display_name,role FROM accounts WHERE login=?",
            (row, i) -> Account.read(row), login).stream().findFirst().orElse(null);
    }

    Account create(String login, String name, String password, String role) {
        try {
            jdbc.update("INSERT INTO accounts(login,display_name,password_hash,role,created_at) VALUES(?,?,?,?,?)",
                normalize(login), ApiError.field(name, "昵称", 32, true), securePassword(password), role,
                System.currentTimeMillis());
        } catch (DuplicateKeyException ex) {
            throw new ApiError(409, "这个账号已被使用，请换一个账号");
        }
        return byLogin(login);
    }

    Account seed(String login, String name, String password, String role) {
        String clean = normalize(login);
        Account existing = byLogin(clean);
        if (existing == null) return create(clean, name, password, role);
        if (!existing.role().equals(role)) throw new IllegalStateException("Seed login role conflict");
        return existing;
    }

    @Transactional
    public Session register(Credentials input) {
        if (!registration) throw new ApiError(403, "当前服务没有开放注册");
        String login = normalize(input.login);
        if (login.startsWith("demo-")) throw ApiError.bad("请换一个账号");
        return issue(create(login, input.name, input.password, "STUDENT"));
    }

    Session login(Credentials input) {
        String login = normalize(input.login);
        if (input.password == null || input.password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ApiError(401, "登录信息有误");
        }
        String hash = jdbc.query("SELECT password_hash FROM accounts WHERE login=?",
            (row, i) -> row.getString(1), login).stream().findFirst().orElse(null);
        boolean matches = passwords.matches(input.password, hash == null ? dummyHash : hash);
        if (!matches || hash == null || login.startsWith("demo-")) throw new ApiError(401, "账号或密码有误");
        return issue(byLogin(login));
    }

    Session demo(String role) {
        if (!demo) throw ApiError.missing();
        String login = switch (role) {
            case "student" -> "demo-student";
            case "reviewer" -> "demo-reviewer";
            default -> throw ApiError.bad("不支持的演示身份");
        };
        Account account = byLogin(login);
        if (account == null) throw new ApiError(503, "演示数据正在初始化");
        return issue(account);
    }

    private Session issue(Account account) {
        long now = System.currentTimeMillis();
        jdbc.update("DELETE FROM user_sessions WHERE expires_at<=?", now);
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        jdbc.update("INSERT INTO user_sessions(token_hash,account_id,expires_at) VALUES(?,?,?)",
            digest(token), account.id(), now + 12L * 3600 * 1000);
        return new Session(token, account);
    }

    Account authenticate(String token) {
        Account actor = jdbc.query("""
            SELECT a.id,a.login,a.display_name,a.role FROM accounts a
              JOIN user_sessions s ON s.account_id=a.id WHERE s.token_hash=? AND s.expires_at>?
            """, (row, i) -> Account.read(row), digest(token), System.currentTimeMillis())
            .stream().findFirst().orElseThrow(() -> new ApiError(401, "会话已失效，请重新登录"));
        if (!demo && actor.login().startsWith("demo-")) throw new ApiError(401, "演示模式已关闭");
        return actor;
    }

    void logout(String token) {
        jdbc.update("DELETE FROM user_sessions WHERE token_hash=?", digest(token));
    }

    private static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
