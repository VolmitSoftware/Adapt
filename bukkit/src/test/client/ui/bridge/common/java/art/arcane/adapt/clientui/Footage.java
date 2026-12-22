package art.arcane.adapt.clientui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.StandardProtocolFamily;
import java.net.StandardSocketOptions;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;

/**
 * Records a take on the hidden client as fixed-step footage. After each client tick the render loop draws {@code fps/20} frames at
 * partial ticks {@code k/(fps/20)}; each frame is copied off the GPU and sent as raw RGBA to ffmpeg over a Unix socket. Loop iterations with no tick
 * owed render nothing, so the clip follows the tick clock and never the wall clock. While a take records the client runs at most
 * one tick per loop iteration, and a frame waits for a free readback or encoder buffer instead of repeating the previous one, so
 * a loaded host slows the take down rather than freezing frames in it. Frames that still had to repeat are listed by index.
 */
public final class Footage {
    private static final Logger LOGGER = LoggerFactory.getLogger("AdaptUiBridge");
    private static final String HARDWARE_ENCODER = "h264_videotoolbox";
    private static final String SOFTWARE_ENCODER = "libx264";
    private static final String BITRATE = "40M";
    private static final int MAX_SIZE = 7680;
    // Three ticks of readbacks in flight; a fence completes about one frame after its copy.
    private static final int GPU_BUFFERS = 9;
    // One second of frames off the heap: the encoder falls behind in bursts on a loaded host, and the socket writes these
    // buffers without another copy.
    private static final int SPARE_FRAMES = 60;
    private static final long PROBE_TIMEOUT_SECONDS = 10;
    private static final long DRAIN_TIMEOUT_NANOS = TimeUnit.SECONDS.toNanos(2);
    private static final long FINISH_TIMEOUT_NANOS = TimeUnit.SECONDS.toNanos(30);
    private static final long IDLE_NANOS = TimeUnit.MICROSECONDS.toNanos(200);
    private static final long BUFFER_WAIT_MILLIS = 2_000;
    // A pipe hands ffmpeg an 8 MB frame in 64 KB pieces, one writer-to-ffmpeg wakeup each; on a loaded host those wakeups
    // held the encoder below 60 fps (2026-12-18). A Unix socket with an 8 MB send buffer takes about one frame per wakeup.
    private static final int SOCKET_BUFFER = 8 << 20;
    private static final int WRITE_CHUNK = 1 << 20;
    private static final long CONNECT_TIMEOUT_NANOS = TimeUnit.SECONDS.toNanos(10);
    private static final long CONNECT_POLL_NANOS = TimeUnit.MILLISECONDS.toNanos(1);
    private static final Path SOCKET_FOLDER = Path.of("/tmp");
    private static final AtomicLong SOCKETS = new AtomicLong();
    // Frame buffers a finished writer handed back, so a take does not allocate and zero 500 MB of native memory.
    private static final ConcurrentLinkedQueue<ByteBuffer> POOL = new ConcurrentLinkedQueue<>();
    private static final Slot END = new Slot(-1L, new CompletableFuture<>());
    private static final Map<Path, String> ENCODERS = new ConcurrentHashMap<>();

    private static Take take;
    private static float partial = Float.NaN;
    private static float step = Float.NaN;

    private Footage() {
    }

    /** The partial tick forced on the frame being captured, or NaN outside a captured frame. */
    public static float partialTick() {
        return partial;
    }

    /** One frame's share of a tick while a captured frame renders, or NaN outside one. */
    public static float frameStep() {
        return step;
    }

    public static boolean capturing() {
        return take != null && !take.schedule.full();
    }

