package so.molfr.somlits.sync.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import so.molfr.somlits.audit.AuditClient;
import so.molfr.somlits.audit.AuditEvent;
import so.molfr.somlits.settings.api.Key;
import so.molfr.somlits.sync.client.OwnerModules;
import so.molfr.somlits.sync.client.RemoteSettings;
import so.molfr.somlits.sync.exception.SyncException;
import so.molfr.somlits.sync.model.Device;
import so.molfr.somlits.sync.model.Receipt;
import so.molfr.somlits.sync.model.Receipts;
import so.molfr.somlits.sync.model.StoredReceipt;
import so.molfr.somlits.sync.repository.DeviceRepository;
import so.molfr.somlits.sync.repository.ReceiptRepository;
import so.molfr.somlits.sync.util.BatchCrypto;
import so.molfr.somlits.sync.util.Hashes;

/** Takes a tablet's batch in: every record is stored once and answered with a receipt. */
@Service
public class BatchService {
    private static final int MAX_RECORDS = 500;
    private static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final int MAX_ENCRYPTED_BYTES = 3 * 1024 * 1024; // base64 adds a third
    private static final Duration CLOCK_TOLERANCE = Duration.ofMinutes(10);
    // A wrong clock is kept and flagged; only times no date column should hold are refused.
    private static final Instant EARLIEST = Instant.parse("1970-01-01T00:00:00Z");
    private static final Instant LATEST = Instant.parse("9999-12-31T00:00:00Z");

    private final ReceiptRepository receipts;
    private final DeviceRepository devices;
    private final OwnerModules owners;
    private final RemoteSettings settings;
    private final BatchCrypto crypto;
    private final ObjectMapper json;
    private final AuditClient audit;
    private final Clock clock;
    private final boolean requireEncryption;

    public BatchService(ReceiptRepository receipts, DeviceRepository devices, OwnerModules owners,
                        RemoteSettings settings, BatchCrypto crypto, ObjectMapper json, AuditClient audit,
                        Clock clock, @Value("${somlits.sync.require-encryption}") boolean requireEncryption) {
        this.receipts = receipts;
        this.devices = devices;
        this.owners = owners;
        this.settings = settings;
        this.crypto = crypto;
        this.json = json;
        this.audit = audit;
        this.clock = clock;
        this.requireEncryption = requireEncryption;
    }

    @Transactional
    public Receipts receive(Device device, byte[] body, int appVersion) {
        if (appVersion < settings.number(Key.SYNC_MIN_APP_VERSION)) {
            throw new SyncException("APP_OUTDATED", 426, "Update the app; the records stay on the tablet");
        }
        JsonNode records = open(body).path("records");
        if (!records.isArray() || records.isEmpty() || records.size() > MAX_RECORDS) {
            throw new SyncException("BAD_VALUE", 422, "Send 1 to " + MAX_RECORDS + " records");
        }
        // One batch at a time for each tablet, so two cannot take the same temporary number.
        devices.lock(device.getNumber());
        Instant now = clock.instant();
        List<Receipt> answers = new ArrayList<>();
        boolean added = false;
        for (JsonNode record : records) {
            Receipt answer = take(device, record, now);
            answers.add(answer);
            added = added || answer.getStatus().equals("PENDING");
        }
        if (added) {
            receipts.wake(device.getNumber(), now);
        }
        devices.synced(device.getNumber(), now);
        audit.record(AuditEvent.of("SYNC_BATCH_RECEIVED").record("DEVICE", device.getNumber())
                .district(device.getDistrict()).change(null, "records=" + records.size()).build());
        return new Receipts(answers);
    }

    private JsonNode open(byte[] body) {
        if (body.length > MAX_ENCRYPTED_BYTES) {
            throw tooLarge();
        }
        JsonNode batch = parse(body);
        if (!batch.has("data")) {
            if (requireEncryption) {
                throw new SyncException("NOT_ENCRYPTED", 422, "Batches must be encrypted");
            }
            if (body.length > MAX_BYTES) {
                throw tooLarge();
            }
            return batch;
        }
        byte[] plain;
        try {
            plain = crypto.open(batch.path("key").asText(), batch.path("iv").asText(), batch.path("data").asText());
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new SyncException("BAD_BATCH", 422, "The batch cannot be opened");
        }
        if (plain.length > MAX_BYTES) {
            throw tooLarge();
        }
        return parse(plain);
    }

