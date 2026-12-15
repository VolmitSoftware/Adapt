package art.arcane.adapt.clientui;

import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** One frame per game tick on a hidden test client. Stop waits for in-flight GPU reads. */
final class Footage {
    private static final List<CompletableFuture<JsonObject>> frames = new ArrayList<>();
    private static Path folder;
    private static int limit;

    private Footage() {}

    static void start(JsonObject input) {
        if (!MacBackground.hidden() || folder != null) {
            throw new IllegalStateException("Recording needs an idle hidden client");
        }
        Path target = Path.of(Json.string(input, "path", ""));
        if (!target.isAbsolute()) {
            throw new IllegalArgumentException("Recording needs an absolute folder path");
        }
        limit = Math.toIntExact(Json.integer(input, "ticks", 400));
        if (limit <= 0) {
            throw new IllegalArgumentException("Expected a positive recording length");
        }
        try {
            Files.createDirectory(target);
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot create take " + target, failure);
        }
        frames.clear();
        folder = target;
    }

    static void tick(Minecraft client) {
        if (folder == null || frames.size() >= limit) {
            return;
        }
        var saved = new CompletableFuture<JsonObject>();
        Path path = folder.resolve(String.format("%06d.png", frames.size()));
        frames.add(saved);
        try {
            Platform.screenshot(client, path, saved);
        } catch (RuntimeException failure) {
            saved.completeExceptionally(failure);
            limit = frames.size();
        }
    }

    static void stop(CompletableFuture<JsonObject> result) {
        if (folder == null) {
            throw new IllegalStateException("No active recording");
        }
        folder = null;
        JsonObject done = UiBridge.ok();
        done.addProperty("frames", frames.size());
        CompletableFuture.allOf(frames.toArray(CompletableFuture[]::new)).whenComplete((ignored, failure) -> {
            if (failure == null) {
                result.complete(done);
            } else {
                result.completeExceptionally(failure);
            }
        });
        frames.clear();
    }
}
