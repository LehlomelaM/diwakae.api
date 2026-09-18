package co.za.diwakae.enums;

public enum Role {
    VENUE,
    USER;

    public String getAuthority() {
        return "ROLE_" + name();
    }
}