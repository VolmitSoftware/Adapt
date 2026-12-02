package art.arcane.adapt.client.marks;

import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.client.ui.UiCamera;
import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.client.ui.UiEntityPose;
import art.arcane.adapt.client.ui.UiProjection;
import art.arcane.adapt.client.ui.UiScreenPoint;
import art.arcane.adapt.client.ui.UiWorld;

import java.util.List;

/** Draws the HUD side of marks: floating text, health bars with a notch, screen-edge pointers and the compass strip. */
public final class MarkHud {
    static final int EDGE_MARGIN = 12;
    static final int COMPASS_HALF_WIDTH = 90;
    static final double COMPASS_SPAN_DEGREES = 90.0D;
    static final int BAR_WIDTH = 30;
    static final int BAR_HEIGHT = 3;
    private static final double TEXT_CLEARANCE = 0.5D;
    private static final double BAR_CLEARANCE = 0.35D;
    private static final int COMPASS_TOP = 4;
    private static final int STRIP_COLOR = 0x80000000;
    private static final int BAR_BACK = 0xC0101010;
    private static final int NOTCH_COLOR = 0xFFFFFFFF;
    private static final int OVERFULL_COLOR = 0xFFE8C15A;

    private MarkHud() {
    }

    public static void render(UiDraw draw, UiWorld world, float partialTick) {
        List<ClientMark> marks = MarkClient.visible();
        if (marks.isEmpty() || world == null) {
            return;
        }
        UiCamera camera = world.camera(partialTick);
        if (camera == null) {
            return;
        }
        boolean strip = false;
        for (ClientMark mark : marks) {
            FxFrame.Mark frame = mark.frame();
            switch (frame.kind()) {
                case TEXT -> text(draw, world, camera, frame, mark.argb(), partialTick);
                case HEALTH_BAR -> bar(draw, world, camera, frame, mark.argb(), partialTick);
                case EDGE -> edge(draw, camera, frame, mark.argb());
                case COMPASS -> {
                    if (!strip) {
                        draw.fill(draw.width() / 2 - COMPASS_HALF_WIDTH, COMPASS_TOP, draw.width() / 2 + COMPASS_HALF_WIDTH,
                            COMPASS_TOP + 7, STRIP_COLOR);
                        strip = true;
                    }
                    compass(draw, camera, frame, mark.argb());
                }
                default -> {
                }
            }
        }
    }

    private static void text(UiDraw draw, UiWorld world, UiCamera camera, FxFrame.Mark frame, int argb,
                             float partialTick) {
        String text = frame.text();
        if (text == null || text.isEmpty()) {
            return;
        }
        double[] anchor = anchor(world, frame, partialTick, TEXT_CLEARANCE);
        if (anchor == null) {
            return;
        }
        UiScreenPoint point = UiProjection.project(camera, anchor[0], anchor[1], anchor[2], draw.width(), draw.height());
        if (!onScreen(point, draw)) {
            return;
        }
        String[] lines = text.split("\n");
        int color = argb | 0xFF000000;
        int top = (int) Math.round(point.y()) - (lines.length * draw.lineHeight());
        for (int index = 0; index < lines.length; index++) {
            draw.centeredText(lines[index], (int) Math.round(point.x()), top + (index * draw.lineHeight()), color, true);
        }
    }

    private static void bar(UiDraw draw, UiWorld world, UiCamera camera, FxFrame.Mark frame, int argb,
                            float partialTick) {
        boolean result = frame.entityId() == FxFrame.NO_ENTITY;
        float[] health = result ? new float[]{frame.value(), 1.0F} : world.health(frame.entityId());
        double[] anchor = result ? new double[]{frame.a().x(), frame.a().y(), frame.a().z()}
                : anchor(world, frame, partialTick, BAR_CLEARANCE);
        if (health == null || anchor == null || health[1] <= 0.0F) {
            return;
        }
        UiScreenPoint point = UiProjection.project(camera, anchor[0], anchor[1], anchor[2], draw.width(), draw.height());
        if (!onScreen(point, draw)) {
            return;
        }
        int left = (int) Math.round(point.x()) - (BAR_WIDTH / 2);
        int top = (int) Math.round(point.y()) - BAR_HEIGHT;
        double share = Math.max(0.0D, Math.min(1.0D, health[0] / (double) health[1]));
        draw.fill(left - 1, top - 1, left + BAR_WIDTH + 1, top + BAR_HEIGHT + 1, BAR_BACK);
        draw.fill(left, top, left + (int) Math.round(BAR_WIDTH * share), top + BAR_HEIGHT, argb | 0xFF000000);
        if (result && frame.value() > 1.0F) {
            int over = (int) Math.round(BAR_WIDTH * Math.min(1.0D, frame.value() - 1.0D));
            int right = left + BAR_WIDTH;
            draw.fill(right, top - 1, right + over + 1, top + BAR_HEIGHT + 1, BAR_BACK);
            draw.fill(right, top, right + over, top + BAR_HEIGHT, OVERFULL_COLOR);
        }
        if (!result) {
            int notch = left + (int) Math.round(BAR_WIDTH * Math.max(0.0D, Math.min(1.0D, frame.value())));
            draw.fill(notch, top - 2, notch + 1, top + BAR_HEIGHT + 2, NOTCH_COLOR);
        }
    }

