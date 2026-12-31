package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Set;

/** TragOul leading Herbalism, third ability: standing in crops or a berry bush, Thorns hits back harder. */
public final class BriarBlood extends PairAbility<BriarBlood.Config> {
  private static final Set<Id> FIELD = Set.of(Id.minecraft("wheat"), Id.minecraft("carrots"), Id.minecraft("potatoes"),
      Id.minecraft("beetroots"), Id.minecraft("nether_wart"), Id.minecraft("sweet_berry_bush"),
      Id.minecraft("melon_stem"), Id.minecraft("pumpkin_stem"), Id.minecraft("torchflower_crop"),
      Id.minecraft("pitcher_crop"));

  public BriarBlood(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sweet_berries"));
    requires(CrimsonTide.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().multiplierByLevel, level), 1), 1);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0 || !inField(player)) {
      return;
    }
    LivingRef attacker = ThornsHits.attacker(e);
    if (attacker != null && ThornsHits.thorns(player) > 0D) {
      fire(player, attacker, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef attacker = use.target();
    if (attacker == null || !attacker.isValid() || attacker.isDead() || !canDamageTarget(player, attacker)) {
      return Outcome.MISSED;
    }
    double extra = ThornsHits.thorns(player) * (byLevel(getConfig().multiplierByLevel, use.level()) - 1D);
    ThornsHits.strike(this, player, attacker, extra);
    Loc hit = attacker.location().add(0, attacker.height() * 0.5D, 0);
    TragoulCues.play(this, hit, TragOulDeclarations.CUE_BRIAR_THORNS,
        TragoulCues.toward(hit, player.location().add(0, 1D, 0)).build(), FxPriority.COMBAT, player,
        (FxEmitter fx) -> fx.burst(Particles.CRIT, 6, 0.3D));
    return extra > 0D ? Outcome.INSTANT : Outcome.MISSED;
  }

  private static boolean inField(PlayerRef player) {
    Loc feet = player.location().add(0D, 0.1D, 0D);
    for (int x = -2; x <= 2; x++) {
      for (int z = -2; z <= 2; z++) {
        Loc near = feet.add(x, 0D, z);
        if (AdaptApi.scheduler().owns(near) && player.world().isChunkLoaded(near.blockX() >> 4, near.blockZ() >> 4)
            && FIELD.contains(player.world().blockAt(near).type())) {
          return true;
        }
      }
    }
    return false;
  }

  @ConfigDescription("Crops and berry bushes within two blocks amplify your Thorns damage. Guard the edge of a field without trampling it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Thorns damage in your field, as a multiple of Crimson Tide's Thorns, at levels 1, 2 and 3.", impact = "Higher values make your field more dangerous to fight in.")
    double[] multiplierByLevel = {1.5D, 2D, 2.5D};

    public Config() {
      cooldownMillisByLevel = new long[]{1_000L, 1_000L, 1_000L};
    }
  }
}
