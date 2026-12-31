package comms.organizations;

import static comms.identity.spi.MembershipStatus.*;
import static comms.identity.spi.OrganizationRole.*;
import static fixture.organizations.OrgRequests.*;
import static org.assertj.core.api.Assertions.*;

import comms.identity.spi.*;
import comms.shared.*;
import fixture.identity.*;
import fixture.organizations.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.ResponseEntity;

@AccessWebTest
class LastOwnerConcurrencyIT {
    @Autowired
    MembershipRows rows;

    @LocalServerPort
    int port;

    OrgRequests r;

    @BeforeEach
    void setup() {
        r = new OrgRequests(port);
    }

    @Autowired
    org.testcontainers.postgresql.PostgreSQLContainer db;

    @Test
    void blockedDemotions() throws Exception {
        var b = new OrgRequests(port);
        owners(b);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<ResponseEntity<String>> first, second;
            try (var lock = new OrgLock(db, r.org)) {
                first = pool.submit(() -> r.role(r.workspacePath, b.user, "MEMBER"));
                second = pool.submit(() -> b.role(r.workspacePath, r.user, "MEMBER"));
                org.awaitility.Awaitility.await().until(() -> fixture.db.LockWaits.count(db) == 2);
            }
            verifyPair(first.get(), second.get(), 200, 403, "FORBIDDEN");
            checkState(1);
        }
    }

    void owners(OrgRequests b) {
        rows.put(r.org, r.user, OWNER, ACTIVE);
        rows.put(r.org, b.user, OWNER, ACTIVE);
    }

    void verifyPair(ResponseEntity<String> a, ResponseEntity<String> b, int success, int failure, String code) {
        if (a.getStatusCode().value() == success) {
            expect(a, success);
            error(b, failure, code);
        } else {
            expect(b, success);
            error(a, failure, code);
        }
    }

    void checkState(int count) {
        assertThat(rows.jdbc()
                        .sql(
                                "select count(*) from org.organization_member where org_id=? and role='OWNER' and status='ACTIVE'")
                        .param(r.org.value())
                        .query(Integer.class)
                        .single())
                .isOne();
        assertThat(rows.jdbc()
                        .sql("select count(*) from iam.security_audit_log where org_id=?")
                        .param(r.org.value())
                        .query(Integer.class)
                        .single())
                .isEqualTo(count);
    }

    @Test
    void races() throws Exception {
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 20; i++)
                for (String operation : List.of("demote", "remove", "leave", "mixed")) {
                    r = new OrgRequests(port);
                    var b = new OrgRequests(port);
                    owners(b);
                    var barrier = new CyclicBarrier(2);
                    var first = pool.submit(() -> {
                        barrier.await();
                        return switch (operation) {
                            case "demote" -> r.role(r.workspacePath, b.user, "ADMIN");
                            case "remove" -> r.remove(r.workspacePath, b.user);
                            default -> r.leave(r.workspacePath);
                        };
                    });
                    var second = pool.submit(() -> {
                        barrier.await();
                        return switch (operation) {
                            case "leave" -> b.leave(r.workspacePath);
                            case "remove" -> b.remove(r.workspacePath, r.user);
                            default -> b.role(r.workspacePath, r.user, "ADMIN");
                        };
                    });
                    var x = first.get();
                    var y = second.get();
                    int changes = 1;
                    switch (operation) {
                        case "demote" -> verifyPair(x, y, 200, 403, "FORBIDDEN");
                        case "remove" -> verifyPair(x, y, 204, 403, "NOT_A_MEMBER");
                        case "leave" -> verifyPair(x, y, 204, 409, "LAST_OWNER");
                        default -> {
                            expect(x, 204);
                            if (y.getStatusCode().value() == 200) changes = 2;
                            else error(y, 404, "MEMBER_NOT_FOUND");
                        }
                    }
                    checkState(changes);
                }
        }
    }
}
