package br.com.fusionlf.ecm.identity.web.internal.mapper;

import br.com.fusionlf.ecm.commons.api.vo.Email;
import br.com.fusionlf.ecm.identity.api.domain.CurrentUser;
import br.com.fusionlf.ecm.identity.api.domain.LoginToken;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.identity.api.service.AuthService;
import br.com.fusionlf.ecm.identity.web.internal.dto.LoginResponseDTO;
import br.com.fusionlf.ecm.identity.web.internal.dto.MeResponseDTO;
import br.com.fusionlf.ecm.identity.web.internal.dto.UserResponseDTO;
import br.com.fusionlf.ecm.identity.web.internal.dto.UserSaveDTO;

public final class UserWebMapper {

    private UserWebMapper() {
    }

    public static UserWebMapper of() {
        return new UserWebMapper();
    }

    public User toDomain(UserSaveDTO dto) {
        if (dto == null) {
            return null;
        }
        User user = new User();
        if (dto.getEmail() != null) {
            user.setEmail(Email.of(dto.getEmail().trim().toLowerCase()));
        }
        user.setName(dto.getName());
        user.setUsername(dto.getUsername());
        return user;
    }

    public UserResponseDTO toResponseDTO(User user) {
        if (user == null) {
            return null;
        }
        UserResponseDTO dto = new UserResponseDTO();
        dto.setId(user.getId());
        dto.setEmail(user.getEmail() == null ? null : user.getEmail().value());
        dto.setName(user.getName());
        dto.setUsername(user.getUsername());
        dto.setGlobalStatus(user.getGlobalStatus());
        dto.setCreatedAt(user.getCreatedAt());
        return dto;
    }

    public LoginResponseDTO toLoginResponseDTO(LoginToken token) {
        if (token == null) {
            return null;
        }
        LoginResponseDTO dto = new LoginResponseDTO();
        dto.setAccessToken(token.accessToken());
        dto.setTokenType(token.tokenType());
        dto.setExpiresIn(token.expiresIn());
        dto.setUserId(token.userId());
        dto.setCompanyId(token.companyId());
        dto.setRoles(token.roles());
        return dto;
    }

    public MeResponseDTO toMeResponseDTO(CurrentUser current) {
        if (current == null) {
            return null;
        }
        MeResponseDTO dto = new MeResponseDTO();
        dto.setId(current.id());
        dto.setEmail(current.email());
        dto.setName(current.name());
        dto.setCompanyId(current.companyId());
        dto.setMustChangePassword(current.mustChangePassword());
        dto.setRoles(current.roles());
        return dto;
    }
}
