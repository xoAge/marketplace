package io.github.xoage.marketplace.inventory.support;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import java.util.Arrays;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

public final class TestJwt {

    public static final String ALICE = "11111111-1111-1111-1111-111111111111";
    public static final String BOB = "22222222-2222-2222-2222-222222222222";

    private TestJwt() {
    }

    public static RequestPostProcessor as(String sub, String... scopes) {
        return jwt()
                .jwt(j -> j.subject(sub))
                .authorities(Arrays.stream(scopes)
                        .<GrantedAuthority>map(scope -> new SimpleGrantedAuthority("SCOPE_" + scope))
                        .toList());
    }
}
