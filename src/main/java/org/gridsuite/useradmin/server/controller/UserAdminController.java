/**
 * Copyright (c) 2022, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.useradmin.server.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotEmpty;
import org.gridsuite.useradmin.server.UserAdminApi;
import org.gridsuite.useradmin.server.dto.UserConnection;
import org.gridsuite.useradmin.server.dto.UserGroup;
import org.gridsuite.useradmin.server.dto.UserInfos;
import org.gridsuite.useradmin.server.dto.UserProfile;
import org.gridsuite.useradmin.server.service.AdminRightService;
import org.gridsuite.useradmin.server.service.UserAdminService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * @author Etienne Homer <etienne.homer at rte-france.com>
 * @implNote /!\ TO DEV: remember to maintain list access restricted in operations' description
 */
@RestController
@RequestMapping(value = "/" + UserAdminApi.API_VERSION)
@Tag(name = "UserAdminController", description = "User admin server")
@ApiResponse(responseCode = "403", description = "The current user does not have right to ask these data")
public class UserAdminController {
    private final UserAdminService service;
    private final AdminRightService adminRightService;

    public UserAdminController(UserAdminService userService, AdminRightService adminRightService) {
        this.service = userService;
        this.adminRightService = adminRightService;
    }

    @GetMapping(value = "/users", produces = {MediaType.APPLICATION_JSON_VALUE})
    @Operation(summary = "get the users", description = "Access restricted to users of type: `admin`")
    @ApiResponse(responseCode = "200", description = "The users list")
    @PreAuthorize("true")
    public ResponseEntity<List<UserInfos>> getUsers() {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(service.getUsers());
    }

    @DeleteMapping(value = "/users", consumes = {MediaType.APPLICATION_JSON_VALUE})
    @Operation(summary = "delete the users", description = "Access restricted to users of type: `admin`")
    @ApiResponse(responseCode = "204", description = "Users deleted")
    @ApiResponse(responseCode = "404", description = "One or more user(s) not found")
    @PreAuthorize("true")
    public ResponseEntity<Void> deleteUser(@RequestBody @NotEmpty List<String> subs) {
        if (service.delete(subs) > 0L) {
            return ResponseEntity.noContent().build();
        } else {
            return ResponseEntity.notFound().build();
        }
    }

    @GetMapping(value = "/users/{sub}")
    @Operation(summary = "Get the user information's", description = "Access restricted to users of type: `admin`")
    @ApiResponse(responseCode = "200", description = "The user exist")
    @ApiResponse(responseCode = "404", description = "The user doesn't exist")
    @PreAuthorize("true")
    public ResponseEntity<UserInfos> getUser(@PathVariable("sub") String sub) {
        return ResponseEntity.of(service.getUser(sub));
    }

    @PostMapping(value = "/users/{sub}")
    @Operation(summary = "Create the user", description = "Access restricted to users of type: `admin`")
    @ApiResponse(responseCode = "201", description = "The user has been created")
    @PreAuthorize("true")
    public ResponseEntity<Void> createUser(@PathVariable("sub") String sub) {
        service.createUser(sub);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @DeleteMapping(value = "/users/{sub}")
    @Operation(summary = "delete the user", description = "Access restricted to users of type: `admin`")
    @ApiResponse(responseCode = "204", description = "User deleted")
    @ApiResponse(responseCode = "404", description = "User not found")
    @PreAuthorize("true")
    public ResponseEntity<Void> deleteUser(@PathVariable("sub") String sub) {
        if (service.delete(sub) > 0L) {
            return ResponseEntity.noContent().build();
        } else {
            return ResponseEntity.notFound().build();
        }
    }

    @PutMapping(value = "/users/{sub}")
    @Operation(summary = "update a user", description = "Access restricted to users of type: `admin`")
    @ApiResponse(responseCode = "200", description = "The user is updated")
    @ApiResponse(responseCode = "404", description = "The user does not exist")
    @PreAuthorize("true")
    public ResponseEntity<UserProfile> updateUser(@PathVariable("sub") String sub,
                                                  @RequestBody UserInfos userInfos) {
        service.updateUser(sub, userInfos);
        return ResponseEntity.ok().build();
    }

    @RequestMapping(value = "/users/{sub}/record-connection", method = RequestMethod.HEAD)
    @Operation(summary = "Record connection attempt")
    @PreAuthorize("true")
    @ApiResponse(responseCode = "200", description = "Connection attempt recorded")
    public ResponseEntity<Void> recordConnectionAttempt(@PathVariable("sub") String sub,
                                           @RequestParam(value = "isConnectionAccepted") boolean isConnectionAccepted) {
        service.recordConnectionAttempt(sub, isConnectionAccepted);
        return ResponseEntity.ok().build();
    }

    @RequestMapping(value = "/users/{sub}/isAdmin", method = RequestMethod.HEAD)
    @Operation(summary = "Check if the user is an admin", description = "The user can only check his own rights")
    @ApiResponse(responseCode = "200", description = "The user is an admin")
    @ApiResponse(responseCode = "403", description = "The user is not an admin or is not the current user")
    @PreAuthorize("true")
    public ResponseEntity<Void> checkUserIsAdmin(@PathVariable("sub") String sub,
                                                 @RequestHeader("userId") String userId) {
        service.assertUserIsAdmin(sub, userId);
        return ResponseEntity.ok().build();
    }

    @GetMapping(value = "/users/{sub}/profile")
    @Operation(summary = "Get the user's profile")
    @ApiResponse(responseCode = "200", description = "The user profile")
    @PreAuthorize("true")
    public ResponseEntity<UserProfile> getUserProfile(@PathVariable("sub") String sub,
                                                      @RequestHeader("userId") String userId) {
        adminRightService.assertIsSelfOrAdmin(sub, userId);
        return ResponseEntity.ok(service.getUserProfile(sub));
    }

    @GetMapping(value = "/users/{sub}/groups")
    @Operation(summary = "Get the user's groups")
    @ApiResponse(responseCode = "200", description = "The user groups")
    @PreAuthorize("true")
    public ResponseEntity<List<UserGroup>> getUserGroups(@PathVariable("sub") String sub,
                                                         @RequestHeader("userId") String userId) {
        adminRightService.assertIsSelfOrAdmin(sub, userId);
        return ResponseEntity.ok(service.getUserGroups(sub));
    }

    @GetMapping(value = "/cases-alert-threshold")
    @Operation(summary = "Get the cases alert threshold")
    @ApiResponse(responseCode = "200", description = "The cases alert threshold")
    @PreAuthorize("true")
    public ResponseEntity<Integer> getCasesAlertThreshold() {
        return ResponseEntity.ok().body(service.getCasesAlertThreshold());
    }

    @GetMapping(value = "/connections", produces = {MediaType.APPLICATION_JSON_VALUE})
    @Operation(summary = "get the connections", description = "Access restricted to users of type: `admin`")
    @ApiResponse(responseCode = "200", description = "The connections list")
    @PreAuthorize("true")
    public ResponseEntity<List<UserConnection>> getConnections() {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(service.getConnections());
    }
}
