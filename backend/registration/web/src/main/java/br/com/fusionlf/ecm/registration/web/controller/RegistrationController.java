package br.com.fusionlf.ecm.registration.web.controller;

import br.com.fusionlf.ecm.commons.api.web.AbstractController;
import br.com.fusionlf.ecm.company.api.domain.Company;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.registration.api.service.RegistrationResult;
import br.com.fusionlf.ecm.registration.api.service.RegistrationService;
import br.com.fusionlf.ecm.registration.web.dto.RegistrationRequestDTO;
import br.com.fusionlf.ecm.registration.web.dto.RegistrationResponseDTO;
import br.com.fusionlf.ecm.registration.web.mapper.RegistrationWebMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

@RestController
@RequestMapping("/internal/registrations")
@Tag(name = "Registration")
@Validated
public class RegistrationController extends AbstractController {

    private final RegistrationService registrationService;
    private final RegistrationWebMapper mapper;

    public RegistrationController(RegistrationService registrationService) {
        this.registrationService = registrationService;
        this.mapper = RegistrationWebMapper.of();
    }

    @PostMapping
    @Operation(summary = "Public self-registration (company + admin + auto-login)")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Registration created with JWT"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "409", description = "Document or email already registered"),
            @ApiResponse(responseCode = "429", description = "Too many requests")
    })
    public ResponseEntity<RegistrationResponseDTO> register(
            @Valid @RequestBody RegistrationRequestDTO dto,
            HttpServletRequest request) {
        Company company = mapper.toCompanyDomain(dto.getCompany());
        User admin = mapper.toUserDomain(dto.getAdmin());
        RegistrationResult result = registrationService.register(
                company, admin, dto.getAdmin().getPassword(), resolveClientIp(request));
        RegistrationResponseDTO response = mapper.toResponseDTO(result);
        URI location = URI.create("/internal/registrations/" + result.company().getId());
        return buildSuccessResponseCreated(response, location);
    }

    private String resolveClientIp(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            String first = forwarded.split(",")[0].trim();
            if (!first.isBlank()) {
                return first;
            }
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            return realIp.trim();
        }
        String remoteAddr = request.getRemoteAddr();
        return remoteAddr != null && !remoteAddr.isBlank() ? remoteAddr : "unknown";
    }
}
