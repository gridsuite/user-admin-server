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
import org.springframework.core.MethodParameter;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.gridsuite.useradmin.server.Utils.ROLES_HEADER;
import static org.gridsuite.useradmin.server.utils.TestConstants.API_BASE_PATH;
import static org.gridsuite.useradmin.server.utils.TestConstants.USER_ADMIN_ROLE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Per-user endpoints {@code /users/{sub}/...} may only be used by the user {@code sub} itself or by an admin.
 */
@AutoConfigureMockMvc
@SpringBootTest
@Import(AllowAllAuthTestConfiguration.class)
class UserSelfServiceAuthorizationTest {

    private static final String VICTIM = "victimUser";
    private static final String ATTACKER = "attackerUser";
    private static final String ADMIN = "adminUser";

    /**
     * {@code /users/{sub}/...} endpoints that do not take the caller {@code userId} header because they are
     * restricted to admins in the service layer (or called by the gateway before the user is identified).
     * Any new {@code {sub}} endpoint must either check the caller or be explicitly reviewed and added here.
     */
    private static final Set<String> REVIEWED_ENDPOINTS_WITHOUT_CALLER_CHECK = Set.of(
            "getUser", "createUser", "deleteUser", "updateUser",
            "recordConnectionAttempt", "resetUserCurrentQuotaUsage"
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

    private static Stream<Supplier<MockHttpServletRequestBuilder>> perUserEndpoints() {
        return Stream.concat(adminReadableEndpoints(), selfOnlyEndpoints());
    }

    /** Quota writes: only the user itself, an admin must not consume or release another user's quota. */
    private static Stream<Supplier<MockHttpServletRequestBuilder>> selfOnlyEndpoints() {
        return Stream.of(
                () -> post(API_BASE_PATH + "/users/{sub}/quota/{operation}/consume", VICTIM, "LOAD_FLOW"),
                () -> post(API_BASE_PATH + "/users/{sub}/quota/{quotaId}/release", VICTIM, UUID.randomUUID())
        );
    }

    private static Stream<Supplier<MockHttpServletRequestBuilder>> adminReadableEndpoints() {
        return Stream.of(
                () -> get(API_BASE_PATH + "/users/{sub}/quota/state", VICTIM),
                () -> get(API_BASE_PATH + "/users/{sub}/detail", VICTIM),
                () -> get(API_BASE_PATH + "/users/{sub}/profile", VICTIM),
                () -> get(API_BASE_PATH + "/users/{sub}/groups", VICTIM)
        );
    }

    @ParameterizedTest
    @MethodSource("perUserEndpoints")
    void forbiddenForAnotherNonAdminUser(Supplier<MockHttpServletRequestBuilder> request) throws Exception {
        mockMvc.perform(request.get().header("userId", ATTACKER))
                .andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @MethodSource("perUserEndpoints")
    void badRequestWithoutCallerIdentity(Supplier<MockHttpServletRequestBuilder> request) throws Exception {
        mockMvc.perform(request.get())
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @MethodSource("perUserEndpoints")
    void allowedForSelf(Supplier<MockHttpServletRequestBuilder> request) throws Exception {
        mockMvc.perform(request.get().header("userId", VICTIM))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @MethodSource("selfOnlyEndpoints")
    void forbiddenForAdminOnAnotherUser(Supplier<MockHttpServletRequestBuilder> request) throws Exception {
        mockMvc.perform(request.get().header("userId", ADMIN).header(ROLES_HEADER, USER_ADMIN_ROLE))
                .andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @MethodSource("adminReadableEndpoints")
    void allowedForAdmin(Supplier<MockHttpServletRequestBuilder> request) throws Exception {
        mockMvc.perform(request.get().header("userId", ADMIN).header(ROLES_HEADER, USER_ADMIN_ROLE))
                .andExpect(status().isOk());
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

    @Test
    void everyPerUserEndpointRequiresCallerIdentity() {
        List<String> unchecked = new ArrayList<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlerMapping.getHandlerMethods().entrySet()) {
            HandlerMethod handler = entry.getValue();
            boolean isPerUser = entry.getKey().getPatternValues().stream().anyMatch(p -> p.contains("{sub}"));
            if (!isPerUser || REVIEWED_ENDPOINTS_WITHOUT_CALLER_CHECK.contains(handler.getMethod().getName())) {
                continue;
            }
            boolean hasRequiredUserIdHeader = Arrays.stream(handler.getMethodParameters())
                    .map(MethodParameter::getParameterAnnotations)
                    .flatMap(Arrays::stream)
                    .filter(RequestHeader.class::isInstance)
                    .map(RequestHeader.class::cast)
                    .anyMatch(h -> ("userId".equals(h.value()) || "userId".equals(h.name())) && h.required());
            if (!hasRequiredUserIdHeader) {
                unchecked.add(handler.getShortLogMessage());
            }
        }
        assertEquals(List.of(), unchecked, "Per-user endpoints without a required 'userId' caller header");
    }
}
