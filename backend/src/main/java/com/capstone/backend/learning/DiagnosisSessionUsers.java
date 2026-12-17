package com.capstone.backend.learning;

import com.capstone.backend.common.SessionUsers;
import com.capstone.backend.user.User;
import com.capstone.backend.user.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.net.InetAddress;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Local-only anonymous assessment identity, separate from normal login and real user records. */
@Component
public class DiagnosisSessionUsers {
    private static final String LOCAL_USER_ID = "LOCAL_DIAGNOSIS_USER_ID";
    private final SessionUsers authenticated;
    private final UserRepository users;
    private final Environment environment;
    private final String datasourceUrl;

    public DiagnosisSessionUsers(SessionUsers authenticated, UserRepository users,
            Environment environment, @Value("${spring.datasource.url:}") String datasourceUrl) {
        this.authenticated = authenticated;
        this.users = users;
        this.environment = environment;
        this.datasourceUrl = datasourceUrl;
    }

    public User require(HttpServletRequest request) {
        HttpSession session = request.getSession();
        if (!"true".equals(request.getHeader("X-Local-Diagnosis"))) {
            return authenticated.require(session);
        }
        // Never enable anonymous diagnostic identities against a production or shared database.
        if (environment.acceptsProfiles(Profiles.of("prod", "mysql"))
                || !datasourceUrl.startsWith("jdbc:h2:mem:")
                || !isLoopback(request.getRemoteAddr())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Local diagnosis requires the local development database.");
        }
        synchronized (session) {
            if (session.getAttribute(LOCAL_USER_ID) instanceof Long id) {
                var existing = users.findById(id);
                if (existing.isPresent()) return existing.get();
            }
            // No usable login credential or LOGIN_USER_ID is created.
            User user = users.save(new User("diagnosis-" + UUID.randomUUID() + "@local.invalid",
                "!LOCAL_DIAGNOSIS_NO_LOGIN"));
            session.setAttribute(LOCAL_USER_ID, user.getId());
            return user;
        }
    }

    private static boolean isLoopback(String address) {
        try {
            return InetAddress.getByName(address).isLoopbackAddress();
        } catch (Exception ex) {
            return false;
        }
    }
}
