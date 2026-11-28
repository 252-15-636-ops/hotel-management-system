package com.hotelmanagement.ui;

import com.hotelmanagement.repository.ConnectionManager;
import com.hotelmanagement.service.AppServices;
import com.hotelmanagement.support.TestDb;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.image.WritableImage;
import javafx.stage.Stage;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.api.FxRobot;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.Start;
import org.testfx.util.WaitForAsyncUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * GUI workflow tests: the real windows, driven by TestFX. Each step clicks what a person would click.
 * Screenshots are saved to docs/screenshots so the report can show the screens.
 * Skipped automatically when the database credentials are missing.
 */
@ExtendWith(ApplicationExtension.class)
class GuiWorkflowTest {

    static final Path SHOTS = Path.of("docs", "screenshots");
    private Stage stage;

    @Start
    void start(Stage stage) {
        this.stage = stage;
        LoginScreen.show(stage);
    }

    private static void requireDatabase() throws Exception {
        Assumptions.assumeTrue(TestDb.available(), "No database credentials; skipping GUI test");
        TestDb.init();
        ConnectionManager.getInstance();
    }

    @Test
    void receptionistSignsInMovesToRoomsAndSeesTheDashboard(FxRobot robot) throws Exception {
        requireDatabase();
        TestDb.signOut();

        robot.clickOn(robot.lookup(".text-field").queryAs(TextField.class)).write("reception");
        robot.clickOn(robot.lookup(".password-field").queryAs(PasswordField.class)).write("Reception@123");
        robot.clickOn(".btn-primary");
        WaitForAsyncUtils.waitFor(15, TimeUnit.SECONDS, () -> stage.getTitle().contains("Rahim"));
        WaitForAsyncUtils.waitForFxEvents();
        assertNotNull(stage.getScene().lookup(".stat-card"), "dashboard cards are shown after sign-in");
        save(stage, "02-dashboard.png");

        robot.clickOn("Rooms");
        WaitForAsyncUtils.waitForFxEvents();
        assertNotNull(stage.getScene().lookup(".table-view"), "rooms table is shown");
        save(stage, "03-rooms.png");

        robot.clickOn("Reservations");
        WaitForAsyncUtils.waitForFxEvents();
        assertNotNull(stage.getScene().lookup(".table-view"), "reservations table is shown");
        save(stage, "04-reservations.png");

        TestDb.signOut();
    }

    @Test
    void administratorOpensRolePermissions(FxRobot robot) throws Exception {
        requireDatabase();
        TestDb.signOut();

        robot.clickOn(robot.lookup(".text-field").queryAs(TextField.class)).write("admin");
        robot.clickOn(robot.lookup(".password-field").queryAs(PasswordField.class)).write("Admin@123");
        robot.clickOn(".btn-primary");
        WaitForAsyncUtils.waitFor(15, TimeUnit.SECONDS, () -> stage.getTitle().contains("System Administrator"));
        WaitForAsyncUtils.waitForFxEvents();

        robot.clickOn("Administration");
        WaitForAsyncUtils.waitForFxEvents();
        robot.clickOn("Role permissions");
        WaitForAsyncUtils.waitForFxEvents();
        assertNotNull(stage.getScene().lookup(".table-view"), "permissions grid is shown");
        save(stage, "05-role-permissions.png");

        TestDb.signOut();
    }

    @Test
    void wrongPasswordShowsAnInlineMessage(FxRobot robot) throws Exception {
        requireDatabase();
        TestDb.signOut();

        robot.clickOn(robot.lookup(".text-field").queryAs(TextField.class)).write("reception");
        robot.clickOn(robot.lookup(".password-field").queryAs(PasswordField.class)).write("not-the-password");
        robot.clickOn(".btn-primary");
        WaitForAsyncUtils.waitFor(15, TimeUnit.SECONDS, () -> {
            WaitForAsyncUtils.waitForFxEvents();
            return stage.getScene().getRoot().lookupAll(".status-error").stream()
                    .anyMatch(n -> n instanceof javafx.scene.control.Label l
                            && l.getText().contains("Invalid username or password"));
        });
        assertTrue(stage.getTitle().contains("Sign in"), "still on the sign-in screen");
    }

    /** Writes the current scene as a PNG so the report and the presentation can show it. */
    static void save(Stage stage, String name) throws Exception {
        Files.createDirectories(SHOTS);
        WritableImage image = WaitForAsyncUtils.asyncFx(() -> stage.getScene().snapshot(null)).get();
        int w = (int) image.getWidth();
        int h = (int) image.getHeight();
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        var reader = image.getPixelReader();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                out.setRGB(x, y, reader.getArgb(x, y));
            }
        }
        ImageIO.write(out, "png", SHOTS.resolve(name).toFile());
    }
}
