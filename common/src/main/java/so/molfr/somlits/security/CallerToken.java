package so.molfr.somlits.security;

import java.util.Collection;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

public class CallerToken extends JwtAuthenticationToken {
    private final transient Access access;

    public CallerToken(Jwt jwt, Collection<? extends GrantedAuthority> authorities, Access access) {
        super(jwt, authorities);
        this.access = access;
    }

    public Access access() { return access; }
}