    private JsonNode parse(byte[] text) {
        try {
            return json.readTree(text);
        } catch (IOException e) {
            throw new SyncException("BAD_VALUE", 422, "The body cannot be read");
        }
    }

    private static SyncException tooLarge() {
        return new SyncException("TOO_LARGE", 413, "A batch is at most 2 MB");
    }

    /** A refused record is not stored, so the tablet keeps it. */
    private Receipt take(Device from, JsonNode record, Instant now) {
        String device = from.getNumber();
        String given = record.path("syncId").asText();
        UUID syncId;
        UUID capturedBy;
        Instant capturedAt;
        try {
            syncId = UUID.fromString(given);
            capturedBy = UUID.fromString(record.path("officerId").asText());
            capturedAt = Instant.parse(record.path("capturedAt").asText());
        } catch (IllegalArgumentException | DateTimeParseException e) {
            return refused(given, "BAD_VALUE");
        }
        if (capturedAt.isBefore(EARLIEST) || capturedAt.isAfter(LATEST)) {
            return refused(given, "BAD_VALUE");
        }
        String type = record.path("type").asText();
        if (!type.matches("[a-z]{2,20}\\.[a-z_]{2,30}") || !record.path("payload").isObject()) {
            return refused(given, "BAD_VALUE");
        }
        if (!owners.knows(type.substring(0, type.indexOf('.')))) {
            return refused(given, "UNKNOWN_TYPE");
        }
        // After a tablet is moved, the next officer may upload what the last one captured on it.
        boolean uploadedByAnother = !capturedBy.equals(from.getOfficerId());
        String district = from.getDistrict();
        if (uploadedByAnother) {
            district = devices.districtWhenHeldBy(device, capturedBy);
            if (district == null) {
                return refused(given, "UNKNOWN_OFFICER");
            }
        }
        String tempNumber = null;
        if (record.hasNonNull("tempNumber")) {
            tempNumber = record.get("tempNumber").asText();
            // TMP numbers made on TAB-0731 start with TMP-T0731-.
            if (!tempNumber.matches("TMP-T" + device.substring(4) + "-\\d{6}")) {
                return refused(given, "BAD_TMP");
            }
            if (receipts.temporaryNumberTaken(device, tempNumber, syncId)) {
                return refused(given, "TMP_REUSED");
            }
        }
        JsonNode refs = record.path("refs");
        if (refs.size() > 20) {
            return refused(given, "BAD_TMP");
        }
        for (JsonNode ref : refs) {
            if (!ref.asText().matches("TMP-T\\d{4}-\\d{6}")) {
                return refused(given, "BAD_TMP");
            }
        }
        String hash = Hashes.sha256(record.toString());
        ObjectNode kept = ((ObjectNode) record).deepCopy();
        List<String> flags = new ArrayList<>();
        if (kept.hasNonNull("gps") && !validPosition(kept.get("gps"))) {
            kept.remove("gps");
            flags.add("BAD_GPS");
        }
        if (capturedAt.isAfter(now.plus(CLOCK_TOLERANCE))) {
            flags.add("CLOCK_AHEAD");
        }
        if (uploadedByAnother) {
            flags.add("UPLOADED_BY_ANOTHER");
        }
        String flagText = null;
        if (!flags.isEmpty()) {
            flagText = String.join(",", flags);
        }
        if (!receipts.add(device, from.getOfficerId(), syncId, type, hash, tempNumber, flagText, capturedAt, now)) {
            StoredReceipt first = receipts.find(device, syncId);
            if (!first.getContentHash().equals(hash)) {
                return refused(given, "KEY_REUSED");
            }
            return new Receipt(given, first.getStatus(), first.getCode());
        }
        receipts.queue(device, capturedBy, district, syncId, record.path("priority").asBoolean(), kept.toString(), capturedAt, now);
        return new Receipt(given, "PENDING", null);
    }

    private static boolean validPosition(JsonNode gps) {
        JsonNode lat = gps.path("lat");
        JsonNode lon = gps.path("lon");
        return lat.isNumber() && lon.isNumber() && Math.abs(lat.asDouble()) <= 90 && Math.abs(lon.asDouble()) <= 180;
    }

    private static Receipt refused(String syncId, String code) {
        return new Receipt(syncId, "REFUSED", code);
    }
}
