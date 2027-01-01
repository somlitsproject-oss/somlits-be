package so.molfr.somlits.id;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import org.junit.jupiter.api.Test;
import so.molfr.somlits.test.DevConfig;

class DevSwaggerTest {
    @Test
    void internalCallsOfferTheKeyFieldAndOthersDoNot() {
        var api = new OpenAPI().paths(new Paths()
                .addPathItem("/internal/ids", new PathItem().post(new Operation()))
                .addPathItem("/v1/ids/validate", new PathItem().get(new Operation())));

        new DevConfig().internalKeyField("the-key").customise(api);

        var field = api.getPaths().get("/internal/ids").getPost().getParameters().getFirst();
        assertEquals("X-Internal-Key", field.getName());
        assertEquals("the-key", field.getSchema().getDefault());
        assertNull(api.getPaths().get("/v1/ids/validate").getGet().getParameters());
    }
}
