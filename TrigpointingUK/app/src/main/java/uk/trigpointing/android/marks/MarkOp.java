package uk.trigpointing.android.marks;

/** A change to a mark that the server hasn't confirmed yet. */
public enum MarkOp {
    ADD("add"),
    REMOVE("remove");

    private final String code;

    MarkOp(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }

    public static MarkOp fromCode(String code) {
        return REMOVE.code.equals(code) ? REMOVE : ADD;
    }
}
