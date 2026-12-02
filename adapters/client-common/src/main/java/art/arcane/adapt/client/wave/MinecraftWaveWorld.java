package art.arcane.adapt.client.wave;

import art.arcane.adapt.platform.value.Id;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

/** {@link WaveWorld} on the client's current level. */
final class MinecraftWaveWorld implements WaveWorld {
    private static final int ORB_COLOR = 0xB8FF4A;
    private static final int SEARCH_UP = 2;
    private static final int SEARCH_DOWN = 4;
    private static MinecraftWaveWorld current;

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
    public void itemSprite(Id item, double x, double y, double z) {
        Item value = BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath(item.namespace(), item.path()));
        if (value == null || value == Items.AIR) {
            return;
        }
        level.addParticle(new ItemParticleOption(ParticleTypes.ITEM, value), x, y, z, 0.0D, 0.0D, 0.0D);
    }

    @Override
    public void experienceSprite(double x, double y, double z) {
        level.addParticle(new DustParticleOptions(ORB_COLOR, 0.6F), x, y, z, 0.0D, 0.0D, 0.0D);
    }

    @Override
    public void sound(Id sound, double x, double y, double z) {
        SoundEvent event = SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath(sound.namespace(),
                sound.path()));
        level.playLocalSound(x, y, z, event, SoundSource.PLAYERS, 1.0F, 1.0F, false);
    }

    @Override
    public double[] entityPosition(int entityId) {
        Entity entity = level.getEntity(entityId);
        return entity == null ? null : new double[]{entity.getX(), entity.getEyeY() - 0.4D, entity.getZ()};
    }
}
