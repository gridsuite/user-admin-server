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
import org.gridsuite.useradmin.server.utils.security.AbstractPerUserEndpointAuthorizationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.gridsuite.useradmin.server.Utils.ROLES_HEADER;
import static org.gridsuite.useradmin.server.utils.TestConstants.API_BASE_PATH;
import static org.gridsuite.useradmin.server.utils.TestConstants.USER_ADMIN_ROLE;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
@SpringBootTest
@Import(AllowAllAuthTestConfiguration.class)
class UserSelfServiceAuthorizationTest extends AbstractPerUserEndpointAuthorizationTest {

    @Autowired
    private UserInfosRepository userInfosRepository;

    @Autowired
    private UserOperationRepository userOperationRepository;

    @MockitoBean
    private DirectoryService directoryService;

    @Override
    protected List<EndpointCase> endpointCases() {
        return List.of(
                new EndpointCase(HttpMethod.GET, API_BASE_PATH + "/users/{sub}/quota/state", true, true),
                // an admin must not consume or release another user's quota
                new EndpointCase(HttpMethod.POST, API_BASE_PATH + "/users/{sub}/quota/{operation}/consume", true, false, "LOAD_FLOW"),
                new EndpointCase(HttpMethod.POST, API_BASE_PATH + "/users/{sub}/quota/{quotaId}/release", true, false, UUID.randomUUID()),
                new EndpointCase(HttpMethod.GET, API_BASE_PATH + "/users/{sub}/detail", true, true),
                new EndpointCase(HttpMethod.GET, API_BASE_PATH + "/users/{sub}/profile", true, true),
                new EndpointCase(HttpMethod.GET, API_BASE_PATH + "/users/{sub}/groups", true, true),
                // only answers 200 for an admin checking himself, the owner is not admin
                new EndpointCase(HttpMethod.HEAD, API_BASE_PATH + "/users/{sub}/isAdmin", false, false)
        );
    }

    /** Admin-only in the service layer, or called by the gateway before the user is identified. */
    @Override
    protected Set<String> exemptEndpoints() {
        return Set.of(
                "GET " + API_BASE_PATH + "/users/{sub}",
                "POST " + API_BASE_PATH + "/users/{sub}",
                "PUT " + API_BASE_PATH + "/users/{sub}",
                "DELETE " + API_BASE_PATH + "/users/{sub}",
                "POST " + API_BASE_PATH + "/users/{sub}/quota/reset",
                "HEAD " + API_BASE_PATH + "/users/{sub}/record-connection"
        );
    }

    @Override
    protected MockHttpServletRequestBuilder asAdmin(MockHttpServletRequestBuilder request) {
        return request.header(ROLES_HEADER, USER_ADMIN_ROLE);
    }

    @BeforeEach
    void setUp() {
        userInfosRepository.save(new UserInfosEntity(UUID.randomUUID(), OWNER, null, null));
        when(directoryService.getCasesCount(anyString())).thenReturn(0);
    }

    @AfterEach
    void cleanDB() {
        userOperationRepository.deleteAll();
        userInfosRepository.deleteAll();
    }

    @Test
    void anotherUserCannotExhaustOwnerQuota() throws Exception {
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(post(API_BASE_PATH + "/users/{sub}/quota/{operation}/consume", OWNER, "LOAD_FLOW")
                            .header("userId", ATTACKER))
                    .andExpect(status().isForbidden());
        }
        assertTrue(userOperationRepository.findBySub(OWNER).isEmpty());
    }
}