    private static void edge(UiDraw draw, UiCamera camera, FxFrame.Mark frame, int argb) {
        double[] at = edgePoint(camera, frame.a().x(), frame.a().y(), frame.a().z(), draw.width(), draw.height());
        int x = (int) Math.round(at[0]);
        int y = (int) Math.round(at[1]);
        draw.fill(x - 3, y - 3, x + 4, y + 4, 0xC0000000);
        draw.fill(x - 2, y - 2, x + 3, y + 3, argb | 0xFF000000);
    }

    private static void compass(UiDraw draw, UiCamera camera, FxFrame.Mark frame, int argb) {
        double offset = compassOffset(camera, frame.a().x(), frame.a().z());
        int x = draw.width() / 2 + (int) Math.round(offset);
        draw.fill(x - 1, COMPASS_TOP, x + 2, COMPASS_TOP + 7, argb | 0xFF000000);
    }

    /** Where an EDGE pointer sits: the projected point when it is on screen, else clamped to the edge it lies past. */
    static double[] edgePoint(UiCamera camera, double x, double y, double z, int width, int height) {
        UiScreenPoint point = UiProjection.project(camera, x, y, z, width, height);
        double minX = EDGE_MARGIN;
        double minY = EDGE_MARGIN;
        double maxX = width - EDGE_MARGIN;
        double maxY = height - EDGE_MARGIN;
        if (point != null && point.x() >= minX && point.x() <= maxX && point.y() >= minY && point.y() <= maxY) {
            return new double[]{point.x(), point.y()};
        }
        double bearing = Math.toRadians(relativeYaw(camera, x, z));
        double dx = Math.sin(bearing);
        double dy = -Math.cos(bearing);
        double centerX = width / 2.0D;
        double centerY = height / 2.0D;
        double scale = Math.min(Math.abs(dx) < 1.0E-6D ? Double.MAX_VALUE : (maxX - centerX) / Math.abs(dx),
            Math.abs(dy) < 1.0E-6D ? Double.MAX_VALUE : (maxY - centerY) / Math.abs(dy));
        return new double[]{centerX + (dx * scale), centerY + (dy * scale)};
    }

    /** Pixels right of the strip's centre for a target; clamped to the strip's ends. */
    static double compassOffset(UiCamera camera, double x, double z) {
        double relative = relativeYaw(camera, x, z);
        double clamped = Math.max(-COMPASS_SPAN_DEGREES, Math.min(COMPASS_SPAN_DEGREES, relative));
        return clamped / COMPASS_SPAN_DEGREES * COMPASS_HALF_WIDTH;
    }

    /** Degrees the target lies right of where the camera faces, from -180 to 180. */
    static double relativeYaw(UiCamera camera, double x, double z) {
        double toward = Math.toDegrees(Math.atan2(-(x - camera.x()), z - camera.z()));
        return Math.IEEEremainder(toward - camera.yaw(), 360.0D);
    }

    private static double[] anchor(UiWorld world, FxFrame.Mark frame, float partialTick, double clearance) {
        if (frame.entityId() == FxFrame.NO_ENTITY) {
            return new double[]{frame.a().x(), frame.a().y(), frame.a().z()};
        }
        UiEntityPose pose = world.entity(frame.entityId(), partialTick);
        return pose == null ? null : new double[]{pose.x(), pose.y() + pose.height() + clearance, pose.z()};
    }

    private static boolean onScreen(UiScreenPoint point, UiDraw draw) {
        return point != null && point.x() >= 0.0D && point.y() >= 0.0D && point.x() <= draw.width()
            && point.y() <= draw.height();
    }
}
