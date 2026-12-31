package edu.gtu.sptm.common.error;

import org.junit.jupiter.api.Test;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;

class ConnectionLostTest {

    private static boolean lost(String message, String state) {
        return GlobalExceptionHandler.isConnectionLost(new RuntimeException("rollback failed", new SQLException(message, state)));
    }

    @Test
    void recognizesALostDatabaseConnectionBehindOtherExceptions() {
        assertThat(lost("terminating connection due to administrator command", "57P01")).isTrue();
        assertThat(lost("An I/O error occurred", "08006")).isTrue();
        assertThat(lost("Connection is closed", null)).isTrue();
        assertThat(lost("syntax error", "42601")).isFalse();
        assertThat(GlobalExceptionHandler.isConnectionLost(new NullPointerException())).isFalse();
    }
}
