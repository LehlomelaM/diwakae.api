package co.za.diwakae.common;

/**
 * Client-facing messages shared by more than one feature.
 *
 * <p>A constant holder only: no logic, no state. Every value here is safe to return to a client —
 * it names no SQL, path, token or stored value. A message used by a single feature belongs in that
 * feature, not here.</p>
 */
public final class ErrorMessages {

    public static final String EMAIL_ALREADY_REGISTERED = "Email already registered";
    public static final String INVALID_EMAIL_OR_PASSWORD = "Invalid email or password";
    public static final String INVALID_CREDENTIALS = "Invalid credentials";
    public static final String EMAIL_NOT_VERIFIED = "Verify your email before signing in";
    public static final String INVALID_PARAMETER_VALUE = "invalid value";
    public static final String MALFORMED_REQUEST_BODY = "Malformed request body";
    public static final String UPLOAD_TOO_LARGE = "Uploaded file exceeds the maximum allowed size";
    public static final String UNSUPPORTED_MEDIA_TYPE = "Unsupported media type";
    public static final String MISSING_REQUEST_PART = "Missing required request part";
    public static final String MALFORMED_MULTIPART_REQUEST = "Malformed multipart request";
    public static final String INTERNAL_SERVER_ERROR = "Internal server error";
    public static final String NOT_FOUND = "Not found";
    public static final String RESOURCE_NOT_FOUND = "Resource not found";
    public static final String FORBIDDEN_ACTION = "Forbidden";
    public static final String CONFLICT = "Conflict";
    public static final String INVALID_REQUEST = "Invalid request";
    public static final String RATE_LIMIT_EXCEEDED = "Too many requests";
    public static final String PAYLOAD_TOO_LARGE = "Request body exceeds the maximum allowed size";
    public static final String AUTHENTICATION_REQUIRED = "Authentication required";
    public static final String STORAGE_ERROR = "Storage operation failed";
    public static final String METHOD_NOT_ALLOWED = "Method not allowed";
    public static final String NOT_ACCEPTABLE = "Not acceptable";

    private ErrorMessages() {
    }
}