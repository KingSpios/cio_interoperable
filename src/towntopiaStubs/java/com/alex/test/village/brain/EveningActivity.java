package com.alex.test.village.brain;

/** Compile-only signature stub (never packaged). */
public abstract class EveningActivity extends Activity {

    public Mode mode() {
        throw new AssertionError("stub");
    }

    public enum Mode {
        HOME,
        TAVERN,
        VISIT
    }
}
