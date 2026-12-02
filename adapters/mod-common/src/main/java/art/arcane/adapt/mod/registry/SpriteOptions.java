package art.arcane.adapt.mod.registry;

import art.arcane.adapt.platform.value.Id;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

/** Options of the one registered particle type, {@code adapt:sprite}: which definition it draws, its tint, scale and seed. */
public record SpriteOptions(Identifier definition, int tint, float scale, int seed) implements ParticleOptions {
    public static final Id ID = Id.adapt("sprite");
    public static final MapCodec<SpriteOptions> CODEC = RecordCodecBuilder.mapCodec((RecordCodecBuilder.Instance<SpriteOptions> instance) -> instance.group(
            Identifier.CODEC.fieldOf("definition").forGetter(SpriteOptions::definition),
            Codec.INT.optionalFieldOf("tint", 0xFFFFFF).forGetter(SpriteOptions::tint),
            Codec.FLOAT.optionalFieldOf("scale", 1.0F).forGetter(SpriteOptions::scale),
            Codec.INT.optionalFieldOf("seed", 0).forGetter(SpriteOptions::seed)).apply(instance, SpriteOptions::new));
    public static final StreamCodec<ByteBuf, SpriteOptions> STREAM_CODEC = StreamCodec.composite(
            Identifier.STREAM_CODEC, SpriteOptions::definition,
            ByteBufCodecs.INT, SpriteOptions::tint,
            ByteBufCodecs.FLOAT, SpriteOptions::scale,
            ByteBufCodecs.INT, SpriteOptions::seed,
            SpriteOptions::new);
    public static final ParticleType<SpriteOptions> TYPE = new ParticleType<SpriteOptions>(false) {
        @Override
        public MapCodec<SpriteOptions> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<? super RegistryFriendlyByteBuf, SpriteOptions> streamCodec() {
            return STREAM_CODEC;
        }
    };

    @Override
    public ParticleType<SpriteOptions> getType() {
        return TYPE;
    }
}
