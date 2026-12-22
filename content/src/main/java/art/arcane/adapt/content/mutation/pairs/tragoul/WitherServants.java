package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.Environment;
import org.jetbrains.annotations.Nullable;

/**
 * TragOul leading Nether, second ability: a servant raised in the Nether wears a wither skeleton skull, and each of its
 * hits leaves Wither.
 */
public final class WitherServants extends SkullServantAbility<WitherServants.Config> {
  private static final Id SKULL = Id.minecraft("wither_skeleton_skull");

  public WitherServants(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coal"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(witherTicks(level, SKULL) * 50D, 1), 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
  }

  @Override
  protected boolean ready(PlayerRef player) {
    return player.world().environment() == Environment.NETHER;
  }

  @Override
  protected @Nullable Id crown(PlayerRef player) {
    return ready(player) ? SKULL : null;
  }

  @Override
  protected Id aura() {
    return TragOulDeclarations.CUE_WITHER_SMOKE;
  }

  @Override
  protected int witherTicks(int level, Id head) {
    return byLevel(getConfig().witherTicksByLevel, level);
  }

  @ConfigDescription("A servant raised in the Nether wears a wither skeleton skull and its hits wither.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks of Wither I each hit leaves at levels 1, 2 and 3.", impact = "Higher values make the wither last longer.")
    int[] witherTicksByLevel = {40, 60, 80};

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 22_000L, 15_000L};
    }
  }
}
