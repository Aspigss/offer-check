package cn.offercheck;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
class AuthController {
    private final AuthService auth;
    AuthController(AuthService auth) { this.auth = auth; }

    @GetMapping("/config")
    AuthService.Config config() { return auth.config(); }

    @PostMapping("/register")
    AuthService.Session register(@RequestBody AuthService.Credentials input, HttpServletRequest request) {
        auth.limit(request.getRemoteAddr());
        return auth.register(input);
    }

    @PostMapping("/login")
    AuthService.Session login(@RequestBody AuthService.Credentials input, HttpServletRequest request) {
        auth.limit(request.getRemoteAddr());
        return auth.login(input);
    }

    @PostMapping("/demo/{role}")
    AuthService.Session demo(@PathVariable String role, HttpServletRequest request) {
        auth.limit(request.getRemoteAddr());
        return auth.demo(role);
    }

    @GetMapping("/me")
    Account me(@RequestAttribute Account actor) { return actor; }

    @PostMapping("/logout")
    void logout(@RequestHeader("Authorization") String authorization) { auth.logout(authorization.substring(7)); }
}
