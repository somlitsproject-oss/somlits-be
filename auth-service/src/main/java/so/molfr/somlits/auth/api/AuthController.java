package so.molfr.somlits.auth.api;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.auth.app.SignIn;
import so.molfr.somlits.security.Caller;
import so.molfr.somlits.security.CallerToken;

@RestController
@RequestMapping("/v1/auth")
class AuthController {
    record PhoneRequest(String phone) {}
    record VerifyRequest(String phone, String code) {}
    record PinRequest(String ticket, String pin) {}
    record LoginRequest(String phone, String pin) {}
    record RefreshRequest(String refreshToken) {}

    private final SignIn signIn;

    AuthController(SignIn signIn) { this.signIn = signIn; }

    @PostMapping("/otp")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void otp(@RequestBody PhoneRequest body) {
        signIn.requestCode(body.phone());
    }

    @PostMapping("/otp/verify")
    Map<String, String> verify(@RequestBody VerifyRequest body) {
        return Map.of("ticket", signIn.verifyCode(body.phone(), body.code()));
    }

    @PostMapping("/pin")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void pin(@RequestBody PinRequest body) {
        signIn.setPin(body.ticket(), body.pin());
    }

    @PostMapping("/pin-login")
    SignIn.Session login(@RequestBody LoginRequest body) {
        return signIn.login(body.phone(), body.pin());
    }

    @PostMapping("/refresh")
    SignIn.Session refresh(@RequestBody RefreshRequest body) {
        return signIn.refresh(body.refreshToken());
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout() {
        String session = null;
        Optional<CallerToken> token = Caller.token();
        if (token.isPresent()) session = token.get().getToken().getClaimAsString("sid");
        // Staff sessions belong to Entra ID; there is nothing to end here.
        if (session != null) signIn.logout(Caller.access().accountId(), UUID.fromString(session));
    }
}
