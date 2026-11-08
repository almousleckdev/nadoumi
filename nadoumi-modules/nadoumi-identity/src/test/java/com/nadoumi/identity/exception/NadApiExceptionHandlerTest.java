package com.nadoumi.identity.exception;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.mock.web.MockHttpServletRequest;

class NadApiExceptionHandlerTest {

    private static final String CONSTRAINT_MESSAGE =
            "Duplicate entry 'abc' for key 'nad_scholarship.uk_scholarship_slug'";

    private final NadApiExceptionHandler handler = new NadApiExceptionHandler();
    private final Logger handlerLog = (Logger) LoggerFactory.getLogger(NadApiExceptionHandler.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

    @BeforeEach
    void attachAppender() {
        appender.start();
        handlerLog.addAppender(appender);
    }

    @AfterEach
    void detachAppender() {
        handlerLog.detachAppender(appender);
    }

    @Test
    void shouldLogTheViolatedConstraintAndRequest_whenAUniqueKeyIsViolated() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/staff/scholarships");
        DuplicateKeyException failure = new DuplicateKeyException("insert failed",
                new RuntimeException(CONSTRAINT_MESSAGE));

        handler.duplicate(failure, request);

        assertThat(appender.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage())
                    .contains("uk_scholarship_slug")
                    .contains("POST /api/staff/scholarships");
        });
    }

    @Test
    void shouldReturnGenericConflictWithoutInternals_whenAUniqueKeyIsViolated() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/staff/scholarships");
        DuplicateKeyException failure = new DuplicateKeyException("insert failed",
                new RuntimeException(CONSTRAINT_MESSAGE));

        ProblemDetail problem = handler.duplicate(failure, request);

        assertThat(problem.getStatus()).isEqualTo(HttpStatus.CONFLICT.value());
        assertThat(problem.getDetail()).doesNotContain("uk_scholarship_slug").doesNotContain("abc");
    }
}
