package br.edu.ifrn.promptuario.iam.repository;

import br.edu.ifrn.promptuario.iam.model.SessionStatus;
import br.edu.ifrn.promptuario.iam.model.UserSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface UserSessionRepository extends JpaRepository<UserSession, String> {
    List<UserSession> findByUserIdAndStatus(String userId, SessionStatus status);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update UserSession session
               set session.status = br.edu.ifrn.promptuario.iam.model.SessionStatus.EXPIRED,
                   session.endedAt = :now,
                   session.lastActivityAt = :now,
                   session.closureReason = 'TOKEN_EXPIRED'
             where session.status = br.edu.ifrn.promptuario.iam.model.SessionStatus.ACTIVE
               and session.expiresAt <= :now
            """)
    int expireActiveSessions(@Param("now") Instant now);
}
