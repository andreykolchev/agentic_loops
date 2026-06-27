package org.example.model;

/**
 * Common string constants used for tool definitions and JSON property names.
 */
public final class StringConstants {
    public static final String TYPE = "type";
    public static final String TYPE_STRING = "string";
    public static final String TYPE_OBJECT = "object";
    public static final String TYPE_NUMBER = "number";
    public static final String TYPE_ARRAY = "array";
    public static final String DESCRIPTION = "description";
    public static final String PROPERTIES = "properties";
    public static final String REQUIRED = "required";
    public static final String ITEMS = "items";

    // Tool names
    public static final String GET_CUSTOMER = "get_customer";
    public static final String PROCESS_REFUND = "process_refund";
    public static final String HANDOFF_TO_HUMAN = "handoff_to_human";

    // Workflow state facts
    public static final String CUSTOMER_VERIFIED = "customer_verified";

    private StringConstants() {
        // Prevent instantiation
    }
}
