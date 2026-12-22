package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulBoneHarvest;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** A pickaxe kill can raise a fallen undead as a temporary servant and leave an extra Bone Harvest globe. */
public final class GraveRobber extends PairAbility<GraveRobber.Config> {
  private final Map<UUID, Set<UUID>> raised = playerState();

  public GraveRobber(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_meal"));
    requires(TragoulBoneHarvest.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().durationTicksByLevel, level) / 20, 2);
    statLore(v, byLevel(getConfig().capByLevel, level), 3);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    LivingRef victim = e.entity();
    if (killer == null || victim instanceof PlayerRef || !victim.has(EntityTrait.UNDEAD)
        || TragoulSkeletalServant.isServant(victim) || GolemKillCredit.isGolemKill(victim)
        || !ItemKinds.isPickaxe(killer.inventory().mainHand())
        || getActiveLevel(killer) <= 0 || Mutations.farmed(killer, victim) || !canPVE(killer, victim)) {
      return;
    }
    fire(killer, victim, victim.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc at = use.at();
    PlayerRef player = use.player();
    TragoulBoneHarvest harvest = PairAbility.owned(TragoulBoneHarvest.ID, TragoulBoneHarvest.class);
    int harvestLevel = PickaxeSignals.level(TragoulBoneHarvest.ID, player);
    if (at == null || harvest == null || harvestLevel <= 0) {
      return Outcome.MISSED;
    }
    boolean summoned = raise(player, at, use.level());
    if (ThreadLocalRandom.current().nextDouble() < byLevel(getConfig().chanceByLevel, use.level())) {
      harvest.dropGlobe(player, at, false, harvestLevel);
    } else if (!summoned) {
      return Outcome.MISSED;
    }
    cue(at, new FxCue(PickaxesDeclarations.CUE_GLOBE_POP, FxArgs.EMPTY), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.particle(Particles.SOUL, 4, 0, 0.2D, 0, 0.2D, 0.02D));
    return Outcome.INSTANT;
  }

  boolean raise(PlayerRef player, Loc at, int level) {
    TragoulSkeletalServant pack = PairAbility.owned(TragoulSkeletalServant.ID, TragoulSkeletalServant.class);
    int cap = byLevel(getConfig().capByLevel, level);
    int ticks = byLevel(getConfig().durationTicksByLevel, level);
    if (pack == null || !pack.isEnabled() || cap <= 0 || ticks <= 0) {
      return false;
    }
    UUID owner = player.uuid();
    Set<UUID> recruits = raised.computeIfAbsent(owner, ignored -> new HashSet<>());
    // Count this ability's living recruits separately from servants raised with the player's own bones.
    Set<UUID> active = new HashSet<>();
    for (MobRef servant : pack.servants(owner)) {
      if (servant.isValid() && !servant.isDead()) {
        active.add(servant.uuid());
      }
    }
    recruits.retainAll(active);
    if (recruits.size() >= cap) {
      return false;
    }
    MobRef recruit = pack.raiseExtra(player, at, ticks);
    return recruit != null && recruits.add(recruit.uuid());
  }

  @ConfigDescription("Pickaxe kills of undead raise temporary servants and may drop extra Bone Harvest globes.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance of a globe per undead kill at levels 1, 2 and 3.", impact = "Higher values drop more globes.")
    double[] chanceByLevel = {0.25D, 0.35D, 0.5D};

    @ConfigDoc(value = "Servant lifetime at each level in ticks.", impact = "Longer lifetimes keep recruits fighting longer.")
    int[] durationTicksByLevel = {600, 900, 1200};
    @ConfigDoc(value = "Maximum living recruits at each level.", impact = "Zero disables raising without disabling globe drops.")
    int[] capByLevel = {2, 3, 4};

    public Config() {
      cooldownMillisByLevel = new long[]{4_000L, 4_000L, 4_000L};
    }
  }
}
