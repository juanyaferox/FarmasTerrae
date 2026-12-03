package com.iyg16260.farmasterrae.config;

import com.iyg16260.farmasterrae.model.Profile;
import com.iyg16260.farmasterrae.model.User;
import com.iyg16260.farmasterrae.repository.OrderRepository;
import com.iyg16260.farmasterrae.repository.ProductRepository;
import com.iyg16260.farmasterrae.repository.ProfileRepository;
import com.iyg16260.farmasterrae.repository.ReviewRepository;
import com.iyg16260.farmasterrae.repository.UserRepository;
import com.iyg16260.farmasterrae.support.TestCredentials;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Production seeding path: Hibernate creates the schema, LiquibaseRunnerConfig applies the changelog
 * with the {@code prod} context, then AdminBootstrapRunner creates the configured admin.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:liquibaseprodseed;MODE=MySQL;DATABASE_TO_UPPER=false;DB_CLOSE_ON_EXIT=FALSE",
        "spring.sql.init.mode=never",
        "spring.liquibase.enabled=true",
        "spring.liquibase.change-log=classpath:/db/changelog/data-only-changelog.yaml",
        "spring.liquibase.contexts=prod",
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.liquibase.LiquibaseAutoConfiguration"
})
class LiquibaseProdSeedTest {

    private static final String BOOTSTRAP_USERNAME = "bootstrap_admin";
    private static final String BOOTSTRAP_EMAIL = "bootstrap.admin@example.com";
    private static final String BOOTSTRAP_INPUT = TestCredentials.validCredential();

    private final UserRepository userRepository;
    private final ProfileRepository profileRepository;
    private final ProductRepository productRepository;
    private final OrderRepository orderRepository;
    private final ReviewRepository reviewRepository;
    private final PasswordEncoder passwordEncoder;

    @Autowired
    LiquibaseProdSeedTest(UserRepository userRepository,
                          ProfileRepository profileRepository,
                          ProductRepository productRepository,
                          OrderRepository orderRepository,
                          ReviewRepository reviewRepository,
                          PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.profileRepository = profileRepository;
        this.productRepository = productRepository;
        this.orderRepository = orderRepository;
        this.reviewRepository = reviewRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @DynamicPropertySource
    static void adminBootstrapSettings(DynamicPropertyRegistry registry) {
        registry.add("app.admin-bootstrap.username", () -> "Bootstrap_Admin");
        registry.add("app.admin-bootstrap.email", () -> BOOTSTRAP_EMAIL);
        registry.add("app.admin-bootstrap.password", () -> BOOTSTRAP_INPUT);
    }

    @Test
    void seedsOnlyTheProfilesAndNoDemoData() {
        assertThat(profileRepository.findAll()).extracting(Profile::getType).containsExactlyInAnyOrder("ADMIN", "USER");
        assertThat(productRepository.count()).isZero();
        assertThat(orderRepository.count()).isZero();
        assertThat(reviewRepository.count()).isZero();
        assertThat(userRepository.findByUsername("admin_juan")).isEmpty();
        assertThat(userRepository.findByUsername("admin_maria")).isEmpty();
    }

    @Test
    void bootstrapsTheConfiguredAdminWithAnEncodedPassword() {
        assertThat(userRepository.findAll()).singleElement().satisfies(admin -> {
            assertThat(admin.getUsername()).isEqualTo(BOOTSTRAP_USERNAME);
            assertThat(admin.getEmail()).isEqualTo(BOOTSTRAP_EMAIL);
            assertThat(admin.getProfile().getType()).isEqualTo("ADMIN");
            assertThat(admin.getPassword()).isNotEqualTo(BOOTSTRAP_INPUT);
            assertThat(passwordEncoder.matches(BOOTSTRAP_INPUT, admin.getPassword())).isTrue();
        });
        assertThat(userRepository.findAllByProfileType("ADMIN")).extracting(User::getUsername)
                .containsExactly(BOOTSTRAP_USERNAME);
    }
}
