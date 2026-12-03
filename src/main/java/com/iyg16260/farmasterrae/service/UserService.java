package com.iyg16260.farmasterrae.service;

import com.iyg16260.farmasterrae.dto.user.UserDTO;
import com.iyg16260.farmasterrae.mapper.UserMapper;
import com.iyg16260.farmasterrae.model.Profile;
import com.iyg16260.farmasterrae.model.User;
import com.iyg16260.farmasterrae.repository.ProfileRepository;
import com.iyg16260.farmasterrae.repository.UserRepository;
import com.iyg16260.farmasterrae.spec.UserSpecification;
import org.hibernate.Hibernate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Service
public class UserService implements UserDetailsService {

    private static final int PAGE_SIZE_ADMIN = 9;
    private static final String ADMIN_PROFILE = "ADMIN";
    private static final String USER_NOT_FOUND = "Usuario no encontrado";

    private final UserRepository userRepository;
    private final ProfileRepository profileRepository;
    private final UserMapper userMapper;
    private final SessionRevocationService sessionRevocationService;

    public UserService(UserRepository userRepository, ProfileRepository profileRepository, UserMapper userMapper,
                       SessionRevocationService sessionRevocationService) {
        this.userRepository = userRepository;
        this.profileRepository = profileRepository;
        this.userMapper = userMapper;
        this.sessionRevocationService = sessionRevocationService;
    }

    /**
     * Carga el usuario activo cuyo nombre de usuario o email coincide con el identificador recibido
     * (sin distinguir mayúsculas ni espacios exteriores)
     *
     * @param usernameOrEmail nombre de usuario o email introducido en el login
     * @return usuario encontrado
     * @throws UsernameNotFoundException si el identificador está vacío o no corresponde a ningún usuario
     */
    @Override
    public UserDetails loadUserByUsername(String usernameOrEmail) {
        String identifier = normalize(usernameOrEmail);
        if (!StringUtils.hasText(identifier)) {
            throw new UsernameNotFoundException(USER_NOT_FOUND);
        }
        return userRepository.findByUsername(identifier)
                .or(() -> userRepository.findByEmail(identifier))
                .orElseThrow(() -> new UsernameNotFoundException(USER_NOT_FOUND));
    }