    static JsonObject start(Minecraft client, JsonObject input) {
        if (!MacBackground.hidden() || take != null) {
            throw new IllegalStateException("Recording needs an idle hidden client");
        }
        Path output = Path.of(Json.string(input, "path", ""));
        Path ffmpeg = Path.of(Json.string(input, "ffmpeg", ""));
        int fps = Math.toIntExact(Json.integer(input, "fps", 60));
        int width = Math.toIntExact(Json.integer(input, "width", 1920));
        int height = Math.toIntExact(Json.integer(input, "height", 1080));
        long ticks = Json.integer(input, "ticks", 400);
        if (!output.isAbsolute() || output.getParent() == null || !Files.isDirectory(output.getParent())) {
            throw new IllegalArgumentException("Recording needs an absolute output path in an existing folder: " + output);
        }
        if (!ffmpeg.isAbsolute() || !Files.isRegularFile(ffmpeg) || !Files.isExecutable(ffmpeg)) {
            throw new IllegalArgumentException("ffmpeg is not an executable file: " + ffmpeg);
        }
        if (!evenSize(width) || !evenSize(height)) {
            throw new IllegalArgumentException("Recording width and height must be even numbers from 2 to " + MAX_SIZE);
        }
        FrameSchedule schedule = new FrameSchedule(fps, ticks);
        Take started = new Take(schedule, output, ffmpeg, encoder(ffmpeg), fps, width, height, FrameGrab.open(client, GPU_BUFFERS));
        take = started;
        LOGGER.info("Recording {} ticks at {} fps from a {}x{} target to {}x{} with {}: {}", ticks, fps, started.grab.width(),
                started.grab.height(), width, height, started.encoder, output);
        JsonObject reply = UiBridge.ok();
        reply.addProperty("encoder", started.encoder);
        reply.addProperty("source", started.grab.width() + "x" + started.grab.height());
        return reply;
    }

    static void tick() {
        if (take != null) {
            if (take.firstTick < 0) {
                take.firstTick = UiBridge.ticks();
                // The resting hand moves within a few frames of the first kept frame, so no clip opens on a held view.
                Gameplay.view().opening(take.firstTick + take.schedule.leading());
            }
            take.schedule.tickBegan();
        }
    }

    /** Runs in place of the render loop's one renderFrame call while {@link #capturing()} is true. */
    public static void render(Runnable renderFrame) {
        Take current = take;
        if (current == null || current.schedule.full()) {
            renderFrame.run();
            return;
        }
        current.render(renderFrame);
    }

    /** Called inside a frame just before its command submit, so the copy rides in the same submission. */
    public static void beforeSubmit() {
        if (take != null) {
            take.read();
        }
    }

    /**
     * Ends the capture on the bridge tick {@code tick} (the counter {@code state.ticks} reads), so the clip stops on a
     * planned tick instead of whenever record-stop arrives. Replies with the capture tick the take now ends on.
     */
    static JsonObject until(long tick) {
        Take current = take;
        if (current == null || current.firstTick < 0) {
            throw new IllegalStateException("No recording has captured a tick yet");
        }
        current.schedule.limit(tick - current.firstTick - current.schedule.leading() + 1);
        Gameplay.view().closing(tick);
        JsonObject reply = UiBridge.ok();
        reply.addProperty("ticks", current.schedule.ticksLimit());
        return reply;
    }

    static JsonObject describe() {
        JsonObject capture = new JsonObject();
        capture.addProperty("active", take != null);
        capture.addProperty("frames", take == null ? 0 : take.schedule.frames());
        capture.addProperty("dropped", take == null ? 0 : take.schedule.dropped());
        capture.addProperty("full", take != null && take.schedule.full());
        return capture;
    }

    static void stop(CompletableFuture<JsonObject> result) {
        Take current = take;
        if (current == null) {
            throw new IllegalStateException("No active recording");
        }
        take = null;
        Gameplay.view().closing(Double.POSITIVE_INFINITY);
        JsonObject reply = current.finish();
        daemon("Adapt footage finish", () -> {
            try {
                current.await();
                result.complete(reply);
            } catch (RuntimeException failure) {
                result.completeExceptionally(failure);
            }
        }).start();
    }

    private static Thread daemon(String name, Runnable body) {
        Thread thread = new Thread(body, name);
        thread.setDaemon(true);
        return thread;
    }

    private static boolean evenSize(int value) {
        return value >= 2 && value <= MAX_SIZE && value % 2 == 0;
    }

    private static ByteBuffer frameBuffer(int bytes) {
        ByteBuffer pooled;
        while ((pooled = POOL.poll()) != null) {
            if (pooled.capacity() == bytes) {
                return pooled;
            }
        }
        return ByteBuffer.allocateDirect(bytes);
    }

    private static String encoder(Path ffmpeg) {
        return ENCODERS.computeIfAbsent(ffmpeg, Footage::probeEncoder);
    }

