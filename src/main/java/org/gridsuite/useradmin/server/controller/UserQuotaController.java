/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.useradmin.server.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.gridsuite.useradmin.server.UserAdminApi;
import org.gridsuite.useradmin.server.dto.*;
import org.gridsuite.useradmin.server.service.AdminRightService;
import org.gridsuite.useradmin.server.service.UserQuotaService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

/**
 * @author Ghiles Abdellah {@literal <ghiles.abdellah at rte-france.com>}
 */
@RestController
@RequestMapping(value = "/" + UserAdminApi.API_VERSION)
@Tag(name = "UserQuotaController")
@ApiResponse(responseCode = "403", description = "The current user does not have right to ask these data")
public class UserQuotaController {
    private final UserQuotaService userQuotaService;
    private final AdminRightService adminRightService;

    public UserQuotaController(UserQuotaService userQuotaService, AdminRightService adminRightService) {
        this.userQuotaService = userQuotaService;
        this.adminRightService = adminRightService;
    }

    @GetMapping(value = "/users/{sub}/quota/state")
    @Operation(summary = "Get the user's current quota state : usage and max")
    @ApiResponse(responseCode = "200", description = "The user current quota state")
    @PreAuthorize("true")
    public ResponseEntity<Map<QuotaType, QuotaState>> getUserCurrentQuotaState(@PathVariable("sub") String sub,
                                                                               @RequestHeader("userId") String userId) {
        adminRightService.assertIsSelfOrAdmin(sub, userId);
        Map<QuotaType, QuotaState> userCurrentQuotaStat = userQuotaService.getUserCurrentQuotaState(sub);
        return ResponseEntity.ok().body(userCurrentQuotaStat);
    }

    @PostMapping(value = "/users/{sub}/quota/reset")
    @Operation(summary = "Reset the user's current quota usage", description = "Access restricted to users of type: `admin`")
    @ApiResponse(responseCode = "200", description = "The user current quota usage has been reseted")
    @PreAuthorize("true")
    public ResponseEntity<Void> resetUserCurrentQuotaUsage(@PathVariable("sub") String sub) {
        userQuotaService.resetUserCurrentQuotaUsage(sub);
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/users/{sub}/quota/{operation}/consume")
    @Operation(summary = "Atomically check the user's quota availability for an operation type and consume one unit of it")
    @ApiResponse(responseCode = "200", description = "The quota has been consumed, body contains the generated quotaId")
    @ApiResponse(responseCode = "400", description = "The user's quota for this operation type is already exhausted")
    @PreAuthorize("true")
    public ResponseEntity<UUID> consumeUserOperation(@PathVariable("sub") String sub,
                                                     @PathVariable("operation") QuotaType operation,
                                                     @RequestHeader("userId") String userId) {
        adminRightService.assertIsSelfOrAdmin(sub, userId);
        UUID quotaId = userQuotaService.consumeUserOperation(sub, operation);
        return ResponseEntity.ok().body(quotaId);
    }

    @PostMapping(value = "/users/{sub}/quota/{quotaId}/release")
    @Operation(summary = "Release a previously consumed quota unit")
    @ApiResponse(responseCode = "200", description = "The quota has been released")
    @PreAuthorize("true")
    public ResponseEntity<Void> releaseUserOperation(@PathVariable("sub") String sub,
                                                      @PathVariable("quotaId") UUID quotaId,
                                                      @RequestHeader("userId") String userId) {
        adminRightService.assertIsSelfOrAdmin(sub, userId);
        userQuotaService.releaseUserOperation(sub, quotaId);
        return ResponseEntity.ok().build();
    }
}
