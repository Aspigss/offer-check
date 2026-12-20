package cn.offercheck;

import java.sql.ResultSet;
import java.sql.SQLException;

record Account(long id, String login, String name, String role) {
    static Account read(ResultSet rs) throws SQLException {
        return new Account(rs.getLong("id"), rs.getString("login"), rs.getString("display_name"), rs.getString("role"));
    }

    void requireStudent() {
        if (!role.equals("STUDENT")) throw ApiError.denied();
    }

    void requireReviewer() {
        if (!role.equals("REVIEWER")) throw ApiError.denied();
    }
}
