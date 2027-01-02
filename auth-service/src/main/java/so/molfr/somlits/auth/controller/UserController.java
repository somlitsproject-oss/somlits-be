package so.molfr.somlits.auth.controller;

import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.auth.model.BulkRequest;
import so.molfr.somlits.auth.model.BulkResponse;
import so.molfr.somlits.auth.model.CreatedStaffResponse;
import so.molfr.somlits.auth.model.PhoneChangeRequest;
import so.molfr.somlits.auth.model.ReasonRequest;
import so.molfr.somlits.auth.model.RoleRequest;
import so.molfr.somlits.auth.model.StaffDetails;
import so.molfr.somlits.auth.model.StaffRequest;
import so.molfr.somlits.auth.model.UserPageResponse;
import so.molfr.somlits.auth.service.SignInService;
import so.molfr.somlits.auth.service.UserService;
import so.molfr.somlits.security.Access;
import so.molfr.somlits.security.Caller;

/**
 * User management for administrators, and the signed-in user's own details.
 */
@RestController
@RequestMapping("/v1")
public class UserController {
    private final UserService userService;
    private final SignInService signInService;

    public UserController(UserService userService, SignInService signInService) {
        this.userService = userService;
        this.signInService = signInService;
    }

    @GetMapping("/me")
    public Access me() {
        return Caller.access();
    }

    @PostMapping("/me/phone")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changeMyPhone(@RequestBody PhoneChangeRequest request) {
        signInService.changePhone(Caller.access().accountId(), request.getPhone(), request.getCode(),
                request.getPin());
    }

    @PostMapping("/users")
    @ResponseStatus(HttpStatus.CREATED)
    public CreatedStaffResponse create(@RequestBody StaffRequest request) {
        return userService.create(request);
    }

    @PostMapping("/users/bulk")
    public BulkResponse createMany(@RequestBody BulkRequest request) {
        return userService.createMany(request);
    }

    @GetMapping("/users/{id}")
    public StaffDetails view(@PathVariable UUID id) {
        return userService.view(id);
    }

    @GetMapping("/users")
    public UserPageResponse list(@RequestParam(defaultValue = "") String after) {
        return userService.list(after);
    }

    @PutMapping("/users/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void update(@PathVariable UUID id, @RequestBody StaffRequest request) {
        userService.update(id, request);
    }

    @PostMapping("/users/{id}/close")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void close(@PathVariable UUID id, @RequestBody ReasonRequest request) {
        userService.close(id, request.getReason());
    }

    @PostMapping("/users/{id}/suspend")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void suspend(@PathVariable UUID id, @RequestBody ReasonRequest request) {
        userService.suspend(id, request.getReason());
    }

    @PostMapping("/users/{id}/unsuspend")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unsuspend(@PathVariable UUID id, @RequestBody ReasonRequest request) {
        userService.unsuspend(id, request.getReason());
    }

    @PostMapping("/users/{id}/roles")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, UUID> grantRole(@PathVariable UUID id, @RequestBody RoleRequest request) {
        UUID assignmentId = userService.grantRole(id, request);
        return Map.of("assignmentId", assignmentId);
    }

    @DeleteMapping("/users/{id}/roles/{assignmentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeRole(@PathVariable UUID id, @PathVariable UUID assignmentId) {
        userService.revokeRole(id, assignmentId);
    }
}
