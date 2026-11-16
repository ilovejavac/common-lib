package com.dev.lib.web.model;

/**
 * Framework-level error code ranges.
 * Business modules may keep their own domain codes, but cross-cutting framework
 * handlers should stay inside these buckets so clients can reason about them.
 */
public final class StandardErrorCodes {

    private StandardErrorCodes() {

    }

    //  request and validation
    public static final int VALIDATION_FAILED = 4010;
    public static final int BIND_FAILED = 4011;
    public static final int PARAM_MISSING = 4012;
    public static final int PARAM_TYPE_INVALID = 4013;
    public static final int PARAM_INVALID = 4014;
    public static final int HEADER_MISSING = 4015;
    public static final int PATH_VARIABLE_MISSING = 4016;
    public static final int REQUEST_BODY_INVALID = 4017;

    //  authentication and authorization
    public static final int AUTHENTICATION_FAILED = 4031;
    public static final int TOKEN_INVALID = 4032;
    public static final int PERMISSION_DENIED = 4030;

    //  routing and HTTP capability
    public static final int API_NOT_FOUND = 4040;
    public static final int METHOD_NOT_ALLOWED = 4041;
    public static final int MEDIA_TYPE_UNSUPPORTED = 4042;
    public static final int MEDIA_TYPE_NOT_ACCEPTABLE = 4043;
    public static final int FILE_SIZE_EXCEEDED = 4044;
    public static final int REQUEST_TIMEOUT = 4045;

    //  persistence and concurrency
    public static final int DUPLICATE_KEY = 6010;
    public static final int DATA_INTEGRITY_VIOLATION = 6011;
    public static final int DATABASE_ERROR = 6012;
    public static final int CONCURRENT_MODIFICATION = 6013;

    //  system failures
    public static final int SYSTEM_ERROR = 5000;
    public static final int SYSTEM_STATE_ERROR = 5001;
}
