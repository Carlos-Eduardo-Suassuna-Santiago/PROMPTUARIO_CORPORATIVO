package br.edu.ifrn.promptuario.iam.service;

import br.edu.ifrn.promptuario.iam.dto.DoctorListResponseDTO;
import br.edu.ifrn.promptuario.iam.dto.DoctorResponseDTO;
import br.edu.ifrn.promptuario.iam.dto.PatientRegisterDTO;
import br.edu.ifrn.promptuario.iam.dto.ProfessionalNameDTO;
import br.edu.ifrn.promptuario.iam.dto.UserCreateDTO;
import br.edu.ifrn.promptuario.iam.dto.UserListResponseDTO;
import br.edu.ifrn.promptuario.iam.dto.UserResponseDTO;
import br.edu.ifrn.promptuario.iam.dto.UserUpdateDTO;
import br.edu.ifrn.promptuario.iam.exception.ConflictException;
import br.edu.ifrn.promptuario.iam.exception.ResourceNotFoundException;
import br.edu.ifrn.promptuario.iam.messaging.IamEventPublisher;
import br.edu.ifrn.promptuario.iam.messaging.events.UserCreatedEvent;
import br.edu.ifrn.promptuario.iam.messaging.events.UserDeactivatedEvent;
import br.edu.ifrn.promptuario.iam.model.Role;
import br.edu.ifrn.promptuario.iam.model.User;
import br.edu.ifrn.promptuario.iam.repository.RefreshTokenRepository;
import br.edu.ifrn.promptuario.iam.repository.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final IamEventPublisher eventPublisher;
    private final IamAuditService auditService;
    private final SessionService sessionService;

    @Autowired
    public UserService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            IamEventPublisher eventPublisher,
            IamAuditService auditService,
            SessionService sessionService
    ) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.eventPublisher = eventPublisher;
        this.auditService = auditService;
        this.sessionService = sessionService;
    }

    /** Backward-compatible constructor used by unit tests and simple embedders. */
    public UserService(UserRepository userRepository, RefreshTokenRepository refreshTokenRepository,
                       PasswordEncoder passwordEncoder, IamEventPublisher eventPublisher) {
        this(userRepository, refreshTokenRepository, passwordEncoder, eventPublisher, null, null);
    }

    @Transactional
    public UserResponseDTO createUser(UserCreateDTO dto) {
        User user = createUser(dto.email(), dto.password(), dto.fullName(), dto.role(), dto.cpf());
        recordAudit("users", "INSERT", user, null, java.util.Map.of("email", user.getEmail(), "role", user.getRole().name()));
        return UserResponseDTO.fromEntity(user);
    }

    @Transactional
    public UserResponseDTO registerPatient(PatientRegisterDTO dto) {
        User user = createUser(dto.email(), dto.password(), dto.fullName(), Role.PATIENT, dto.cpf());
        recordAudit("users", "INSERT", user, null, java.util.Map.of("email", user.getEmail(), "role", "PATIENT"));
        return UserResponseDTO.fromEntity(user);
    }

    @Transactional
    public void deactivateUser(String userId, String reason, String adminId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado"));
        if (!user.isActive()) {
            return;
        }

        Instant deactivatedAt = Instant.now();
        user.setActive(false);
        user.setDeactivatedAt(deactivatedAt);
        user.setDeactivationReason(reason);
        refreshTokenRepository.revokeAllByUserId(userId);
        if (sessionService != null) sessionService.revokeAll(userId, "USER_DEACTIVATED");
        eventPublisher.publishUserDeactivated(new UserDeactivatedEvent(userId, reason, adminId, deactivatedAt));
        recordAudit("users", "DEACTIVATE", user, null, java.util.Map.of("reason", reason));
    }

    @Transactional(readOnly = true)
    public UserListResponseDTO listUsers(int page, int size, Role role, Boolean isActive) {
        int normalizedPage = Math.max(0, page - 1);
        Pageable pageable = PageRequest.of(normalizedPage, size);
        Page<User> users;
        if (role != null && isActive != null) {
            users = userRepository.findByRoleAndIsActive(role, isActive, pageable);
        } else if (isActive != null) {
            users = userRepository.findByIsActive(isActive, pageable);
        } else if (role != null) {
            users = userRepository.findByRole(role, pageable);
        } else {
            users = userRepository.findAll(pageable);
        }

        return new UserListResponseDTO(
                users.getContent().stream().map(UserResponseDTO::fromEntity).toList(),
                users.getTotalElements(),
                normalizedPage + 1,
                size
        );
    }

    @Transactional(readOnly = true)
    public UserResponseDTO getUserById(String id) {
        return userRepository.findById(id)
                .map(UserResponseDTO::fromEntity)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado"));
    }

    @Transactional
    public UserResponseDTO updateUser(String id, UserUpdateDTO dto) {
        User user = getUser(id);
        if (dto.email() != null && !dto.email().isBlank()) {
            String email = dto.email().trim().toLowerCase(java.util.Locale.ROOT);
            userRepository.findByEmailIgnoreCase(email).filter(found -> !found.getId().equals(id))
                    .ifPresent(found -> { throw new ConflictException("E-mail ou CPF já cadastrado"); });
            user.setEmail(email);
        }
        if (dto.cpf() != null) {
            String cpf = normalizeCpf(dto.cpf());
            if (cpf != null) {
                userRepository.findByCpf(cpf).filter(found -> !found.getId().equals(id))
                        .ifPresent(found -> { throw new ConflictException("E-mail ou CPF já cadastrado"); });
            }
            user.setCpf(cpf);
        }
        if (dto.fullName() != null && !dto.fullName().isBlank()) {
            user.setFullName(dto.fullName().trim());
        }
        recordAudit("users", "UPDATE", user, null, java.util.Map.of("email", user.getEmail(), "fullName", user.getFullName()));
        return UserResponseDTO.fromEntity(user);
    }

    @Transactional
    public UserResponseDTO assignRole(String id, Role role) {
        User user = getUser(id);
        user.setRole(role);
        recordAudit("users", "ROLE_CHANGE", user, null, java.util.Map.of("role", role.name()));
        return UserResponseDTO.fromEntity(user);
    }

    @Transactional
    public void reactivateUser(String id) {
        User user = getUser(id);
        user.setActive(true);
        user.setDeactivatedAt(null);
        user.setDeactivationReason(null);
        recordAudit("users", "REACTIVATE", user, null, java.util.Map.of("active", true));
    }

    @Transactional(readOnly = true)
    public DoctorListResponseDTO listDoctors() {
        List<DoctorResponseDTO> doctors = userRepository.findByRoleAndIsActiveTrue(Role.DOCTOR).stream()
                .map(user -> new DoctorResponseDTO(user.getId(), user.getFullName(), user.getEmail(), null, null))
                .toList();
        return new DoctorListResponseDTO(doctors, doctors.size());
    }

    @Transactional(readOnly = true)
    public List<ProfessionalNameDTO> findAppointmentProfessionals(List<String> ids) {
        if (ids.isEmpty() || ids.size() > 10) {
            throw new IllegalArgumentException("Informe de 1 a 10 identificadores de profissionais");
        }
        return userRepository.findProfessionalNames(ids, List.of(Role.ADMIN, Role.DOCTOR, Role.ATTENDANT));
    }

    private User createUser(String email, String password, String fullName, Role role, String cpf) {
        String normalizedEmail = email.trim().toLowerCase(java.util.Locale.ROOT);
        String normalizedCpf = normalizeCpf(cpf);
        validateUniqueIdentity(normalizedEmail, normalizedCpf);

        User user = new User(normalizedEmail, passwordEncoder.encode(password), fullName.trim(), role);
        user.setCpf(normalizedCpf);
        user = userRepository.saveAndFlush(user);

        eventPublisher.publishUserCreated(new UserCreatedEvent(
                user.getId(), user.getEmail(), user.getFullName(), user.getRole().name(), user.getCpf(), user.getCreatedAt()
        ));
        return user;
    }

    private User getUser(String id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado"));
    }

    private void validateUniqueIdentity(String email, String cpf) {
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("E-mail ou CPF já cadastrado");
        }
        if (cpf != null && userRepository.existsByCpf(cpf)) {
            throw new ConflictException("E-mail ou CPF já cadastrado");
        }
    }

    private String normalizeCpf(String cpf) {
        return cpf == null || cpf.isBlank() ? null : cpf.trim();
    }

    private void recordAudit(String table, String operation, User target,
                             java.util.Map<String, Object> oldValues,
                             java.util.Map<String, Object> newValues) {
        if (auditService != null) auditService.record(table, operation, target, oldValues, newValues);
    }
}
