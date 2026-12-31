package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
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
import art.arcane.adapt.content.adaptation.tragoul.TragoulDrain;
import art.arcane.adapt.content.adaptation.tragoul.TragoulMarrow;
import art.arcane.adapt.content.adaptation.tragoul.TragoulMarrowArmor;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * TragOul leading Seaborne, second ability: while you are in water or rain, a raw cod or salmon is eaten in place of
 * the bone Marrow Armor (or Deathless) spends to soften a hit. The parent's soften lands as it would, then the fish is
 * taken and the bone put back.
 */
public final class FishBones extends PairAbility<FishBones.Config> {
  private static final List<Id> FISH = List.of(Id.minecraft("cod"), Id.minecraft("salmon"));

  private final MarrowSpends spends = new MarrowSpends();

  public FishBones(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cod"));
    requires(TragoulMarrowArmor.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration((double) cooldownMillis(level), 1), 1);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0 && MarrowSpends.level(player) > 0) {
      spends.before(player, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && spends.after(player, e) > 0D && SeaborneWet.isWet(player)
        && player.gameMode() != GameMode.CREATIVE && fish(player) != null) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    spends.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Id fish = fish(player);
    if (fish == null || player.inventory().removeSimilar(AdaptApi.platform().host().items().create(fish), 1) != 1) {
      return Outcome.MISSED;
    }
    // The bone goes back a tick later, so other readers of this hit still see it spent.
    AdaptApi.scheduler().runEntity(player,
        () -> TragoulMarrow.giveBones(player, AdaptApi.platform().host().items().create(MarrowSpends.BONE), 1), 1L);
    EntityDamageEvent hit = context(EntityDamageEvent.class);
    LivingRef attacker = hit == null ? null : TragoulDrain.resolveAttacker(hit);
    FxArgs args = TragoulCues.hitSide(FxArgs.builder().id("fish", fish), player.location(), attacker).build();
    ParticleSpec scraps = Particles.itemCrack(AdaptApi.platform().host().items().create(fish));
    TragoulCues.play(this, player, TragOulDeclarations.CUE_FISH_SCALES, args, FxPriority.COMBAT, player, (FxEmitter fx) -> fx
        .particle(Particles.SPLASH, 10, 0D, 1D, 0D, 0.4D, 0.05D)
        .particle(scraps, 3, 0D, 1.2D, 0D, 0.2D, 0.05D)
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

  @ConfigDescription("Wet, a raw fish is spent in place of the bone Marrow Armor uses.")
  public static class Config extends PairAbility.Config {
    public Config() {
      cooldownMillisByLevel = new long[]{3000L, 2000L, 1250L};
    }
  }
}
