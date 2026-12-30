/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.useradmin.server.utils.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Generic authorization test for endpoints owned by a user, i.e. whose path contains an owner variable
 * (by default {@code {sub}}), and that identify the caller through a header (by default {@code userId}).
 * <p>
 * A subclass (a {@code @SpringBootTest} with {@code @AutoConfigureMockMvc}) declares:
 * <ul>
 *     <li>{@link #endpointCases()}: every owner endpoint with the expected access for the owner and for an admin;</li>
 *     <li>{@link #exemptEndpoints()}: reviewed owner endpoints that do not identify the caller;</li>
 *     <li>{@link #asAdmin(MockHttpServletRequestBuilder)}: how an admin request is built on this server.</li>
 * </ul>
 * Every case is called by another non-admin user and must return 403, and every discovered owner endpoint must
 * be either a case or exempt: adding an endpoint without an authorization case fails the test.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public abstract class AbstractPerUserEndpointAuthorizationTest {

    protected static final String OWNER = "ownerUser";
    protected static final String ATTACKER = "attackerUser";
    protected static final String ADMIN = "adminUser";

    /**
     * @param path         full path template, the owner variable must be the first URI variable
     * @param extraUriVars values of the URI variables following the owner
     */
    public record EndpointCase(HttpMethod method, String path, boolean ownerAllowed, boolean adminAllowed, Object... extraUriVars) {
        public String key() {
            return method.name() + " " + path;
        }

        MockHttpServletRequestBuilder build() {
            Object[] vars = Stream.concat(Stream.of(OWNER), Stream.of(extraUriVars)).toArray();
            return request(method, path, vars);
        }

        @Override
        public String toString() {
            return key();
        }
    }

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping handlerMapping;

    protected abstract List<EndpointCase> endpointCases();

    /** Keys ({@code "METHOD /full/path/{sub}"}) of reviewed owner endpoints not covered by this test. */
    protected abstract Set<String> exemptEndpoints();

    /** Adds this server's admin credentials (e.g. a roles header) to a request already identifying {@link #ADMIN}. */
    protected abstract MockHttpServletRequestBuilder asAdmin(MockHttpServletRequestBuilder request);

    protected String ownerPathVariable() {
        return "sub";
    }

    protected String callerHeader() {
        return "userId";
    }

    Stream<EndpointCase> cases() {
        return endpointCases().stream();
    }

    Stream<EndpointCase> ownerAllowedCases() {
        return cases().filter(EndpointCase::ownerAllowed);
    }

    Stream<EndpointCase> adminAllowedCases() {
        return cases().filter(EndpointCase::adminAllowed);
    }

    Stream<EndpointCase> adminForbiddenCases() {
        return cases().filter(c -> !c.adminAllowed());
    }

    @ParameterizedTest
    @MethodSource("cases")
    void forbiddenForAnotherNonAdminUser(EndpointCase endpoint) throws Exception {
        mockMvc.perform(endpoint.build().header(callerHeader(), ATTACKER))
                .andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @MethodSource("cases")
    void badRequestWithoutCallerIdentity(EndpointCase endpoint) throws Exception {
        mockMvc.perform(endpoint.build())
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @MethodSource("ownerAllowedCases")
    void allowedForOwner(EndpointCase endpoint) throws Exception {
        mockMvc.perform(endpoint.build().header(callerHeader(), OWNER))
                .andExpect(status().is2xxSuccessful());
    }

    @ParameterizedTest
    @MethodSource("adminAllowedCases")
    void allowedForAdmin(EndpointCase endpoint) throws Exception {
        mockMvc.perform(asAdmin(endpoint.build().header(callerHeader(), ADMIN)))
                .andExpect(status().is2xxSuccessful());
    }

    @ParameterizedTest
    @MethodSource("adminForbiddenCases")
    void forbiddenForAdminOnAnotherUser(EndpointCase endpoint) throws Exception {
        mockMvc.perform(asAdmin(endpoint.build().header(callerHeader(), ADMIN)))
                .andExpect(status().isForbidden());
    }

    @Test
    void everyOwnerEndpointIsCoveredByAuthorizationCases() {
        String ownerVariable = "{" + ownerPathVariable() + "}";
        Set<String> discovered = new TreeSet<>();
        for (RequestMappingInfo info : handlerMapping.getHandlerMethods().keySet()) {
            Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
            info.getPatternValues().stream()
                    .filter(pattern -> pattern.contains(ownerVariable))
                    .forEach(pattern -> {
                        if (methods.isEmpty()) {
                            discovered.add("ANY " + pattern);
                        } else {
                            methods.forEach(m -> discovered.add(m.name() + " " + pattern));
                        }
                    });
        }
        discovered.removeAll(exemptEndpoints());

        Set<String> covered = cases().map(EndpointCase::key).collect(Collectors.toCollection(TreeSet::new));
        assertEquals(covered, discovered,
                "Every non-exempt " + ownerVariable + " endpoint needs an authorization case, and every case must match a real endpoint");
    }
}
