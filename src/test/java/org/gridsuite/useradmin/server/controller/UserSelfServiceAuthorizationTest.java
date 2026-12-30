/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.useradmin.server.controller;

import com.powsybl.ws.commons.security.AllowAllAuthTestConfiguration;
import org.gridsuite.useradmin.server.entity.UserInfosEntity;
import org.gridsuite.useradmin.server.repository.UserInfosRepository;
import org.gridsuite.useradmin.server.repository.UserOperationRepository;
import org.gridsuite.useradmin.server.service.DirectoryService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.gridsuite.useradmin.server.Utils.ROLES_HEADER;
import static org.gridsuite.useradmin.server.utils.TestConstants.API_BASE_PATH;
import static org.gridsuite.useradmin.server.utils.TestConstants.USER_ADMIN_ROLE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Per-user endpoints {@code /users/{sub}/...} may only be used by the user {@code sub} itself (or an admin when allowed).
 * Every discovered {@code {sub}} mapping must either be exercised by {@link #CASES} or be explicitly exempted.
 */
@AutoConfigureMockMvc
@SpringBootTest
@Import(AllowAllAuthTestConfiguration.class)
class UserSelfServiceAuthorizationTest {

    private static final String VICTIM = "victimUser";
    private static final String ATTACKER = "attackerUser";
    private static final String ADMIN = "adminUser";

    record EndpointCase(HttpMethod method, String path, boolean selfAllowed, boolean adminAllowed, Object... extraUriVars) {
        String key() {
            return method.name() + " " + API_BASE_PATH + path;
        }

        MockHttpServletRequestBuilder build() {
            Object[] vars = Stream.concat(Stream.of(VICTIM), Stream.of(extraUriVars)).toArray();
            return request(method, API_BASE_PATH + path, vars);
        }

        @Override
        public String toString() {
            return key();
        }
    }

    private static final List<EndpointCase> CASES = List.of(
            new EndpointCase(HttpMethod.GET, "/users/{sub}/quota/state", true, true),
            new EndpointCase(HttpMethod.POST, "/users/{sub}/quota/{operation}/consume", true, false, "LOAD_FLOW"),
            new EndpointCase(HttpMethod.POST, "/users/{sub}/quota/{quotaId}/release", true, false, UUID.randomUUID()),
            new EndpointCase(HttpMethod.GET, "/users/{sub}/detail", true, true),
            new EndpointCase(HttpMethod.GET, "/users/{sub}/profile", true, true),
            new EndpointCase(HttpMethod.GET, "/users/{sub}/groups", true, true),
            // only answers 200 for an admin checking himself, the victim is not admin
            new EndpointCase(HttpMethod.HEAD, "/users/{sub}/isAdmin", false, false)
    );

    /**
     * {@code {sub}} mappings not identified by the caller header, reviewed one by one:
     * admin-only in the service layer, or called by the gateway before the user is identified.
     */
    private static final Set<String> EXEMPT = Set.of(
            "GET " + API_BASE_PATH + "/users/{sub}",
            "POST " + API_BASE_PATH + "/users/{sub}",
            "PUT " + API_BASE_PATH + "/users/{sub}",
            "DELETE " + API_BASE_PATH + "/users/{sub}",
            "POST " + API_BASE_PATH + "/users/{sub}/quota/reset",
            "HEAD " + API_BASE_PATH + "/users/{sub}/record-connection"
    );

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping handlerMapping;

    @Autowired
    private UserInfosRepository userInfosRepository;

    @Autowired
    private UserOperationRepository userOperationRepository;

    @MockitoBean
    private DirectoryService directoryService;

    @BeforeEach
    void setUp() {
        userInfosRepository.save(new UserInfosEntity(UUID.randomUUID(), VICTIM, null, null));
        when(directoryService.getCasesCount(anyString())).thenReturn(0);
    }

    @AfterEach
    void cleanDB() {
        userOperationRepository.deleteAll();
        userInfosRepository.deleteAll();
    }

    static Stream<EndpointCase> cases() {
        return CASES.stream();
    }

    static Stream<EndpointCase> selfAllowedCases() {
        return CASES.stream().filter(EndpointCase::selfAllowed);
    }

    static Stream<EndpointCase> adminAllowedCases() {
        return CASES.stream().filter(EndpointCase::adminAllowed);
    }

    static Stream<EndpointCase> adminForbiddenCases() {
        return CASES.stream().filter(c -> !c.adminAllowed());
    }

    @ParameterizedTest
    @MethodSource("cases")
    void forbiddenForAnotherNonAdminUser(EndpointCase endpoint) throws Exception {
        mockMvc.perform(endpoint.build().header("userId", ATTACKER))
                .andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @MethodSource("cases")
    void badRequestWithoutCallerIdentity(EndpointCase endpoint) throws Exception {
        mockMvc.perform(endpoint.build())
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @MethodSource("selfAllowedCases")
    void allowedForSelf(EndpointCase endpoint) throws Exception {
        mockMvc.perform(endpoint.build().header("userId", VICTIM))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @MethodSource("adminAllowedCases")
    void allowedForAdmin(EndpointCase endpoint) throws Exception {
        mockMvc.perform(endpoint.build().header("userId", ADMIN).header(ROLES_HEADER, USER_ADMIN_ROLE))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @MethodSource("adminForbiddenCases")
    void forbiddenForAdminOnAnotherUser(EndpointCase endpoint) throws Exception {
        mockMvc.perform(endpoint.build().header("userId", ADMIN).header(ROLES_HEADER, USER_ADMIN_ROLE))
                .andExpect(status().isForbidden());
    }

    @Test
    void anotherUserCannotExhaustVictimQuota() throws Exception {
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(post(API_BASE_PATH + "/users/{sub}/quota/{operation}/consume", VICTIM, "LOAD_FLOW")
                            .header("userId", ATTACKER))
                    .andExpect(status().isForbidden());
        }
        assertTrue(userOperationRepository.findBySub(VICTIM).isEmpty());
    }

    /**
     * Adding a {@code {sub}} endpoint without a behavioral case (attacker gets 403) or a reviewed exemption fails here.
     */
    @Test
    void everyPerUserEndpointIsCoveredByAuthorizationCases() {
        Set<String> discovered = new TreeSet<>();
        for (RequestMappingInfo info : handlerMapping.getHandlerMethods().keySet()) {
            Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
            for (String pattern : info.getPatternValues()) {
                if (!pattern.contains("{sub}")) {
                    continue;
                }
                if (methods.isEmpty()) {
                    discovered.add("ANY " + pattern);
                } else {
                    methods.forEach(m -> discovered.add(m.name() + " " + pattern));
                }
            }
        }
        discovered.removeAll(EXEMPT);

        Set<String> covered = CASES.stream().map(EndpointCase::key).collect(Collectors.toCollection(TreeSet::new));
        assertEquals(covered, discovered,
                "Every non-exempt {sub} endpoint needs an authorization case, and every case must match a real endpoint");
    }
}
