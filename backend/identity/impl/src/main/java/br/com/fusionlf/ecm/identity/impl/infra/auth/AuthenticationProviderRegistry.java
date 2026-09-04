package br.com.fusionlf.ecm.identity.impl.infra.auth;

import br.com.fusionlf.ecm.identity.api.service.AuthResult;
import br.com.fusionlf.ecm.identity.api.service.AuthenticationProvider;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class AuthenticationProviderRegistry {

    private final List<AuthenticationProvider> providers;

    public AuthenticationProviderRegistry(List<AuthenticationProvider> providers) {
        this.providers = providers;
    }

    public AuthenticationProvider getProvider(String type) {
        final String normalized = type == null ? "local" : type;
        return providers.stream()
                .filter(p -> p.supports(normalized))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No AuthenticationProvider for type: " + normalized));
    }

    public AuthResult authenticate(String type, String email, String rawPassword) {
        AuthenticationProvider provider = getProvider(type);
        return provider.authenticate(email, rawPassword);
    }

    public List<AuthenticationProvider> getProviders() {
        return providers;
    }
}
