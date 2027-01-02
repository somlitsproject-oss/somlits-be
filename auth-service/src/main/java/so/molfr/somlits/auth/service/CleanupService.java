package so.molfr.somlits.auth.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import so.molfr.somlits.auth.repository.LoginAttemptRepository;
import so.molfr.somlits.auth.repository.OtpRepository;
import so.molfr.somlits.auth.repository.RefreshTokenRepository;
import so.molfr.somlits.settings.api.Key;
import so.molfr.somlits.settings.api.SettingsClient;

/** Removes codes, tokens and old sign-in counters, in batches so no long lock is held. */
@Service
public class CleanupService {
    private static final int BATCH = 10_000;

    private final OtpRepository otpRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final LoginAttemptRepository loginAttemptRepository;
    private final Clock clock;
    private final SettingsClient settings;

    public CleanupService(OtpRepository otpRepository, RefreshTokenRepository refreshTokenRepository,
                          LoginAttemptRepository loginAttemptRepository, Clock clock, SettingsClient settings) {
        this.otpRepository = otpRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.loginAttemptRepository = loginAttemptRepository;
        this.clock = clock;
        this.settings = settings;
    }

    @Scheduled(fixedDelayString = "${somlits.auth.cleanup-delay:PT1H}",
            initialDelayString = "${somlits.auth.cleanup-delay:PT1H}")
    public void run() {
        Instant now = clock.instant();

        Instant codeLimit = now.minus(Duration.ofDays(1));
        int deleted = BATCH;
        while (deleted == BATCH) {   // a full batch means there may be more
            deleted = otpRepository.deleteExpired(codeLimit, BATCH);
        }

        Instant tokenLimit = now.minus(Duration.ofDays(30));
        deleted = BATCH;
        while (deleted == BATCH) {
            deleted = refreshTokenRepository.deleteExpired(tokenLimit, BATCH);
        }

        loginAttemptRepository.deleteOld(now.minus(Duration.ofDays(30)), settings.get(Key.PIN_LOCKS_BEFORE_RESET));
    }
}
