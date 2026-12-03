package com.iyg16260.farmasterrae.config;

import com.iyg16260.farmasterrae.repository.OrderRepository;
import com.iyg16260.farmasterrae.repository.ProductRepository;
import com.iyg16260.farmasterrae.repository.ReviewRepository;
import com.iyg16260.farmasterrae.repository.UserRepository;
import com.iyg16260.farmasterrae.support.TestCredentials;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Local Docker demo path (prodminio): the {@code dev} context applies the demo dataset, and the
 * admin bootstrap is skipped because the demo already contains ADMIN accounts.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:liquibasedevseed;MODE=MySQL;DATABASE_TO_UPPER=false;DB_CLOSE_ON_EXIT=FALSE",
        "spring.sql.init.mode=never",
        "spring.liquibase.enabled=true",
        "spring.liquibase.change-log=classpath:/db/changelog/data-only-changelog.yaml",
        "spring.liquibase.contexts=dev",
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.liquibase.LiquibaseAutoConfiguration"
})
class LiquibaseDevSeedTest {

    private static final String BOOTSTRAP_USERNAME = "bootstrap_admin";
    private static final String BOOTSTRAP_INPUT = TestCredentials.validCredential();

    private final UserRepository userRepository;
    private final ProductRepository productRepository;
    private final OrderRepository orderRepository;
    private final ReviewRepository reviewRepository;
    private final AdminBootstrapRunner adminBootstrapRunner;

    @Autowired
    LiquibaseDevSeedTest(UserRepository userRepository,
                         ProductRepository productRepository,
                         OrderRepository orderRepository,
                         ReviewRepository reviewRepository,
                         AdminBootstrapRunner adminBootstrapRunner) {
        this.userRepository = userRepository;
        this.productRepository = productRepository;
        this.orderRepository = orderRepository;
        this.reviewRepository = reviewRepository;
        this.adminBootstrapRunner = adminBootstrapRunner;
    }

    @DynamicPropertySource
    static void adminBootstrapSettings(DynamicPropertyRegistry registry) {
        registry.add("app.admin-bootstrap.username", () -> BOOTSTRAP_USERNAME);
        registry.add("app.admin-bootstrap.email", () -> "bootstrap.admin@example.com");
        registry.add("app.admin-bootstrap.password", () -> BOOTSTRAP_INPUT);
    }

    @Test
    void seedsTheDemoDataset() {
        assertThat(userRepository.findByUsername("admin_juan"))
                .hasValueSatisfying(user -> assertThat(user.getProfile().getType()).isEqualTo("ADMIN"));
        assertThat(userRepository.count()).isEqualTo(15);
        assertThat(productRepository.count()).isPositive();
        assertThat(orderRepository.count()).isPositive();
        assertThat(reviewRepository.count()).isPositive();
    }

    @Test
    void skipsTheAdminBootstrapWhenAnAdminAlreadyExists() {
        assertThat(adminBootstrapRunner.bootstrapAdmin()).isFalse();
        assertThat(userRepository.findByUsername(BOOTSTRAP_USERNAME)).isEmpty();
    }
}
