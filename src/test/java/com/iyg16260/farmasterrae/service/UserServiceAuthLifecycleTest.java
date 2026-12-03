package com.iyg16260.farmasterrae.service;

import com.iyg16260.farmasterrae.dto.user.UserDTO;
import com.iyg16260.farmasterrae.mapper.UserMapper;
import com.iyg16260.farmasterrae.model.Profile;
import com.iyg16260.farmasterrae.model.User;
import com.iyg16260.farmasterrae.repository.ProfileRepository;
import com.iyg16260.farmasterrae.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceAuthLifecycleTest {

    private static final long MEMBER_ID = 9L;
    private static final String MEMBER = "member";
    private static final String MEMBER_EMAIL = "member@example.com";
    private static final String USER_ROLE = "USER";
    private static final String ADMIN_ROLE = "ADMIN";

    @Mock
    private UserRepository userRepository;

    @Mock
    private ProfileRepository profileRepository;

    @Mock
    private UserMapper userMapper;

    @Mock
    private SessionRevocationService sessionRevocationService;

    private UserService userService;

    @BeforeEach
    void createService() {
        userService = new UserService(userRepository, profileRepository, userMapper, sessionRevocationService);
    }

    @Nested
    class LoadUserByUsername {

        @Test
        void looksUpTheNormalizedUsername() {
            User member = member(USER_ROLE);
            when(userRepository.findByUsername(MEMBER)).thenReturn(Optional.of(member));

            assertThat(userService.loadUserByUsername("  MeMbEr ")).isSameAs(member);
        }

        @Test
        void fallsBackToTheNormalizedEmail() {
            User member = member(USER_ROLE);
            when(userRepository.findByUsername(MEMBER_EMAIL)).thenReturn(Optional.empty());
            when(userRepository.findByEmail(MEMBER_EMAIL)).thenReturn(Optional.of(member));

            assertThat(userService.loadUserByUsername(" Member@Example.com")).isSameAs(member);
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = "   ")
        void rejectsBlankIdentifiersWithoutQuerying(String identifier) {
            assertThatThrownBy(() -> userService.loadUserByUsername(identifier))
                    .isInstanceOf(UsernameNotFoundException.class);
            verifyNoInteractions(userRepository);
        }

        @Test
        void rejectsUnknownIdentifiers() {
            when(userRepository.findByUsername("ghost")).thenReturn(Optional.empty());
            when(userRepository.findByEmail("ghost")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> userService.loadUserByUsername("ghost"))
                    .isInstanceOf(UsernameNotFoundException.class);
        }
    }

    @Nested
    class UpdateUser {

        @Test
        void roleChangeRevokesSessions() {
            User member = givenMemberById(USER_ROLE);
            givenProfile(ADMIN_ROLE);
            when(userRepository.save(member)).thenReturn(member);

            userService.updateUserById(MEMBER_ID, details(MEMBER, MEMBER_EMAIL, ADMIN_ROLE));

            assertThat(member.getProfile().getType()).isEqualTo(ADMIN_ROLE);
            verify(sessionRevocationService).revokeAllSessions(member, MEMBER);
        }

        @Test
        void renameNormalizesAndRevokesSessionsOfTheOldUsername() {
            User member = givenMemberById(USER_ROLE);
            givenProfile(USER_ROLE);
            when(userRepository.existsByUsername("new_name")).thenReturn(false);
            when(userRepository.save(member)).thenReturn(member);

            userService.updateUserById(MEMBER_ID, details(" New_Name ", " Member@Example.COM ", USER_ROLE));

            assertThat(member.getUsername()).isEqualTo("new_name");
            assertThat(member.getEmail()).isEqualTo(MEMBER_EMAIL);
            verify(sessionRevocationService).revokeAllSessions(member, MEMBER);
        }

        @Test
        void unchangedIdentityAndRoleDoNotRevoke() {
            User member = givenMemberById(USER_ROLE);
            givenProfile(USER_ROLE);
            when(userRepository.save(member)).thenReturn(member);

            assertThat(userService.updateUserById(MEMBER_ID, details(MEMBER, MEMBER_EMAIL, USER_ROLE)))
                    .isSameAs(member);
            verifyNoInteractions(sessionRevocationService);
        }

        @Test
        void missingRoleKeepsTheCurrentOneWithoutMutatingTheRequest() {
            User member = givenMemberByUsername(ADMIN_ROLE);
            givenProfile(ADMIN_ROLE);
            UserDTO request = details(MEMBER, MEMBER_EMAIL, null);

            userService.updateUserByUsername(request, MEMBER);

            assertThat(request.getType()).isNull();
            assertThat(member.getProfile().getType()).isEqualTo(ADMIN_ROLE);
            verify(userRepository).save(member);
            verifyNoInteractions(sessionRevocationService);
        }

        @Test
        void missingUsernameAndEmailAreCopiedAsNull() {
            User member = givenMemberById(USER_ROLE);
            givenProfile(USER_ROLE);

            userService.updateUserById(MEMBER_ID, details(null, null, USER_ROLE));

            assertThat(member.getUsername()).isNull();
            assertThat(member.getEmail()).isNull();
            verify(sessionRevocationService).revokeAllSessions(member, MEMBER);
        }

        @Test
        void renameByUsernameRevokesSessions() {
            User member = givenMemberByUsername(USER_ROLE);
            givenProfile(USER_ROLE);

            userService.updateUserByUsername(details("renamed", MEMBER_EMAIL, USER_ROLE), MEMBER);

            verify(sessionRevocationService).revokeAllSessions(member, MEMBER);
        }

        @Test
        void takenUsernameIsAConflict() {
            givenMemberById(USER_ROLE);
            when(userRepository.existsByUsername("taken")).thenReturn(true);
            UserDTO request = details("taken", MEMBER_EMAIL, USER_ROLE);

            assertThatThrownBy(() -> userService.updateUserById(MEMBER_ID, request))
                    .isInstanceOf(ResponseStatusException.class)
                    .hasFieldOrPropertyWithValue("statusCode", HttpStatus.CONFLICT);
            verify(userRepository, never()).save(any());
        }

        @Test
        void takenEmailIsAConflict() {
            givenMemberById(USER_ROLE);
            when(userRepository.existsByEmail("taken@example.com")).thenReturn(true);
            UserDTO request = details(MEMBER, "taken@example.com", USER_ROLE);

            assertThatThrownBy(() -> userService.updateUserById(MEMBER_ID, request))
                    .isInstanceOf(ResponseStatusException.class)
                    .hasFieldOrPropertyWithValue("statusCode", HttpStatus.CONFLICT);
            verify(userRepository, never()).save(any());
        }

        @Test
        void missingUserByIdIsNotFound() {
            when(userRepository.findById(MEMBER_ID)).thenReturn(Optional.empty());
            UserDTO request = details(MEMBER, MEMBER_EMAIL, USER_ROLE);

            assertThatThrownBy(() -> userService.updateUserById(MEMBER_ID, request))
                    .isInstanceOf(ResponseStatusException.class)
                    .hasFieldOrPropertyWithValue("statusCode", HttpStatus.NOT_FOUND);
        }

        @Test
        void missingUserByUsernameIsNotFound() {
            when(userRepository.findByUsername(MEMBER)).thenReturn(Optional.empty());
            UserDTO request = details(MEMBER, MEMBER_EMAIL, USER_ROLE);

            assertThatThrownBy(() -> userService.updateUserByUsername(request, MEMBER))
                    .isInstanceOf(ResponseStatusException.class)
                    .hasFieldOrPropertyWithValue("statusCode", HttpStatus.NOT_FOUND);
        }
    }

    @Nested
    class DeleteUser {

        @Test
        void deleteByIdAnonymizesRevokesAndSaves() {
            User member = givenMemberById(USER_ROLE);
            member.setPhone("600000000");
            member.setAddress("Calle Mayor 1");

            userService.deleteUserById(MEMBER_ID);

            assertAnonymized(member);
            InOrder order = inOrder(sessionRevocationService, userRepository);
            order.verify(sessionRevocationService).revokeAllSessions(member, MEMBER);
            order.verify(userRepository).save(member);
        }

        @Test
        void deleteByUsernameAnonymizesRevokesAndSaves() {
            User member = givenMemberByUsername(USER_ROLE);

            userService.deleteUserByUsername(MEMBER);

            assertAnonymized(member);
            verify(sessionRevocationService).revokeAllSessions(member, MEMBER);
            verify(userRepository).save(member);
        }

        @Test
        void adminCanBeDeletedWhileAnotherAdminRemains() {
            User admin = givenMemberById(ADMIN_ROLE);
            when(userRepository.findAllByProfileType(ADMIN_ROLE)).thenReturn(List.of(admin, new User()));

            userService.deleteUserById(MEMBER_ID);

            verify(sessionRevocationService).revokeAllSessions(admin, MEMBER);
        }

        @Test
        void lastAdminIsNeverDeletedNorRevoked() {
            User admin = givenMemberById(ADMIN_ROLE);
            when(userRepository.findAllByProfileType(ADMIN_ROLE)).thenReturn(List.of(admin));

            assertThatThrownBy(() -> userService.deleteUserById(MEMBER_ID))
                    .isInstanceOf(ResponseStatusException.class)
                    .hasFieldOrPropertyWithValue("statusCode", HttpStatus.BAD_REQUEST);
            assertThat(admin.getDeletedAt()).isNull();
            verifyNoInteractions(sessionRevocationService);
            verify(userRepository, never()).save(any());
        }

        @Test
        void missingUserByIdIsNotFound() {
            when(userRepository.findById(MEMBER_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> userService.deleteUserById(MEMBER_ID))
                    .isInstanceOf(ResponseStatusException.class)
                    .hasFieldOrPropertyWithValue("statusCode", HttpStatus.NOT_FOUND);
        }

        @Test
        void missingUserByUsernameIsNotFound() {
            when(userRepository.findByUsername(MEMBER)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> userService.deleteUserByUsername(MEMBER))
                    .isInstanceOf(ResponseStatusException.class)
                    .hasFieldOrPropertyWithValue("statusCode", HttpStatus.NOT_FOUND);
        }

        private static void assertAnonymized(User user) {
            assertThat(user.getUsername()).isEqualTo("deleted_" + MEMBER_ID);
            assertThat(user.getEmail()).isEqualTo("deleted_" + MEMBER_ID + "@example.com");
            assertThat(user.getPhone()).isNull();
            assertThat(user.getAddress()).isNull();
            assertThat(user.getDeletedAt()).isNotNull();
        }
    }

    @Nested
    class Queries {

        @Test
        void getUserLoadsTheOrderHistory() {
            User member = givenMemberById(USER_ROLE);
            member.setOrderList(new ArrayList<>());

            assertThat(userService.getUser(MEMBER_ID)).isSameAs(member);
        }

        @Test
        void getUserByIdMapsTheUser() {
            User member = givenMemberById(USER_ROLE);
            UserDTO mapped = details(MEMBER, MEMBER_EMAIL, USER_ROLE);
            when(userMapper.userToUserDTO(member)).thenReturn(mapped);

            assertThat(userService.getUserById(MEMBER_ID)).isSameAs(mapped);
        }

        @Test
        void getUserByUsernameReportsMissingUsersAsConflict() {
            when(userRepository.findByUsername(MEMBER)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> userService.getUserByUsername(MEMBER))
                    .isInstanceOf(ResponseStatusException.class)
                    .hasFieldOrPropertyWithValue("statusCode", HttpStatus.CONFLICT);
        }

        @ParameterizedTest
        @CsvSource({"username,desc,DESC", "email,asc,ASC", "email,,ASC"})
        void getAllUsersSortsInTheRequestedDirection(String sort, String dir, Sort.Direction expected) {
            Pageable pageable = requestUsersPage(sort, dir);

            assertThat(pageable.getSort().getOrderFor(sort)).extracting(Sort.Order::getDirection).isEqualTo(expected);
        }

        @Test
        void getAllUsersIsUnsortedByDefault() {
            assertThat(requestUsersPage(null, null).getSort().isUnsorted()).isTrue();
        }

        @Test
        void getProfilesListsEveryProfile() {
            List<Profile> profiles = List.of(profile(USER_ROLE), profile(ADMIN_ROLE));
            when(profileRepository.findAll()).thenReturn(profiles);

            assertThat(userService.getProfiles()).isSameAs(profiles);
        }

        @SuppressWarnings("unchecked")
        private Pageable requestUsersPage(String sort, String dir) {
            ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
            when(userRepository.findAll(any(Specification.class), pageable.capture())).thenReturn(Page.empty());

            userService.getAllUsers(0, null, sort, dir);

            return pageable.getValue();
        }
    }

    private User givenMemberById(String role) {
        User member = member(role);
        when(userRepository.findById(MEMBER_ID)).thenReturn(Optional.of(member));
        return member;
    }

    private User givenMemberByUsername(String role) {
        User member = member(role);
        when(userRepository.findByUsername(MEMBER)).thenReturn(Optional.of(member));
        return member;
    }

    private void givenProfile(String role) {
        when(profileRepository.findByType(role)).thenReturn(profile(role));
    }

    private static User member(String role) {
        User user = new User();
        user.setId(MEMBER_ID);
        user.setUsername(MEMBER);
        user.setEmail(MEMBER_EMAIL);
        user.setProfile(profile(role));
        return user;
    }

    private static UserDTO details(String username, String email, String type) {
        UserDTO details = new UserDTO();
        details.setUsername(username);
        details.setEmail(email);
        details.setType(type);
        return details;
    }

    private static Profile profile(String type) {
        Profile profile = new Profile();
        profile.setType(type);
        return profile;
    }
}
