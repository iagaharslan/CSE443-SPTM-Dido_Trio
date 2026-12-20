package edu.gtu.sptm.api.user;

import edu.gtu.sptm.api.ApiPaths;
import edu.gtu.sptm.application.auth.AuthService;
import edu.gtu.sptm.application.user.UserDtos.ChangePasswordRequest;
import edu.gtu.sptm.application.user.UserDtos.DeleteAccountRequest;
import edu.gtu.sptm.application.user.UserDtos.MeResponse;
import edu.gtu.sptm.application.user.UserDtos.PreferencesDto;
import edu.gtu.sptm.application.user.UserDtos.UpdateProfileRequest;
import edu.gtu.sptm.application.user.UserService;
import edu.gtu.sptm.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Boundary for SettingsView: account and Preferences of the signed-in User. */
@Tag(name = "Me")
@SecurityRequirement(name = "bearer")
@RestController
@RequestMapping(ApiPaths.V1 + "/me")
public class MeController {

    private final UserService users;
    private final AuthService auth;
    private final CurrentUser currentUser;

    public MeController(UserService users, AuthService auth, CurrentUser currentUser) {
        this.users = users;
        this.auth = auth;
        this.currentUser = currentUser;
    }

    @Operation(summary = "Current User")
    @GetMapping
    public MeResponse me() {
        return users.me(currentUser.id());
    }

    @Operation(summary = "Update name and time zone")
    @PutMapping
    public MeResponse updateProfile(@Valid @RequestBody UpdateProfileRequest request) {
        return users.updateProfile(currentUser.id(), request);
    }

    @Operation(summary = "Change password; signs out all other devices")
    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        users.changePassword(currentUser.id(), request);
    }

    @Operation(summary = "Sign out on all devices")
    @PostMapping("/logout-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logoutEverywhere() {
        auth.logoutEverywhere(currentUser.id());
    }

    @Operation(summary = "Delete the account and all personal data (NFR-25)")
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteAccount(@Valid @RequestBody DeleteAccountRequest request) {
        users.deleteAccount(currentUser.id(), request.password());
    }

    @Operation(summary = "Get Preferences (FR-4)")
    @GetMapping("/preferences")
    public PreferencesDto preferences() {
        return users.getPreferences(currentUser.id());
    }

    @Operation(summary = "Replace Preferences (FR-4)")
    @PutMapping("/preferences")
    public PreferencesDto updatePreferences(@Valid @RequestBody PreferencesDto request) {
        return users.updatePreferences(currentUser.id(), request);
    }
}
