package so.molfr.somlits.auth.model;

import java.util.UUID;

/** The registry asks for an owner or keeper account. */
public class PinAccountRequest {
    private UUID personRef;
    private String phone;
    private AccountKind kind;

    public UUID getPersonRef() {
        return personRef;
    }

    public void setPersonRef(UUID personRef) {
        this.personRef = personRef;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public AccountKind getKind() {
        return kind;
    }

    public void setKind(AccountKind kind) {
        this.kind = kind;
    }
}
