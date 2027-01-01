package so.molfr.somlits.test;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.time.Clock;
import java.util.Map;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.annotation.Order;
import so.molfr.somlits.platform.StaffIssuer;

/** For hand testing any one service: fake staff sign-in, Swagger UI and ready-made tokens. */
@TestConfiguration(proxyBeanMethods = false)
public class DevConfig {
    @Bean
    StaffIssuer devStaff(Clock clock) {
        return DevStaff.issuer(clock);
    }

    @Bean
    OpenAPI openApi() {
        return new OpenAPI()
                .components(new Components().addSecuritySchemes("token",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer")))
                .addSecurityItem(new SecurityRequirement().addList("token"));
    }

    /** /internal calls are refused without the shared key, so Swagger shows it, filled with the dev value. */
    @Bean
    public OpenApiCustomizer internalKeyField(@Value("${somlits.internal-key}") String key) {
        return api -> {
            for (Map.Entry<String, PathItem> path : api.getPaths().entrySet()) {
                if (!path.getKey().startsWith("/internal/")) continue;
                for (Operation operation : path.getValue().readOperations()) {
                    operation.addParametersItem(new HeaderParameter().name("X-Internal-Key").required(true)
                            .schema(new StringSchema()._default(key)));
                }
            }
        };
    }

    @Bean
    @Order(100) // after a service's own sample data
    ApplicationRunner banner(Clock clock, @Value("${server.port}") int port,
                             @Value("${spring.application.name}") String name) {
        return args -> System.out.println("""

                ================ %s ready ================
                Swagger UI:  http://localhost:%d/swagger-ui.html  (click Authorize, paste a token)

                ADMIN token (R21):
                %s

                AUDITOR token (R22):
                %s
                ==========================================================
                """.formatted(name, port, DevStaff.token(DevUsers.ADMIN.subject(), clock.instant(), true),
                DevStaff.token(DevUsers.AUDITOR.subject(), clock.instant(), true)));
    }
}
