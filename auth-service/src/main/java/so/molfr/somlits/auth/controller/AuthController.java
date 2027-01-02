package so.molfr.somlits.auth.controller;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.auth.model.LoginRequest;
import so.molfr.somlits.auth.model.PhoneRequest;
import so.molfr.somlits.auth.model.PinRequest;
import so.molfr.somlits.auth.model.RefreshRequest;
import so.molfr.somlits.auth.model.SessionResponse;
import so.molfr.somlits.auth.model.VerifyRequest;
import so.molfr.somlits.auth.service.SignInService;
import so.molfr.somlits.security.Caller;
import so.molfr.somlits.security.CallerToken;

/** Sign-in with phone and PIN, for owners and keepers. */
@RestController
@RequestMapping("/v1/auth")
public class AuthController {
    private final SignInService signInService;

    public AuthController(SignInService signInService) {
        this.signInService = signInService;
    }

    @PostMapping("/otp")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void requestCode(@RequestBody PhoneRequest request) {
        signInService.requestCode(request.getPhone());
    }

    @PostMapping("/otp/verify")
    public Map<String, String> verifyCode(@RequestBody VerifyRequest request) {
        String ticket = signInService.verifyCode(request.getPhone(), request.getCode());
        return Map.of("ticket", ticket);
    }

    @PostMapping("/pin")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setPin(@RequestBody PinRequest request) {
        signInService.setPin(request.getTicket(), request.getPin());
    }

    @PostMapping("/pin-login")
    public SessionResponse login(@RequestBody LoginRequest request) {
        return signInService.login(request.getPhone(), request.getPin());
    }

    @PostMapping("/refresh")
    public SessionResponse refresh(@RequestBody RefreshRequest request) {
        return signInService.refresh(request.getRefreshToken());
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout() {
        String session = null;
        Optional<CallerToken> token = Caller.token();
        if (token.isPresent()) {
            session = token.get().getToken().getClaimAsString("sid");
        }
        // Staff sessions belong to Entra ID; there is nothing to end here.
        if (session != null) {
            signInService.logout(Caller.access().accountId(), UUID.fromString(session));
        }
    }
}
