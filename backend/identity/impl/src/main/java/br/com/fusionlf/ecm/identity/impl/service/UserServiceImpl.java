package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.commons.api.exceptions.ObjectNotFoundException;
import br.com.fusionlf.ecm.commons.api.vo.Email;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.api.exception.TooManyRequestsException;
import br.com.fusionlf.ecm.identity.api.exception.UserAlreadyExistsException;
import br.com.fusionlf.ecm.identity.api.exception.UserNotFoundException;
import br.com.fusionlf.ecm.identity.api.service.AuthenticationProvider;
import br.com.fusionlf.ecm.identity.api.service.UserService;
import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.identity.impl.entity.UserEntity;
import br.com.fusionlf.ecm.identity.impl.infra.security.RateLimiter;
import br.com.fusionlf.ecm.identity.impl.mapper.UserDomainMapper;
import br.com.fusionlf.ecm.identity.impl.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class UserServiceImpl implements UserService {

    private static final Logger log = LoggerFactory.getLogger(UserServiceImpl.class);
    private static final int MAX_PAGE_SIZE = 100;

    private final UserRepository repository;
    private final AuthenticationProvider authenticationProvider;
    private final RateLimiter rateLimiter;
    private final UserDomainMapper mapper;

    public UserServiceImpl(UserRepository repository, AuthenticationProvider authenticationProvider, RateLimiter rateLimiter) {
        this.repository = repository;
        this.authenticationProvider = authenticationProvider;
        this.rateLimiter = rateLimiter;
        this.mapper = UserDomainMapper.of();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public User create(User user, String rawPassword) throws BaseException {
        try {
            if (user == null) {
                throw new DomainException("User is required");
            }
            if (user.getEmail() == null) {
                throw new DomainException("Email is required");
            }

            String lower = user.getEmail().value().trim().toLowerCase();
            Email normalized = Email.of(lower);
            user.setEmail(normalized);

            validateName(user.getName());
            validatePassword(rawPassword);

            if (repository.existsByEmailLower(lower)) {
                throw new UserAlreadyExistsException(lower, null);
            }

            user.setPasswordHash(authenticationProvider.hash(rawPassword));
            if (user.getGlobalStatus() == null) {
                user.setGlobalStatus(UserStatus.ACTIVE);
            }

            user.setCreatedAt(LocalDateTime.now());
            user.setUpdatedAt(LocalDateTime.now());

            UserEntity entity = mapper.toEntity(user);
            entity.setId(null);
            UserEntity saved;

            try {
                saved = repository.save(entity);
            } catch (DataIntegrityViolationException e) {
                throw new UserAlreadyExistsException(lower, null);
            }

            log.info("User created id={}", saved.getId());
            return mapper.toDomain(saved);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to create user: " + e.getMessage(), e);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public User findById(UUID id) throws BaseException {
        try {
            if (id == null) {
                throw new DomainException("Id is required");
            }
            Optional<UserEntity> opt = repository.findById(id);
            if (opt.isEmpty()) {
                throw new UserNotFoundException("User not found: " + id);
            }
            return mapper.toDomain(opt.get());
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to find user: " + e.getMessage(), e);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public User findByEmail(String email) throws BaseException {
        try {
            if (email == null || email.isBlank()) {
                throw new DomainException("Email is required");
            }
            Optional<UserEntity> opt = repository.findByEmailLower(email.trim().toLowerCase());
            if (opt.isEmpty()) {
                throw new UserNotFoundException("User not found: " + email);
            }
            return mapper.toDomain(opt.get());
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to find user: " + e.getMessage(), e);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Page<User> findAll(String search, UserStatus status, Pageable pageable) throws BaseException {
        try {
            Pageable capped = capPageable(pageable);
            Page<UserEntity> page = repository.findAll(capped);

            String lowered = search == null ? null : search.trim().toLowerCase();

            List<User> filtered = page.getContent().stream()
                    .map(mapper::toDomain)
                    .filter(u -> status == null || u.getGlobalStatus() == status)
                    .filter(u -> lowered == null || lowered.isBlank()
                            || (u.getName() != null && u.getName().toLowerCase().contains(lowered))
                            || (u.getEmail() != null && u.getEmail().value().toLowerCase().contains(lowered)))
                    .toList();

            return new PageImpl<>(filtered, capped, page.getTotalElements());
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to list users: " + e.getMessage(), e);
        }
    }

    @Override
    @Transactional
    public User update(UUID id, String name, String username) throws BaseException {
        try {
            if (id == null) {
                throw new DomainException("Id is required");
            }

            Optional<UserEntity> userSaved = repository.findById(id);
            if (userSaved.isEmpty()) {
                throw new UserNotFoundException("User not found: " + id);
            }

            UserEntity userBeforeUpdate = userSaved.get();
            if (name != null) {
                validateName(name);
                userBeforeUpdate.setName(name);
            }
            if (username != null) {
                userBeforeUpdate.setUsername(username.trim());
            }

            UserEntity userAfterSaved = repository.update(userBeforeUpdate);
            return mapper.toDomain(userAfterSaved);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to update user: " + e.getMessage(), e);
        }
    }

    @Override
    @Transactional
    public void blockGlobal(UUID id, String reason) throws BaseException {
        try {
            UUID requester = CompanyContext.getCurrentUserId();
            String key = "block-global:" + (requester == null ? "anon" : requester);
            if (!rateLimiter.tryAcquireByIp(key)) {
                throw new TooManyRequestsException("Too many block-global requests", 60);
            }

            Optional<UserEntity> userSaved = repository.findById(id);
            if (userSaved.isEmpty()) {
                throw new ObjectNotFoundException("User not found: " + id);
            }

            UserEntity entity = userSaved.get();
            entity.setGlobalStatus(UserStatus.BLOCKED_GLOBAL);
            repository.update(entity);
            log.warn("User blocked globally id={} reason={}", id, reason);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to block user: " + e.getMessage(), e);
        }
    }

    @Override
    @Transactional
    public void unblockGlobal(UUID id) throws BaseException {
        try {
            Optional<UserEntity> userSaved = repository.findById(id);
            if (userSaved.isEmpty()) {
                throw new UserNotFoundException("User not found: " + id);
            }

            UserEntity userBeforeUpdate = userSaved.get();
            userBeforeUpdate.setGlobalStatus(UserStatus.ACTIVE);
            repository.update(userBeforeUpdate);
            log.info("User unblocked globally id={}", id);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to unblock user: " + e.getMessage(), e);
        }
    }

    private void validateName(String name) {
        if (name == null || name.trim().length() < 2 || name.trim().length() > 120) {
            throw new DomainException("Name size must be 2..120");
        }
    }

    private void validatePassword(String rawPassword) {
        if (rawPassword == null || rawPassword.length() < 8 || rawPassword.length() > 128) {
            throw new DomainException("Password size must be 8..128");
        }
    }

    private Pageable capPageable(Pageable pageable) {
        if (pageable == null) {
            return PageRequest.of(0, 20);
        }
        int size = Math.min(pageable.getPageSize(), MAX_PAGE_SIZE);
        return PageRequest.of(pageable.getPageNumber(), size, pageable.getSort());
    }
}
