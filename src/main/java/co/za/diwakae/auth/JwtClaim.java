package co.za.diwakae.auth;

public enum JwtClaim {
    ROLE("role"),
    UID("uid");

    private final String key;

    JwtClaim(String key) {
        this.key = key;
    }

    public String getKey() {
        return key;
    }
}
