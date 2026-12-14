package art.arcane.adapt.client.fx;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxShape;
import art.arcane.adapt.client.art.ArtPreview;
import art.arcane.adapt.client.enchant.EnchantClueClient;
import art.arcane.adapt.client.food.FoodClient;
import art.arcane.adapt.client.fx.cues.SkillCues;
import art.arcane.adapt.client.glint.GlintClient;
import art.arcane.adapt.client.gravity.GravityClient;
import art.arcane.adapt.client.hold.HoldClient;
import art.arcane.adapt.client.items.ComponentTooltips;
import art.arcane.adapt.client.layer.EntityTweenClient;
import art.arcane.adapt.client.layer.LayerClient;
import art.arcane.adapt.client.layer.NameplateClient;
import art.arcane.adapt.client.marks.MarkClient;
import art.arcane.adapt.client.motion.MotionClient;
import art.arcane.adapt.client.player.ClientStateClient;
import art.arcane.adapt.client.projectile.ProjectileClient;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.client.protocol.fidelity.MotionFrame;
import art.arcane.adapt.client.screenfx.HudWidgetClient;
import art.arcane.adapt.client.screenfx.ScreenClient;
import art.arcane.adapt.client.surface.SurfaceClient;
import art.arcane.adapt.client.time.TimeClient;
import art.arcane.adapt.client.wave.WaveClient;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;

/** Shape expansion, palettes, the cue runtime and the fidelity channels' client end. */
public final class FxClient {
    private static boolean started;
    private static boolean inWorld;

    private FxClient() {
    }

    /** Called once at client construction, on every loader. */
    public static void init() {
        if (started) {
            return;
        }
        started = true;
        SkillCues.registerAll();
        FidelityClientNet.install();
        FidelityClientNet.onFx(FxFrame.Shape.class, ShapeExpander::play);
        FidelityClientNet.onFx(FxFrame.Cue.class, CueRuntime::play);
        FidelityClientNet.onFx(FxFrame.CueAttach.class, CueRuntime::attach);
        FidelityClientNet.onFx(FxFrame.CueUpdate.class, CueRuntime::update);
        FidelityClientNet.onFx(FxFrame.CueEnd.class, CueRuntime::end);
        FidelityClientNet.onFx(FxFrame.TickScale.class, TimeClient::scale);
        FidelityClientNet.onFx(FxFrame.Mark.class, MarkClient::accept);
        FidelityClientNet.onFx(FxFrame.MarkClear.class, MarkClient::accept);
        FidelityClientNet.onFx(FxFrame.Layer.class, LayerClient::accept);
        FidelityClientNet.onFx(FxFrame.LayerClear.class, LayerClient::accept);
        FidelityClientNet.onFx(FxFrame.ScreenFx.class, ScreenClient::accept);
        FidelityClientNet.onFx(FxFrame.ScreenFxStop.class, ScreenClient::accept);
        FidelityClientNet.onFx(FxFrame.BreakWave.class, WaveClient::accept);
        FidelityClientNet.onFx(FxFrame.Shock.class, WaveClient::accept);
        FidelityClientNet.onFx(FxFrame.FlyIn.class, WaveClient::accept);
        FidelityClientNet.onFx(FxFrame.EnchantClues.class, EnchantClueClient::accept);
        FidelityClientNet.onFx(FxFrame.Hud.class, HudWidgetClient::accept);
        FidelityClientNet.onFx(FxFrame.HudClear.class, HudWidgetClient::accept);
        FidelityClientNet.onFx(FxFrame.ClientState.class, (FxFrame.ClientState frame) -> {
            FoodClient.accept(frame);
            ClientStateClient.accept(frame);
        });
        FidelityClientNet.onFx(FxFrame.Glint.class, GlintClient::accept);
        FidelityClientNet.onFx(FxFrame.Nameplate.class, NameplateClient::accept);
        FidelityClientNet.onFx(FxFrame.EntityTween.class, EntityTweenClient::accept);
        FidelityClientNet.onMotion(MotionFrame.SurfaceSet.class, SurfaceClient::set);
        FidelityClientNet.onMotion(MotionFrame.SurfaceClear.class, SurfaceClient::clear);
        FidelityClientNet.onMotion(MotionFrame.HoldState.class, HoldClient::accept);
        FidelityClientNet.onMotion(MotionFrame.MotionState.class, MotionClient::receive);
        FidelityClientNet.onMotion(MotionFrame.MotionCorrect.class, MotionClient::receive);
        FidelityClientNet.onMotion(MotionFrame.MotionSeed.class, MotionClient::receive);
        FidelityClientNet.onMotion(MotionFrame.MotionImpulse.class, MotionClient::receive);
        MotionClient.install((MotionFrame.ToServer frame) -> FidelityClientNet.send(frame));
        HoldClient.sender((MotionFrame.ToServer frame) -> FidelityClientNet.send(frame));
        GravityClient.connect((MotionFrame.ToServer frame) -> FidelityClientNet.send(frame));
        ArtPreview.target(FxClient::preview);
    }

