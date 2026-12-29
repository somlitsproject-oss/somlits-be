package so.molfr.somlits.test;

import java.util.List;
import java.util.UUID;
import so.molfr.somlits.security.Access;
import so.molfr.somlits.security.Grant;
import so.molfr.somlits.security.Scope;

/** The same people in every dev server. */
public final class DevUsers {
    public record User(String subject, UUID id, String role) {
        public Access access() {
            return new Access(id, true, role == null ? List.of() : List.of(new Grant(role, Scope.NATIONAL)));
        }
    }

    public static final User ADMIN = new User("dev-admin", new UUID(0, 0x21), "R21");
    public static final User AUDITOR = new User("dev-auditor", new UUID(0, 0x22), "R22");
    public static final User CLERK = new User("dev-clerk", new UUID(0, 0x23), null);
    public static final List<User> ALL = List.of(ADMIN, AUDITOR, CLERK);

    private DevUsers() {}
}
