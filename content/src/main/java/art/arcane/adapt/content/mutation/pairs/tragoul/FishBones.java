package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulMarrowArmor;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * TragOul leading Seaborne, second ability: once your bones run out, Marrow Armor spends raw cod or salmon instead
 * while you are in water or rain, each absorbing part of what a bone would.
 */
public final class FishBones extends PairAbility<FishBones.Config> {
  private static final List<Id> FISH = List.of(Id.minecraft("cod"), Id.minecraft("salmon"));

  public FishBones(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cod"));
    requires(TragoulMarrowArmor.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().boneShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.LOW)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || e.finalDamage() < getConfig().minimumDamage
        || getActiveLevel(player) <= 0 || MarrowSpends.level(player) <= 0 || !SeaborneWet.isWet(player)
        || !MarrowSpends.outOfBones(player) || fish(player) == null) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    PlayerRef player = use.player();
    Id fish = fish(player);
    double share = MarrowSpends.absorbShare(player) * byLevel(getConfig().boneShareByLevel, use.level());
    if (e == null || fish == null || share <= 0D) {
      return Outcome.MISSED;
    }
    if (player.gameMode() != GameMode.CREATIVE
        && player.inventory().removeSimilar(AdaptApi.platform().host().items().create(fish), 1) != 1) {
      return Outcome.MISSED;
    }
    MarrowSpends.soften(e, share);
    TragoulCues.play(this, player.location().add(0D, 1D, 0D), TragOulDeclarations.CUE_FISH_SCALES, FxArgs.EMPTY,
        FxPriority.COMBAT, player, (FxEmitter fx) -> fx
            .particle(Particles.SPLASH, 10, 0D, 0D, 0D, 0.4D, 0.05D)
            .sound(Sounds.BLOCK_BONE_BLOCK_HIT, 0.7F, 1.4F));
    return Outcome.INSTANT;
  }

  private static @Nullable Id fish(PlayerRef player) {
    for (Id fish : FISH) {
      if (player.inventory().containsAtLeast(AdaptApi.platform().host().items().create(fish), 1)) {
        return fish;
      }
    }
    return null;
  }

  @ConfigDescription("Out of bones and wet, Marrow Armor spends raw cod or salmon to soften heavy hits.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of a bone's absorption one fish gives at levels 1, 2 and 3.", impact = "Higher values make fish as good as bones.")
    double[] boneShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Smallest hit, after armor, that spends a fish.", impact = "Higher values save fish for real hits.")
    double minimumDamage = 2D;

    public Config() {
      cooldownMillisByLevel = new long[]{2_500L, 2_500L, 2_500L};
    }
  }
}
