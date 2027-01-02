package so.molfr.somlits.id.service;

import java.time.Clock;
import java.time.ZoneId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import so.molfr.somlits.id.exception.IdException;
import so.molfr.somlits.id.model.IdKind;
import so.molfr.somlits.id.model.IdScope;
import so.molfr.somlits.id.model.IssueResult;
import so.molfr.somlits.id.model.IssuedId;
import so.molfr.somlits.id.repository.IdRepository;

/** Business rules for issuing and checking numbers. */
@Service
public class IdService {
    private static final Logger log = LoggerFactory.getLogger(IdService.class);
    private static final ZoneId MOGADISHU = ZoneId.of("Africa/Mogadishu");
    private static final String TWO_DIGITS = "\\d{2}";
    private static final String TWO_LETTERS = "[A-Z]{2}";

    private final IdRepository repository;
    private final Clock clock;

    public IdService(IdRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public IdKind findKind(String name) {
        for (IdKind kind : IdKind.values()) {
            if (kind.name().equals(name)) {
                return kind;
            }
        }
        throw new IdException("UNKNOWN_KIND", 400, "Kind is not in the list");
    }

    public boolean isValid(IdKind kind, String value) {
        return kind.isValid(value);
    }

    /**
     * Issues the next number. Calling again with the same request key returns the same number.
     * Use a request key that names the business record, e.g. "registration:approval-8812".
     */
    @Transactional
    public IssueResult issue(IdKind kind, IdScope scope, String requestKey, String issuedBy) {
        // 1. Check the input.
        if (issuedBy == null || issuedBy.isBlank() || issuedBy.length() > 200) {
            throw new IdException("MISSING_ACTOR", 400,
                    "issuedBy must say who the number is for, 1 to 200 characters");
        }
        if (requestKey == null || requestKey.isBlank() || requestKey.length() > 200) {
            throw new IdException("MISSING_KEY", 400, "A request key of 1 to 200 characters is required");
        }
        if (!kind.isIssuable()) {
            throw new IdException("NOT_ISSUABLE", 400, kind + " is not issued here");
        }
        int year = clock.instant().atZone(MOGADISHU).getYear();
        String counterScope = buildCounterScope(kind, scope, year);
        String requestScope = scope.getRegion() + "|" + scope.getDistrict() + "|" + scope.getCountry();

        // 2. Same request key as before: return the same number.
        IssuedId existing = repository.findByKey(requestKey);
        if (existing != null) {
            return returnExisting(existing, kind, requestScope);
        }

        // 3. Take the next number from the counter.
        long sequence = repository.nextNumber(kind, counterScope);
        if (sequence > kind.maxNumber()) {
            throw new IdException("SEQUENCE_FULL", 422, "No numbers left for " + kind + " " + counterScope);
        }

        // 4. Save it.
        String value = kind.format(scope, year, sequence);
        IssuedId issued = new IssuedId(value, kind, requestScope);
        boolean saved = repository.save(issued, counterScope, sequence, requestKey, issuedBy);
        if (!saved) {
            // A parallel request with the same key saved first, so return its number.
            IssuedId winner = repository.findByKey(requestKey);
            return returnExisting(winner, kind, requestScope);
        }

        if (sequence > kind.maxNumber() * 9 / 10) {
            log.warn("Counter {} {} is over 90% used", kind, counterScope);
        }
        log.info("Issued a {} number from counter {}", kind, counterScope);
        return new IssueResult(value, true);
    }

    private IssueResult returnExisting(IssuedId issued, IdKind kind, String requestScope) {
        if (issued.getKind() != kind || !issued.getRequestScope().equals(requestScope)) {
            throw new IdException("KEY_REUSED", 422, "This request key was used for a different request");
        }
        return new IssueResult(issued.getValue(), false);
    }

    /** The name of the counter to use, for example "07-2027" for a permit in region 07. */
    private String buildCounterScope(IdKind kind, IdScope scope, int year) {
        if (kind == IdKind.IMPORT_AUTHORITY) {
            // Its counter is shared by all countries, but the number still needs a country.
            check(scope.getCountry(), TWO_LETTERS, "country");
        }
        switch (kind.getCounter()) {
            case ALL:
                return "ALL";
            case REGION:
                return check(scope.getRegion(), TWO_DIGITS, "region");
            case DISTRICT:
                return check(scope.getRegion(), TWO_DIGITS, "region")
                        + check(scope.getDistrict(), TWO_DIGITS, "district");
            case REGION_YEAR:
                return check(scope.getRegion(), TWO_DIGITS, "region") + "-" + year;
            case YEAR:
                return String.valueOf(year);
            case COUNTRY_YEAR:
                return check(scope.getCountry(), TWO_LETTERS, "country") + "-" + year;
            default:
                throw new IllegalStateException("Unknown counter " + kind.getCounter());
        }
    }

    /** Returns the value if it matches the pattern, otherwise refuses the request. */
    private String check(String value, String regex, String fieldName) {
        if (value == null || !value.matches(regex)) {
            throw new IdException("BAD_SCOPE", 400, "Missing or wrong " + fieldName);
        }
        return value;
    }
}
