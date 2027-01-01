package so.molfr.somlits.id.app;

import java.time.Clock;
import java.time.ZoneId;
import java.util.Optional;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import so.molfr.somlits.common.ApiException;
import so.molfr.somlits.id.api.IdClient;
import so.molfr.somlits.id.domain.IdKind;
import so.molfr.somlits.id.domain.IdScope;
import so.molfr.somlits.id.domain.IdStore;

@Service
public class IssueId implements IdClient {
    private static final Logger log = LoggerFactory.getLogger(IssueId.class);
    private static final ZoneId MOGADISHU = ZoneId.of("Africa/Mogadishu");
    private static final Pattern TWO_DIGITS = Pattern.compile("\\d{2}");
    private static final Pattern COUNTRY = Pattern.compile("[A-Z]{2}");

    private final IdStore store;
    private final Clock clock;

    IssueId(IdStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    public record Result(String value, boolean created) {}

    @Override
    @Transactional
    public String issue(IdKind kind, IdScope scope, String requestKey, String issuedBy) {
        return issueResult(kind, scope, requestKey, issuedBy).value();
    }

    @Override
    public boolean isValid(IdKind kind, String value) {
        return kind.isValid(value);
    }

    @Transactional
    public Result issueResult(IdKind kind, IdScope scope, String requestKey, String issuedBy) {
        if (requestKey == null || requestKey.isBlank() || requestKey.length() > 200) {
            throw new ApiException("MISSING_KEY", 400, "A request key of 1 to 200 characters is required");
        }
        if (!kind.issuable()) throw new ApiException("NOT_ISSUABLE", 400, kind + " is not issued here");
        int year = clock.instant().atZone(MOGADISHU).getYear();
        String counterScope = counterScope(kind, scope, year);
        String requestScope = scope.region() + "|" + scope.district() + "|" + scope.country();

        Optional<IdStore.Issued> found = store.findByKey(requestKey);
        if (found.isPresent()) return replay(found.get(), kind, requestScope);

        long seq = store.next(kind, counterScope);
        if (seq > kind.max()) {
            throw new ApiException("SEQUENCE_FULL", 422, "No numbers left for " + kind + " " + counterScope);
        }
        IdStore.Issued issued = new IdStore.Issued(kind.format(scope, year, seq), kind, requestScope);
        if (!store.save(issued, counterScope, seq, requestKey, issuedBy)) {
            // A parallel request with the same key won; its number is committed and visible now.
            return replay(store.findByKey(requestKey).orElseThrow(), kind, requestScope);
        }
        if (seq > kind.max() * 9 / 10) log.warn("Counter {} {} is over 90% used", kind, counterScope);
        log.info("Issued a {} number from counter {}", kind, counterScope);
        return new Result(issued.value(), true);
    }

    private static Result replay(IdStore.Issued issued, IdKind kind, String requestScope) {
        if (issued.kind() != kind || !issued.requestScope().equals(requestScope)) {
            throw new ApiException("KEY_REUSED", 422, "This request key was used for a different request");
        }
        return new Result(issued.value(), false);
    }

    private static String counterScope(IdKind kind, IdScope s, int year) {
        if (kind == IdKind.IMPORT_AUTHORITY) need(COUNTRY, s.country(), "country");
        switch (kind.counter) {
            case ALL:
                return "ALL";
            case REGION:
                return need(TWO_DIGITS, s.region(), "region");
            case DISTRICT:
                return need(TWO_DIGITS, s.region(), "region") + need(TWO_DIGITS, s.district(), "district");
            case REGION_YEAR:
                return need(TWO_DIGITS, s.region(), "region") + "-" + year;
            case YEAR:
                return String.valueOf(year);
            case COUNTRY_YEAR:
                return need(COUNTRY, s.country(), "country") + "-" + year;
            default:
                throw new IllegalStateException("Unknown counter " + kind.counter);
        }
    }

    private static String need(Pattern p, String value, String name) {
        if (value == null || !p.matcher(value).matches()) {
            throw new ApiException("BAD_SCOPE", 400, "Missing or wrong " + name);
        }
        return value;
    }
}
