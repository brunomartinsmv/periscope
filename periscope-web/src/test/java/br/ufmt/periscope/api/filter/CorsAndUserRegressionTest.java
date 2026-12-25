package br.ufmt.periscope.api.filter;

import br.ufmt.periscope.api.dto.UserDTO;
import br.ufmt.periscope.api.dto.UserRequest;
import br.ufmt.periscope.api.resource.UserResource;
import br.ufmt.periscope.api.security.TokenRevocationStore;
import br.ufmt.periscope.model.User;
import br.ufmt.periscope.model.UserLevel;
import dev.morphia.Datastore;
import dev.morphia.query.Query;
import dev.morphia.query.filters.Filter;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;
import java.lang.reflect.Field;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CorsAndUserRegressionTest {

    @Test
    void wildcardCorsDoesNotReflectOriginOrEmitAllowCredentials() throws Exception {
        CorsFilter filter = new CorsFilter("*");
        ContainerRequestContext req = mock(ContainerRequestContext.class);
        ContainerResponseContext res = mock(ContainerResponseContext.class);
        MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();
        when(req.getHeaderString("Origin")).thenReturn("https://evil.example");
        when(res.getHeaders()).thenReturn(headers);

        filter.filter(req, res);

        assertThat(headers.getFirst("Access-Control-Allow-Origin")).isEqualTo("*");
        assertThat(headers.getFirst("Access-Control-Allow-Credentials")).isNull();
    }

    @Test
    void explicitOriginCorsEmitsOriginAndCredentials() throws Exception {
        CorsFilter filter = new CorsFilter("https://app.example,http://localhost:5173");
        ContainerRequestContext req = mock(ContainerRequestContext.class);
        ContainerResponseContext res = mock(ContainerResponseContext.class);
        MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();
        when(req.getHeaderString("Origin")).thenReturn("https://app.example");
        when(res.getHeaders()).thenReturn(headers);

        filter.filter(req, res);

        assertThat(headers.getFirst("Access-Control-Allow-Origin")).isEqualTo("https://app.example");
        assertThat(headers.getFirst("Access-Control-Allow-Credentials")).isEqualTo("true");
    }

    @Test
    @SuppressWarnings("unchecked")
    void adminPasswordResetIncrementsTokenVersionAndRevokesPriorTokens() throws Exception {
        Datastore ds = mock(Datastore.class);
        TokenRevocationStore revocationStore = mock(TokenRevocationStore.class);
        UserResource userResource = new UserResource();
        inject(userResource, "ds", ds);
        inject(userResource, "revocationStore", revocationStore);

        ObjectId uid = new ObjectId();
        User existing = new User();
        existing.setId(uid);
        existing.setUsername("bob");
        existing.setUserLevel(UserLevel.USER);
        existing.setTokenVersion(2L);

        Query<User> query = mock(Query.class);
        when(ds.find(User.class)).thenReturn(query);
        when(query.filter(any(Filter[].class))).thenReturn(query);
        when(query.first()).thenReturn(existing);

        UserDTO updated = userResource.update(
                uid.toString(),
                new UserRequest("bob", "newStrongPass9", "Bob", "Smith", "bob@example.com", "USER"));

        assertThat(updated.username()).isEqualTo("bob");
        assertThat(existing.getTokenVersion()).isEqualTo(3L);
        verify(ds).save(existing);
        verify(revocationStore).revokeAllForUserBeforeVersion("bob", 3L);
    }

    private static void inject(Object target, String fieldName, Object value) throws Exception {
        Field f = target.getClass().getDeclaredField(fieldName);
        f.setAccessible(true);
        f.set(target, value);
    }
}
