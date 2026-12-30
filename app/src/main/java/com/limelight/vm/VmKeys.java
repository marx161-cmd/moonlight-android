package com.limelight.vm;

/** Windows key codes (what Artemis sends) and characters -> Linux key codes. */
final class VmKeys {
    static final int SHIFT = 0x100, ALTGR = 0x200;
    private static final int[] VK = new int[256];
    private static final int[] LETTERS = {30, 48, 46, 32, 18, 33, 34, 35, 23, 36, 37, 38, 50, 49, 24, 25, 16, 19, 31, 20, 22, 47, 17, 45, 21, 44};
    /** Keys of a US keyboard: plain and with Shift, same order as CODES. */
    private static final String PLAIN = "`1234567890-=[]\\;',./ \t\n", SHIFTED = "~!@#$%^&*()_+{}|:\"<>?";
    private static final int[] CODES = {41, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 26, 27, 43, 39, 40, 51, 52, 53, 57, 15, 28};
    /** AltGr level of the layout "us, altgr-intl". */
    private static final String ALT = "äöüßé€", ALT_UP = "ÄÖÜ§É";
    private static final int[] ALT_CODES = {16, 25, 21, 31, 18, 6};

    static {
        for (int i = 0; i < 26; i++) VK[0x41 + i] = LETTERS[i];
        for (int i = 0; i < 9; i++) VK[0x31 + i] = 2 + i;
        VK[0x30] = 11;
        for (int i = 0; i < 10; i++) VK[0x70 + i] = 59 + i;                                     // F1..F10
        VK[0x7a] = 87; VK[0x7b] = 88;                                                           // F11 F12
        int[] pad = {82, 79, 80, 81, 75, 76, 77, 71, 72, 73};
        for (int i = 0; i < 10; i++) VK[0x60 + i] = pad[i];
        int[] pairs = {
                0x08, 14, 0x09, 15, 0x0c, 76, 0x0d, 28, 0x10, 42, 0x11, 29, 0x12, 56, 0x13, 119, 0x14, 58, 0x1b, 1, 0x20, 57,
                0x21, 104, 0x22, 109, 0x23, 107, 0x24, 102, 0x25, 105, 0x26, 103, 0x27, 106, 0x28, 108, 0x2c, 99, 0x2d, 110, 0x2e, 111,
                0x5b, 125, 0x5c, 126, 0x5d, 127, 0x6a, 55, 0x6b, 78, 0x6c, 96, 0x6d, 74, 0x6e, 83, 0x6f, 98, 0x90, 69, 0x91, 70,
                0xa0, 42, 0xa1, 54, 0xa2, 29, 0xa3, 97, 0xa4, 56, 0xa5, 100, 0xa6, 158, 0xa7, 159,
                0xad, 113, 0xae, 114, 0xaf, 115, 0xb0, 163, 0xb1, 165, 0xb2, 166, 0xb3, 164,
                0xba, 39, 0xbb, 13, 0xbc, 51, 0xbd, 12, 0xbe, 52, 0xbf, 53, 0xc0, 41, 0xdb, 26, 0xdc, 43, 0xdd, 27, 0xde, 40, 0xe2, 86};
        for (int i = 0; i < pairs.length; i += 2) VK[pairs[i]] = pairs[i + 1];
    }

    private VmKeys() {}

    /** 0 = unknown. */
    static int fromVk(int vk) { return VK[vk & 0xff]; }

    /** Key code, plus SHIFT / ALTGR; 0 = this layout cannot type it. */
    static int fromChar(char c) {
        if (c >= 'a' && c <= 'z') return LETTERS[c - 'a'];
        if (c >= 'A' && c <= 'Z') return LETTERS[c - 'A'] | SHIFT;
        int i;
        if ((i = PLAIN.indexOf(c)) >= 0) return CODES[i];
        if ((i = SHIFTED.indexOf(c)) >= 0) return CODES[i] | SHIFT;
        if ((i = ALT.indexOf(c)) >= 0) return ALT_CODES[i] | ALTGR;
        if ((i = ALT_UP.indexOf(c)) >= 0) return ALT_CODES[i] | ALTGR | SHIFT;
        switch (c) {                                                                            // what phone keyboards like to insert
            case '\u2018': case '\u2019': return 40;
            case '\u201c': case '\u201d': case '\u201e': return 40 | SHIFT;
            case '\u2013': case '\u2014': return 12;
            case '\u00a0': return 57;
            default: return 0;
        }
    }
}
