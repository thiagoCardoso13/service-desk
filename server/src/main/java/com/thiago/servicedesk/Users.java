package com.thiago.servicedesk;

import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class Users {
    private static final String SELECT = "select id, username, display_name, role from users ";
    private final JdbcClient db;

    Users(JdbcClient db) {
        this.db = db;
    }

    Optional<User> byUsername(String username) {
        return db.sql(SELECT + "where username = ?").param(username).query(User.class).optional();
    }

    Optional<User> byId(long id) {
        return db.sql(SELECT + "where id = ?").param(id).query(User.class).optional();
    }

    List<User> staff() {
        return db.sql(SELECT + "where role <> 'REQUESTER' order by display_name").query(User.class).list();
    }

    Optional<String> passwordHash(String username) {
        return db.sql("select password_hash from users where username = ?")
                .param(username).query(String.class).optional();
    }

    void create(String username, String displayName, User.Role role, String passwordHash) {
        db.sql("insert into users (username, display_name, role, password_hash) values (?, ?, ?, ?)")
                .params(username, displayName, role.name(), passwordHash).update();
    }
}
