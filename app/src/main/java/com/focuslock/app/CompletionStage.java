package com.focuslock.app;

/** Each result uses its own recorded protection time, excluding any breaks. */
enum CompletionStage {
    START(0, "A good first step.", "A moment for yourself."),
    QUARTER_HOUR(15, "You're on your way.", "Your focus took root."),
    FORTY_FIVE_MINUTES(45, "You found your stride.", "You found your rhythm."),
    TWO_HOURS(120, "You kept climbing.", "You gave focus room to grow."),
    SIX_HOURS(360, "You went the distance.", "Your focus is in full bloom."),
    EIGHTEEN_HOURS(1080, "That took real resolve.", "You made time for what matters."),
    TWO_DAYS(2880, "You reached new heights.", "Your patience paid off."),
    FIVE_DAYS(7200, "You reached the summit!", "You grew a whole garden!");

    private final long minimumMillis;
    private final String hardMessage;
    private final String softMessage;

    CompletionStage(int minutes, String hardMessage, String softMessage) {
        this.minimumMillis = minutes * Rule.MINUTE;
        this.hardMessage = hardMessage;
        this.softMessage = softMessage;
    }

    static CompletionStage forTime(long protectedMillis) {
        CompletionStage best = START;
        for (CompletionStage stage : values()) {
            if (protectedMillis < stage.minimumMillis) break;
            best = stage;
        }
        return best;
    }

    // The first stage starts at zero, but a preview should show a real-looking time.
    long previewMillis() {
        return this == START ? 5 * Rule.MINUTE : minimumMillis;
    }

    String message(boolean soft) {
        return soft ? softMessage : hardMessage;
    }
}
