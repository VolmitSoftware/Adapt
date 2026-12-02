package art.arcane.adapt.client.fx;

import art.arcane.adapt.mod.registry.SpriteOptions;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/** The particle behind {@code adapt:sprite}: a definition's frames over its lifetime, its size curve, motion and tint. */
public final class SpriteParticle extends SingleQuadParticle {
    private static final int FULL_BRIGHT = 0xF000F0;
    private final SpriteSet sprites;
    private final SpriteDefinitions.Definition definition;
    private final int total;
    private final float scale;

    private SpriteParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz, SpriteSet sprites,
                           SpriteDefinitions.Definition definition, int total, SpriteOptions options) {
        super(level, x, y, z, vx, vy, vz, sprites.first());
        this.sprites = sprites;
        this.definition = definition;
        this.total = total;
        this.scale = options.scale();
        this.xd = vx;
        this.yd = vy;
        this.zd = vz;
        this.lifetime = definition.lifetime();
        this.hasPhysics = !definition.motion().equals("decal") && !definition.motion().equals("glint");
        motion(definition.motion());
        int tint = definition.tint().equals("none") ? 0xFFFFFF : options.tint();
        setColor(((tint >> 16) & 0xFF) / 255.0F, ((tint >> 8) & 0xFF) / 255.0F, (tint & 0xFF) / 255.0F);
        frame();
    }

    private void motion(String preset) {
        switch (preset) {
            case "fall" -> {
                gravity = 0.6F;
                friction = 0.96F;
            }
            case "rise" -> {
                gravity = -0.04F;
                friction = 0.9F;
            }
            case "spark" -> {
                gravity = 0.3F;
                friction = 0.85F;
            }
            case "glint", "decal" -> {
                gravity = 0.0F;
                friction = 0.0F;
                xd = 0.0D;
                yd = 0.0D;
                zd = 0.0D;
            }
            case "ribbon" -> {
                gravity = 0.0F;
                friction = 0.6F;
            }
            default -> {
                gravity = 0.0F;
                friction = 0.9F;
            }
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (!removed) {
            frame();
        }
    }

    private void frame() {
        int step = definition.count() <= 1 ? 0 : Math.min(definition.count() - 1, age * definition.count() / Math.max(1, lifetime));
        int index = Math.min(total - 1, definition.first() + step);
        setSprite(total <= 1 ? sprites.first() : sprites.get(index, total - 1));
    }

    @Override
    public float getQuadSize(float partialTick) {
        float progress = Mth.clamp((age + partialTick) / Math.max(1, lifetime), 0.0F, 1.0F);
        float cap = definition.motion().equals("decal") ? SpriteDefinitions.MAX_DECAL_SIZE : SpriteDefinitions.MAX_SIZE;
        float size = Math.min(cap, Mth.lerp(progress, definition.sizeStart(), definition.sizeEnd()) * scale);
        return size * ClientFx.eyeShrink(x, y, z, size, partialTick);
    }

    @Override
    protected int getLightCoords(float partialTick) {
        return definition.emissive() ? FULL_BRIGHT : super.getLightCoords(partialTick);
    }

    @Override
    protected Layer getLayer() {
        return Layer.TRANSLUCENT;
    }

    /** The provider each loader registers for {@code adapt:sprite} with the sprite set of {@code particles/sprite.json}. */
    public static final class Provider implements ParticleProvider<SpriteOptions> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
            SpriteDefinitions.enable();
        }

        @Override
        public Particle createParticle(SpriteOptions options, ClientLevel level, double x, double y, double z, double vx, double vy,
                                       double vz, RandomSource random) {
            SpriteDefinitions.Definition definition = SpriteDefinitions.definition(Id.of(options.definition().getNamespace(),
                    options.definition().getPath()));
            int total = SpriteDefinitions.total();
            if (definition == null || total <= 0) {
                return null;
            }
            return new SpriteParticle(level, x, y, z, vx, vy, vz, sprites, definition, total, options);
        }
    }
}