    private static String probeEncoder(Path ffmpeg) {
        try {
            Process probe = new ProcessBuilder(ffmpeg.toString(), "-hide_banner", "-encoders").redirectErrorStream(true).start();
            String listing = new String(probe.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (!probe.waitFor(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                probe.destroyForcibly();
                throw new IllegalStateException("Listing the encoders of " + ffmpeg + " took longer than " + PROBE_TIMEOUT_SECONDS + " s");
            }
            return listing.contains(" " + HARDWARE_ENCODER + " ") ? HARDWARE_ENCODER : SOFTWARE_ENCODER;
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot list the encoders of " + ffmpeg + ": " + failure.getMessage(), failure);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while listing the encoders of " + ffmpeg, interrupted);
        }
    }

    /** One frame of the take by its index; the data completes with the pixels, or null to repeat the previous frame. */
    private record Slot(long index, CompletableFuture<ByteBuffer> data) {
    }

    /** Copies the render target into a readback buffer; the sink runs on the render thread once the GPU finished the copy. */
    interface FrameReader {
        int width();

        int height();

        /** False when no readback buffer came free in time or the target changed size; the caller repeats the previous frame. */
        boolean read(Consumer<ByteBuffer> sink);

        void poll();

        /** Runs finished readbacks until none is in flight or the deadline passes. */
        void drain(long deadlineNanos);

        void close();
    }

    private static final class Take {
        private final FrameSchedule schedule;
        private final Path output;
        private final Path log;
        private final String encoder;
        private final int fps;
        private final int width;
        private final int height;
        private final FrameReader grab;
        private final int frameBytes;
        private final ArrayBlockingQueue<ByteBuffer> spare = new ArrayBlockingQueue<>(SPARE_FRAMES + 1);
        private final LinkedBlockingQueue<Slot> slots = new LinkedBlockingQueue<>();
        private final List<Slot> outstanding = new ArrayList<>();
        private final List<Long> repeats = new ArrayList<>();
        private final Path socket;
        private final ServerSocketChannel server;
        private final Process process;
        private final Thread writer;
        private Slot pending;
        private volatile long written;
        private long firstTick = -1;
        private volatile IOException writeFailure;

        private Take(FrameSchedule schedule, Path output, Path ffmpeg, String encoder, int fps, int width, int height, FrameReader grab) {
            this.schedule = schedule;
            this.output = output;
            this.encoder = encoder;
            this.fps = fps;
            this.width = width;
            this.height = height;
            this.grab = grab;
            log = output.resolveSibling(output.getFileName() + ".log");
            socket = SOCKET_FOLDER.resolve("adapt-footage-" + ProcessHandle.current().pid() + "-" + SOCKETS.incrementAndGet() + ".sock");
            ServerSocketChannel listening = null;
            try {
                if (grab.width() < width || grab.height() < height) {
                    throw new IllegalStateException("The render target is " + grab.width() + "x" + grab.height() + ", smaller than the requested "
                            + width + "x" + height);
                }
                frameBytes = Math.multiplyExact(Math.multiplyExact(grab.width(), grab.height()), 4);
                for (int index = 0; index < SPARE_FRAMES; index++) {
                    spare.add(frameBuffer(frameBytes));
                }
                Files.deleteIfExists(socket);
                listening = ServerSocketChannel.open(StandardProtocolFamily.UNIX);
                listening.bind(UnixDomainSocketAddress.of(socket));
                listening.configureBlocking(false);
                process = new ProcessBuilder(command(ffmpeg)).redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(log.toFile()).start();
                process.getOutputStream().close();
            } catch (IOException failure) {
                abandon(listening);
                throw new IllegalStateException("Cannot start " + ffmpeg + ": " + failure.getMessage(), failure);
            } catch (RuntimeException failure) {
                abandon(listening);
                throw failure;
            }
            server = listening;
            writer = daemon("Adapt footage writer", this::write);
            writer.start();
        }

        private List<String> command(Path ffmpeg) {
            return List.of(ffmpeg.toString(), "-hide_banner", "-nostats", "-nostdin", "-y", "-f", "rawvideo", "-pix_fmt", "rgba", "-s",
                    grab.width() + "x" + grab.height(), "-r", Integer.toString(fps), "-i", "unix:" + socket, "-vf", filter(), "-c:v", encoder,
                    "-b:v", BITRATE, "-pix_fmt", "yuv420p", "-r", Integer.toString(fps), output.toString());
        }

        /** Rows arrive bottom-up. A HiDPI or odd-sized target is cropped to the output aspect and scaled down. */
        private String filter() {
            int sourceWidth = grab.width();
            int sourceHeight = grab.height();
            if (sourceWidth == width && sourceHeight == height) {
                return "vflip";
            }
            long wide = (long) sourceWidth * height;
            long tall = (long) sourceHeight * width;
            int cropWidth = wide > tall ? (int) (tall / height) / 2 * 2 : sourceWidth;
            int cropHeight = wide > tall ? sourceHeight : (int) (wide / width) / 2 * 2;
            return "vflip,crop=" + cropWidth + ":" + cropHeight + ",scale=" + width + ":" + height + ":flags=lanczos";
        }

        private void render(Runnable renderFrame) {
            FrameSchedule.Plan plan = schedule.plan();
            if (plan == null) {
                grab.poll();
                LockSupport.parkNanos(IDLE_NANOS);
                return;
            }
            for (int index = 0; index < plan.duplicates(); index++) {
                long missed = plan.index(0) - plan.duplicates() + index;
                repeats.add(missed);
                slots.add(new Slot(missed, CompletableFuture.completedFuture(null)));
            }
            for (int k = 0; k < plan.perTick(); k++) {
                Slot frame = new Slot(plan.index(k), new CompletableFuture<>());
                pending = frame;
                partial = plan.partial(k);
                step = plan.step();
                try {
                    renderFrame.run();
                } finally {
                    partial = Float.NaN;
                    step = Float.NaN;
                    if (pending != null) {
                        pending = null;
                        repeat(frame);
                    }
                }
                slots.add(frame);
            }
        }

        private void read() {
            Slot frame = pending;
            if (frame == null) {
                return;
            }
            pending = null;
            outstanding.add(frame);
            if (!grab.read(data -> fill(frame, data))) {
                outstanding.remove(frame);
                repeat(frame);
            }
        }

        private void fill(Slot frame, ByteBuffer data) {
            outstanding.remove(frame);
            if (frame.data().isDone()) {
                return;
            }
            ByteBuffer bytes;
            try {
                // The writer hands a buffer back after each frame it writes; waiting here slows the take instead of freezing a frame.
                bytes = spare.poll(BUFFER_WAIT_MILLIS, TimeUnit.MILLISECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                bytes = null;
            }
            if (bytes == null) {
                repeat(frame);
                return;
            }
            bytes.put(0, data, 0, frameBytes);
            frame.data().complete(bytes);
        }

        private void repeat(Slot frame) {
            schedule.duplicated(1);
            repeats.add(frame.index());
            frame.data().complete(null);
        }

        /** Render thread: settles every frame, frees the GPU side and hands the stream end to the writer. */
        private JsonObject finish() {
            grab.drain(System.nanoTime() + DRAIN_TIMEOUT_NANOS);
            grab.close();
            for (Slot frame : List.copyOf(outstanding)) {
                repeat(frame);
            }
            outstanding.clear();
            slots.add(END);
            JsonObject reply = UiBridge.ok();
            reply.addProperty("frames", schedule.frames());
            reply.addProperty("ticks", schedule.ticks());
            reply.addProperty("firstTick", firstTick < 0 ? firstTick : firstTick + schedule.leading());
            reply.addProperty("dropped", schedule.dropped());
            JsonArray repeated = new JsonArray();
            repeats.stream().sorted().forEach(repeated::add);
            reply.add("repeats", repeated);
            reply.addProperty("fps", fps);
            reply.addProperty("width", width);
            reply.addProperty("height", height);
            reply.addProperty("path", output.toString());
            reply.addProperty("encoder", encoder);
            return reply;
        }

        private void await() {
            long deadline = System.nanoTime() + FINISH_TIMEOUT_NANOS;
            try {
                writer.join(Math.max(1, TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime())));
                if (!process.waitFor(Math.max(1, deadline - System.nanoTime()), TimeUnit.NANOSECONDS)) {
                    process.destroyForcibly();
                    throw new IllegalStateException("ffmpeg did not finish " + output + " within 30 s; see " + log);
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                process.destroyForcibly();
                throw new IllegalStateException("Interrupted while finishing " + output, interrupted);
            }
            if (writeFailure != null) {
                throw new IllegalStateException("Writing frames to ffmpeg failed: " + writeFailure + "; see " + log, writeFailure);
            }
            if (process.exitValue() != 0) {
                throw new IllegalStateException("ffmpeg exited with code " + process.exitValue() + " for " + output + "; see " + log);
            }
            if (written != schedule.frames()) {
                throw new IllegalStateException("Wrote " + written + " frames to " + output + " but the take holds " + schedule.frames());
            }
            LOGGER.info("Recorded {} frames over {} ticks, {} repeated: {}", written, schedule.ticks(), schedule.dropped(), output);
        }

        /** Writes slots in frame order; a repeat writes the previous frame again, or black before the first one. */
        private void write() {
            ByteBuffer last = null;
            Urgency.raiseWorker();
            try (ServerSocketChannel listening = server; SocketChannel stream = connect(listening)) {
                Files.deleteIfExists(socket);
                stream.setOption(StandardSocketOptions.SO_SNDBUF, SOCKET_BUFFER);
                while (true) {
                    Slot slot = slots.take();
                    if (slot == END) {
                        return;
                    }
                    ByteBuffer frame = slot.data().join();
                    if (frame == null) {
                        if (last == null) {
                            last = ByteBuffer.allocateDirect(frameBytes);
                        }
                        send(stream, last);
                    } else {
                        send(stream, frame);
                        if (last != null) {
                            spare.offer(last);
                        }
                        last = frame;
                    }
                    written++;
                }
            } catch (IOException failure) {
                writeFailure = failure;
                drainAfterFailure();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } finally {
                if (last != null) {
                    POOL.add(last);
                }
                ByteBuffer unused;
                while ((unused = spare.poll()) != null) {
                    POOL.add(unused);
                }
                try {
                    Files.deleteIfExists(socket);
                } catch (IOException ignored) {
                    // A leftover socket file in /tmp is harmless; the next take with this name deletes it first.
                }
            }
        }

        /** Waits for ffmpeg to open the socket it reads the frames from. */
        private SocketChannel connect(ServerSocketChannel listening) throws IOException {
            long deadline = System.nanoTime() + CONNECT_TIMEOUT_NANOS;
            while (true) {
                SocketChannel accepted = listening.accept();
                if (accepted != null) {
                    accepted.configureBlocking(true);
                    return accepted;
                }
                if (!process.isAlive()) {
                    throw new IOException("ffmpeg exited with code " + process.exitValue() + " before it opened " + socket);
                }
                if (System.nanoTime() > deadline) {
                    throw new IOException("ffmpeg did not open " + socket + " within 10 s");
                }
                LockSupport.parkNanos(CONNECT_POLL_NANOS);
            }
        }

        private static void send(SocketChannel stream, ByteBuffer frame) throws IOException {
            frame.clear();
            long deadline = System.nanoTime() + DRAIN_TIMEOUT_NANOS;
            while (frame.position() < frame.capacity()) {
                // Large concurrent writes can exhaust the macOS socket buffers. Resume at the first unsent byte.
                frame.limit(Math.min(frame.capacity(), frame.position() + WRITE_CHUNK));
                try {
                    stream.write(frame);
                } catch (IOException failure) {
                    if (!"No buffer space available".equals(failure.getMessage()) || !stream.isOpen()
                            || System.nanoTime() >= deadline) {
                        throw failure;
                    }
                    LockSupport.parkNanos(CONNECT_POLL_NANOS);
                }
            }
        }

        private void abandon(ServerSocketChannel listening) {
            grab.close();
            try {
                if (listening != null) {
                    listening.close();
                }
                Files.deleteIfExists(socket);
            } catch (IOException ignored) {
                // The take failed to start; a stale socket file is deleted by the next take that uses its name.
            }
        }

        /** Keeps returning buffers after ffmpeg broke the pipe so the render thread never waits on a dead writer. */
        private void drainAfterFailure() {
            try {
                while (true) {
                    Slot slot = slots.take();
                    if (slot == END) {
                        return;
                    }
                    ByteBuffer frame = slot.data().join();
                    if (frame != null) {
                        spare.offer(frame);
                    }
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
