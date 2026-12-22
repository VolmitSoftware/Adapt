package art.arcane.adapt.clientui;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import net.minecraft.client.Minecraft;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;

/** Reads the main render target back through a ring of mappable GPU buffers, one fenced copy per frame. */
final class FrameGrab implements Footage.FrameReader {
    // At 260 and above the client skips its frame limiter, so a tick's frames render back to back.
    private static final int UNLIMITED_FPS = 260;
    private static final long DRAIN_POLL_NANOS = TimeUnit.MILLISECONDS.toNanos(1);
    private static final long BUFFER_WAIT_NANOS = TimeUnit.SECONDS.toNanos(2);

    private final Minecraft client;
    private final RenderTarget target;
    private final int width;
    private final int height;
    private final int buffers;
    private final ArrayDeque<GpuBuffer> idle;
    private final Urgency urgency;
    private boolean closed;

    private FrameGrab(Minecraft client, RenderTarget target, int buffers) {
        this.client = client;
        this.target = target;
        this.buffers = buffers;
        width = target.width;
        height = target.height;
        idle = new ArrayDeque<>(buffers);
        long bytes = (long) width * height * GpuFormat.RGBA8_UNORM.blockSize();
        for (int index = 0; index < buffers; index++) {
            idle.add(RenderSystem.getDevice().createBuffer(() -> "Adapt footage readback", GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, bytes));
        }
        urgency = Urgency.raise();
    }

    static Footage.FrameReader open(Minecraft client, int buffers) {
        RenderTarget target = ClientGui.mainTarget(client);
        GpuTexture texture = target.getColorTexture();
        if (texture == null) {
            throw new IllegalStateException("The main render target has no color texture");
        }
        if (texture.getFormat() != GpuFormat.RGBA8_UNORM) {
            throw new IllegalStateException("The main render target is " + texture.getFormat() + ", not RGBA8_UNORM");
        }
        FrameGrab grab = new FrameGrab(client, target, buffers);
        client.getFramerateLimitTracker().setFramerateLimit(UNLIMITED_FPS);
        return grab;
    }

    @Override
    public int width() {
        return width;
    }

    @Override
    public int height() {
        return height;
    }

    @Override
    public boolean read(Consumer<ByteBuffer> sink) {
        // Under load the GPU can still hold every readback; waiting for one slows the take, repeating a frame would freeze it.
        long deadline = System.nanoTime() + BUFFER_WAIT_NANOS;
        while (idle.isEmpty() && !closed && System.nanoTime() < deadline) {
            poll();
            if (idle.isEmpty()) {
                LockSupport.parkNanos(DRAIN_POLL_NANOS);
            }
        }
        GpuTexture texture = target.getColorTexture();
        if (closed || idle.isEmpty() || texture == null || target.width != width || target.height != height) {
            return false;
        }
        GpuBuffer buffer = idle.poll();
        RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(texture, buffer, 0L, 0);
        RenderSystem.queueFencedTask(() -> {
            if (closed) {
                buffer.close();
                return;
            }
            try (GpuBufferSlice.MappedView view = buffer.map(true, false)) {
                sink.accept(view.data());
            }
            idle.add(buffer);
        });
        return true;
    }

    @Override
    public void poll() {
        RenderSystem.executePendingTasks();
    }

    @Override
    public void drain(long deadlineNanos) {
        while (idle.size() < buffers && System.nanoTime() < deadlineNanos) {
            poll();
            if (idle.size() < buffers) {
                LockSupport.parkNanos(DRAIN_POLL_NANOS);
            }
        }
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        for (GpuBuffer buffer : idle) {
            buffer.close();
        }
        idle.clear();
        client.getFramerateLimitTracker().setFramerateLimit(client.options.framerateLimit().get());
        urgency.restore();
    }
}