    /** Plays the cue of a move this client just predicted, on the mover, in the palette of the kernel's skill. */
    public static void predicted(FxCue cue, Id kernel, int entityId, Vec3 at) {
        if (cue == null || kernel == null || !ClientFx.inWorld()) {
            return;
        }
        int slash = kernel.path().indexOf('/');
        Id skill = slash > 0 ? Id.of(kernel.namespace(), kernel.path().substring(0, slash)) : null;
        CueRuntime.play(new FxFrame.Cue(cue.id(), skill, at, entityId, cue.args()));
    }

    /**
     * One client tick; the loaders call it at the end of each tick. Leaving a world drops surfaces, tick scales, holds,
     * marks, layers, screen effects, waves, food grants, client states, glints, nameplates and scale tweens.
     */
    public static void tick() {
        boolean now = ClientFx.inWorld();
        if (inWorld && !now) {
            SurfaceClient.reset();
            TimeClient.reset();
            HoldClient.reset();
            MarkClient.reset();
            EnchantClueClient.reset();
            LayerClient.reset();
            ScreenClient.reset();
            WaveClient.reset();
            WorldMeshes.clear();
            ProjectileClient.reset();
            HudWidgetClient.reset();
            FoodClient.reset();
            ClientStateClient.reset();
            GlintClient.reset();
            NameplateClient.reset();
            EntityTweenClient.reset();
            ComponentTooltips.reset();
        }
        inWorld = now;
        ScreenClient.veiled(now && ClientFx.veiled());
        CueRuntime.tick();
        WorldMeshes.tick();
        if (now) {
            MarkClient.tick();
            ClientStateClient.tick();
            GlintClient.tick();
            NameplateClient.tick();
            EntityTweenClient.tick();
        }
    }

    /** Drops palettes, sprite definitions and cue definitions after a resource reload. */
    public static void reload() {
        Palette.clear();
        SpriteDefinitions.clear();
        CueRuntime.reload();
    }

    private static boolean preview(ArtPreview.Request request) {
        Vec3 at = ClientFx.crosshair();
        if (at == null) {
            return false;
        }
        switch (request.kind()) {
            case CUE:
                if (!CueRuntime.known(request.id())) {
                    return false;
                }
                CueRuntime.play(new FxFrame.Cue(request.id(), null, at, FxFrame.NO_ENTITY, args(request.args())));
                return true;
            case PARTICLE:
                if (!ClientFx.particleKnown(request.id())) {
                    return false;
                }
                ShapeExpander.play(new FxFrame.Shape(null, null, at, new FxShape.Burst(ParticleSpec.of(request.id()), 12, 0.3D),
                        FxFrame.NO_COLOR, true));
                return true;
            default:
                if (request.vanilla() == null) {
                    return false;
                }
                ShapeExpander.play(new FxFrame.Shape(request.id(), null, at,
                        new FxShape.Burst(ParticleSpec.of(request.vanilla()), 12, 0.3D), FxFrame.NO_COLOR, true));
                return true;
        }
    }

    static FxArgs args(Map<String, String> values) {
        FxArgs.Builder builder = FxArgs.builder();
        int kept = 0;
        for (Map.Entry<String, String> entry : values.entrySet()) {
            String name = entry.getKey();
            String value = entry.getValue();
            if (kept >= FxArgs.MAX_ENTRIES) {
                break;
            }
            if (name == null || name.isEmpty() || name.length() > FxArgs.MAX_TEXT || value == null) {
                continue;
            }
            try {
                builder.number(name, Double.parseDouble(value));
            } catch (NumberFormatException text) {
                builder.text(name, cut(value));
            }
            kept++;
        }
        return builder.build();
    }

    private static String cut(String text) {
        if (text.length() <= FxArgs.MAX_TEXT) {
            return text;
        }
        int end = Character.isHighSurrogate(text.charAt(FxArgs.MAX_TEXT - 1)) ? FxArgs.MAX_TEXT - 1 : FxArgs.MAX_TEXT;
        return text.substring(0, end);
    }
}
