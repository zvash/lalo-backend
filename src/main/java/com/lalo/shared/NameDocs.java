package com.lalo.shared;

/** OpenAPI descriptions for organization names (TRD 9.2). */
public final class NameDocs {
    public static final String NICKNAME_RULE =
            "Show the nickname in its own bidirectional isolate. Show @username instead when the nickname is null or has fewer than 2 visible characters. "
                    + "Count a code point as visible unless it is White_Space, Default_Ignorable_Code_Point, Cc, Cf, Cs, M or U+2800. "
                    + "Apps refuse nicknames with fewer than 2 visible characters before sending. The server accepts otherwise valid nicknames and preserves invisible marks.";
    public static final String NICKNAME = "The nickname in this organization, or null. " + NICKNAME_RULE;
    public static final String NICKNAME_INPUT =
            "2 to 100 characters in any language and direction. Empty removes it (ORG-18). " + NICKNAME_RULE;

    private NameDocs() {}
}
