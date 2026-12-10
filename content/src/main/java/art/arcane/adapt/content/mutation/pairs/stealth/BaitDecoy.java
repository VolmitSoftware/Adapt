package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ai.AdaptGoal;
import art.arcane.adapt.platform.entity.ai.GoalFlag;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Seaborne, third ability: a Shadow Decoy left in water draws guardians and drowned to itself, beams and
 * throws included, for a few seconds, so you can swim past them.
 */
public final class BaitDecoy extends PairAbility<BaitDecoy.Config> {
  /** The bait goal leaves on the mob's next tick: it is found spent while the mob's goal selector is iterating. */
  private static final long LEAVE_DELAY_TICKS = 1L;
  private static final Set<Id> AQUATIC = Set.of(Id.minecraft("guardian"), Id.minecraft("elder_guardian"),
      Id.minecraft("drowned"));

  private final DecoyWatch watch = new DecoyWatch();
  private Subscription decoyKey = Subscription.NONE;
  private final Map<UUID, Bait> baits = new ConcurrentHashMap<>();

  public BaitDecoy(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tropical_fish"));
    requires(PhantomDecoy.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    spotted(e.player());
  }

  @Override
  protected void onRuntimeActivated() {
    decoyKey = DecoyWatch.onKey(this, this::spotted);
  }

  private void spotted(PlayerRef player) {
    if (getActiveLevel(player) <= 0) {
      return;
    }
    EntityRef decoy = watch.spawned(player);
    if (decoy != null && (decoy.isInWater() || decoy.world().blockAt(decoy.location()).isLiquid())) {
      fire(player, null, decoy.location(), false, decoy);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityTargetEvent e) {
    if (!(e.target() instanceof PlayerRef player) || !AQUATIC.contains(e.entity().type())) {
      return;
    }
    Bait bait = baits.get(player.uuid());
    if (bait != null && bait.holds() && bait.decoy() instanceof LivingRef decoy) {
      e.setTarget(decoy);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    watch.forget(e.player().uuid());
    baits.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityRef decoy = context(EntityRef.class);
    if (!(decoy instanceof LivingRef)) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    long hold = byLevel(getConfig().holdMillisByLevel, use.level());
    Bait bait = new Bait(decoy, System.currentTimeMillis() + hold);
    baits.put(player.uuid(), bait);
    draw(player, bait);
    cue(decoy.location().add(0, 1, 0), FxCue.of(StealthDeclarations.cue("decoy_counter")), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.BUBBLE, 10, 0.4D));
    return Outcome.lasting(decoy, (int) (hold / 50L));
  }

  private void draw(PlayerRef player, Bait bait) {
    if (baits.get(player.uuid()) != bait || !bait.holds() || !bait.decoy().isValid()) {
      baits.remove(player.uuid(), bait);
      return;
    }
    LivingRef decoy = (LivingRef) bait.decoy();
    for (EntityRef entity : StealthCore.nearbyEntities(decoy.location(), getConfig().drawRadius,
        (EntityRef candidate) -> candidate instanceof MobRef && AQUATIC.contains(candidate.type()))) {
      MobRef mob = (MobRef) entity;
      AdaptApi.scheduler().runEntity(mob, () -> {
        if (StealthKit.registeredDecoy(decoy)) {
          if (!mob.goals().has(AdaptIds.Goals.BAIT_DECOY)) {
            mob.goals().add(1, new BaitGoal(mob, player.uuid(), bait));
          }
          return;
        }
        LivingRef current = mob.target();
        if (current == null || current.uuid().equals(player.uuid())) {
          mob.setTarget(decoy);
        }
      });
    }
    AdaptApi.scheduler().runAt(decoy.location(), () -> draw(player, bait), getConfig().drawTicks);
  }

  @Override
  public void unregister() {
    decoyKey.cancel();
    watch.clear();
    baits.clear();
    super.unregister();
  }

  /** Turns an aquatic mob onto the baited decoy while the bait holds, then takes itself out. */
  private record BaitGoal(MobRef mob, UUID ownerId, Bait bait) implements AdaptGoal {
    @Override
    public Id key() {
      return AdaptIds.Goals.BAIT_DECOY;
    }

    @Override
    public Set<GoalFlag> flags() {
      return EnumSet.of(GoalFlag.TARGET);
    }

    @Override
    public boolean shouldActivate() {
      if (!bait.holds() || !bait.decoy().isValid()) {
        AdaptApi.scheduler().runEntity(mob, () -> mob.goals().removeAll(AdaptIds.Goals.BAIT_DECOY), LEAVE_DELAY_TICKS);
        return false;
      }
      LivingRef current = mob.target();
      return current == null || current.uuid().equals(ownerId);
    }

    @Override
    public boolean shouldStayActive() {
      LivingRef current = mob.target();
      return bait.holds() && current != null && current.uuid().equals(bait.decoy().uuid());
    }

    @Override
    public void start() {
      if (bait.decoy() instanceof LivingRef decoy) {
        mob.setTarget(decoy);
      }
    }
  }

  private record Bait(EntityRef decoy, long until) {
    boolean holds() {
      return System.currentTimeMillis() <= until;
    }
  }

  @ConfigDescription("A decoy left in water draws guardians and drowned to itself for a few seconds.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the decoy holds the aquatic mobs at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give you more time to swim past.")
    long[] holdMillisByLevel = {3_000L, 5_000L, 8_000L};
    @ConfigDoc(value = "Reach in blocks the decoy draws guardians and drowned from.", impact = "Higher values cover more of a monument.")
    double drawRadius = 24D;
    @ConfigDoc(value = "Ticks between two draws.", impact = "Lower values pull mobs back faster but scan more.")
    int drawTicks = 10;
  }
}