    /**
     * Obtiene un usuario por su id
     *
     * @param id id del usuario a buscar
     * @return usuario DTO encontrado
     * @throws ResponseStatusException CONFLICT si no se encuentra el usuario
     */
    public UserDTO getUserById(long id) {
        return userMapper.userToUserDTO(
                userRepository.findById(id)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, USER_NOT_FOUND))
        );
    }

    /**
     * Obtiene un usuario por su nombre de usuario
     *
     * @param username nombre de usuario a buscar
     * @return usuario DTO encontrado
     * @throws ResponseStatusException CONFLICT si no se encuentra el usuario
     */
    public UserDTO getUserByUsername(String username) {
        return userMapper.userToUserDTO(
                userRepository.findByUsername(username)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, USER_NOT_FOUND))
        );
    }

    /**
     * Obtiene una página de todos los usuarios del sistema
     *
     * @param page número de página
     * @return página de usuarios DTO
     */
    public Page<UserDTO> getAllUsers(int page, String keyword, String sort, String dir) {
        Specification<User> spec = new UserSpecification()
                .searchLike(keyword);

        return userRepository.findAll(spec, PageRequest.of(page, PAGE_SIZE_ADMIN, buildSort(sort, dir)))
                .map(userMapper::userToUserDTO);
    }

    /**
     * Actualiza la información de un usuario por su id
     *
     * @param id          id del usuario a actualizar
     * @param userDetails DTO con los datos actualizados del usuario (sin tipo conserva el perfil actual)
     * @return usuario actualizado
     * @throws ResponseStatusException NOT_FOUND si no se encuentra el usuario, CONFLICT si el username o
     *                                 email ya existen
     */
    @Transactional
    public User updateUserById(long id, UserDTO userDetails) {
        return applyUserUpdate(findExistingUserById(id), userDetails);
    }

    /**
     * Actualiza la información de un usuario por su nombre de usuario
     *
     * @param userDetails DTO con los datos actualizados del usuario (sin tipo conserva el perfil actual)
     * @param oldUsername nombre de usuario actual
     * @return usuario actualizado
     * @throws ResponseStatusException NOT_FOUND si no se encuentra el usuario, CONFLICT si el username o
     *                                 email ya existen
     */
    @Transactional
    public User updateUserByUsername(UserDTO userDetails, String oldUsername) {
        return applyUserUpdate(findExistingUserByUsername(oldUsername), userDetails);
    }

    /**
     * Elimina un usuario por su id mediante anonimización
     *
     * @param id id del usuario a eliminar
     * @throws ResponseStatusException NOT_FOUND si no se encuentra el usuario, BAD_REQUEST si es el último
     *                                 administrador
     */
    @Transactional
    public void deleteUserById(long id) {
        softDeleteUser(findExistingUserById(id));
    }

    /**
     * Elimina un usuario por su nombre de usuario mediante anonimización
     *
     * @param username nombre de usuario del usuario a eliminar
     * @throws ResponseStatusException NOT_FOUND si no se encuentra el usuario, BAD_REQUEST si es el último
     *                                 administrador
     */
    @Transactional
    public void deleteUserByUsername(String username) {
        softDeleteUser(findExistingUserByUsername(username));
    }

    /**
     * Obtiene un usuario por id inicializando sus relaciones lazy
     *
     * @param userId id del usuario
     * @return usuario con relaciones inicializadas
     * @throws ResponseStatusException NOT_FOUND si no se encuentra el usuario
     */
    @Transactional
    public User getUser(long userId) {
        User user = findExistingUserById(userId);
        // Inicializa la colección mientras la sesión de Hibernate sigue abierta
        Hibernate.initialize(user.getOrderList());
        return user;
    }

    /**
     * Obtiene todos los perfiles disponibles en el sistema
     *
     * @return lista de perfiles
     */
    public List<Profile> getProfiles() {
        return profileRepository.findAll();
    }

    private User findExistingUserById(long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, USER_NOT_FOUND));
    }

    private User findExistingUserByUsername(String username) {
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, USER_NOT_FOUND));
    }

    /**
     * Copia los datos del DTO (sin modificarlo) y revoca las sesiones si cambia el rol o el nombre de usuario
     */
    private User applyUserUpdate(User user, UserDTO userDetails) {
        String previousUsername = user.getUsername();
        String previousRole = user.getProfile().getType();
        String targetRole = userDetails.getType() != null ? userDetails.getType() : previousRole;
        copyUserDetails(user, userDetails, targetRole);
        User updated = userRepository.save(user);
        if (!Objects.equals(previousRole, targetRole) || !Objects.equals(previousUsername, user.getUsername())) {
            sessionRevocationService.revokeAllSessions(user, previousUsername);
        }
        return updated;
    }

    private void copyUserDetails(User user, UserDTO userDetails, String targetRole) {
        String targetUsername = normalize(userDetails.getUsername());
        String targetEmail = normalize(userDetails.getEmail());
        ensureIdentityAvailable(user, targetUsername, targetEmail);
        userMapper.updateUserFromUserDTO(userDetails, user);
        user.setUsername(targetUsername);
        user.setEmail(targetEmail);
        user.setProfile(profileRepository.findByType(targetRole));
    }

    private void ensureIdentityAvailable(User user, String targetUsername, String targetEmail) {
        if (!Objects.equals(user.getUsername(), targetUsername) && userRepository.existsByUsername(targetUsername)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Nombre de usuario ya existente en la BBDD");
        }
        if (!Objects.equals(user.getEmail(), targetEmail) && userRepository.existsByEmail(targetEmail)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email ya existente en la BBDD");
        }
    }

    private void softDeleteUser(User user) {
        ensureNotLastAdministrator(user);
        String previousUsername = user.getUsername();
        anonymize(user);
        sessionRevocationService.revokeAllSessions(user, previousUsername);
        userRepository.save(user);
    }

    private void ensureNotLastAdministrator(User user) {
        if (ADMIN_PROFILE.equals(user.getProfile().getType())
                && userRepository.findAllByProfileType(ADMIN_PROFILE).size() <= 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tiene que existir al menos un administrador");
        }
    }

    /**
     * Anonimiza los datos de un usuario para cumplir con políticas de eliminación
     */
    private static void anonymize(User user) {
        user.setUsername("deleted_" + user.getId());
        user.setEmail("deleted_" + user.getId() + "@example.com");
        user.setPhone(null);
        user.setAddress(null);
        user.setDeletedAt(LocalDateTime.now());
    }

    private static Sort buildSort(String sort, String dir) {
        if (sort == null) {
            return Sort.unsorted();
        }
        Sort.Direction direction = "desc".equals(dir) ? Sort.Direction.DESC : Sort.Direction.ASC;
        return Sort.by(direction, sort);
    }

    private static String normalize(String value) {
        return value == null ? null : value.trim().toLowerCase(Locale.ROOT);
    }
}
