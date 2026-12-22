package art.arcane.adapt.client.wave;

import art.arcane.adapt.api.world.FlyInPath;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.client.fx.ItemFlight;
import art.arcane.adapt.client.world.ItemDraw;
import art.arcane.adapt.client.world.WorldLayers;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3f;

/** {@link WaveWorld} on the client's current level. */
final class MinecraftWaveWorld implements WaveWorld {
    private static final int ORB_COLOR = 0xB8FF4A;
    private static final int SEARCH_UP = 2;
    private static final int SEARCH_DOWN = 4;
    private static MinecraftWaveWorld current;
    private static boolean drawing;

    private final ClientLevel level;

    private MinecraftWaveWorld(ClientLevel level) {
        this.level = level;
    }

    /** The world of the current level, or null between levels. */
    static MinecraftWaveWorld current() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            current = null;
            return null;
        }
        MinecraftWaveWorld world = current;
        if (world == null || world.level != level) {
            if (!drawing) {
                drawing = true;
                WorldLayers.add((WorldLayers.Frame frame) -> ItemDraw.items(frame, ItemFlight.frame(frame.partialTick())));
            }
            ItemFlight.clear();
            world = new MinecraftWaveWorld(level);
            current = world;
        }
        return world;
    }

    Object level() {
        return level;
    }

    @Override
    public void destroyProgress(int id, int x, int y, int z, int stage) {
        level.destroyBlockProgress(id, new BlockPos(x, y, z), stage);
    }

    @Override
    public void bounce(double x, double y, double z, double strength) {
        int blockX = (int) Math.floor(x);
        int blockZ = (int) Math.floor(z);
        int top = (int) Math.floor(y) + SEARCH_UP;
        for (int blockY = top; blockY >= top - SEARCH_UP - SEARCH_DOWN; blockY--) {
            BlockState state = level.getBlockState(new BlockPos(blockX, blockY, blockZ));
            if (state.isAir()) {
                continue;
            }
            if (!level.getBlockState(new BlockPos(blockX, blockY + 1, blockZ)).isAir()) {
                return;
            }
            level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, state), x, blockY + 1.05D, z, 0.0D,
                    0.12D * Math.max(0.2D, strength), 0.0D);
            return;
        }
    }

    @Override
    public void experienceSprite(double x, double y, double z) {
        level.addParticle(new DustParticleOptions(new Vector3f(((ORB_COLOR >> 16) & 0xFF) / 255.0F, ((ORB_COLOR >> 8) & 0xFF) / 255.0F,
                (ORB_COLOR & 0xFF) / 255.0F), 0.6F), x, y, z, 0.0D, 0.0D, 0.0D);
    }

    @Override
    public void sound(Id sound, double x, double y, double z) {
        ResourceLocation key = ResourceLocation.tryBuild(sound.namespace(), sound.path());
        if (key == null) {
            return;
        }
        SoundEvent event = SoundEvent.createVariableRangeEvent(key);
        level.playLocalSound(x, y, z, event, SoundSource.PLAYERS, 1.0F, 1.0F, false);
    }

    @Override
    public void item(Object key, ItemFlight.Model model) {
        ItemFlight.show(key, model);
    }

    @Override
    public void endTick() {
        ItemFlight.tick();
    }

    @Override
    public Vec3 landing(int entityId, FlyInSpec.FlightEnd end) {
        Entity entity = level.getEntity(entityId);
        if (entity == null) {
            return null;
        }
        Minecraft minecraft = Minecraft.getInstance();
        boolean seenFromItsEyes = entity == minecraft.getCameraEntity() && minecraft.options.getCameraType().isFirstPerson();
        FlyInSpec.FlightEnd landing = end == FlyInSpec.FlightEnd.MOUTH && seenFromItsEyes ? FlyInSpec.FlightEnd.HAND : end;
        LivingEntity living = entity instanceof LivingEntity alive ? alive : null;
        double bodyYaw = living == null ? entity.getYRot() : living.yBodyRot;
        boolean leftHanded = living != null && living.getMainArm() == HumanoidArm.LEFT;
        return FlyInPath.end(landing, new Vec3(entity.getX(), entity.getY(), entity.getZ()), bodyYaw, entity.getYHeadRot(),
                entity.getEyeHeight(), entity.getBbWidth(), leftHanded);
    }
}
