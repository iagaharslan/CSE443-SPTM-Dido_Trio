package edu.gtu.sptm.persistence;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.UUID;

/**
 * The per-User lock that the sync trigger takes on every write (migration V3). Transactions that write many
 * rows take it first, so they cannot deadlock with another transaction of the same User.
 */
@Repository
public class UserChangeLock {

    private final JdbcClient jdbc;

    public UserChangeLock(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Held until the current transaction ends. */
    public void acquire(UUID userId) {
        jdbc.sql("select 1 from (select lock_user_changes(:userId)) as locked")
                .param("userId", userId).query(Integer.class).single();
    }
}
