package com.hotelmanagement;

/**
 * Plain entry point for the runnable jar. The JavaFX launcher refuses to start an Application
 * subclass directly from a jar on the classpath, so this class (which does not extend Application)
 * is the jar's main class and hands over to Main.
 */
public final class Launcher {

    private Launcher() {
    }

    public static void main(String[] args) {
        Main.main(args);
    }
}
