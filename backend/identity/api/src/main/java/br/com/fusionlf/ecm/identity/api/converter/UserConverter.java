package br.com.fusionlf.ecm.identity.api.converter;

import br.com.fusionlf.ecm.commons.api.vo.Email;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;

/**
 * Manual converter User domain ↔ persistence/filter DTOs.
 * Entity mapping (UserEntity) lives in impl/mapper; this class provides
 * shared helpers without MapStruct (prohibited).
 */
public final class UserConverter {

    private UserConverter() {
    }

    public static UserConverter of() {
        return new UserConverter();
    }

    public User copy(User source) {
        if (source == null) {
            return null;
        }
        User target = new User();
        target.setId(source.getId());
        target.setEmail(source.getEmail());
        target.setName(source.getName());
        target.setUsername(source.getUsername());
        target.setPasswordHash(source.getPasswordHash());
        target.setGlobalStatus(source.getGlobalStatus());
        target.setCreatedAt(source.getCreatedAt());
        target.setUpdatedAt(source.getUpdatedAt());
        return target;
    }

    public User fromPrimitives(String id, String email, String name, String username, String passwordHash, String status) {
        User user = new User();
        if (id != null) {
            user.setId(java.util.UUID.fromString(id));
        }
        if (email != null) {
            user.setEmail(Email.of(email));
        }
        user.setName(name);
        user.setUsername(username);
        user.setPasswordHash(passwordHash);
        if (status != null) {
            user.setGlobalStatus(UserStatus.valueOf(status));
        }
        return user;
    }
}
