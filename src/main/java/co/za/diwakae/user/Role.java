package co.za.diwakae.user;

public enum Role {
    VENUE,
    USER;

    public String getAuthority() {
        return "ROLE_" + name();
    }
}