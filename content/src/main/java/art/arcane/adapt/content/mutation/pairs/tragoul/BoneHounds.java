package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.hunter.HunterBloodTrail;
import art.arcane.adapt.content.adaptation.hunter.HunterWounds;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.minion.ServantOrder;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * TragOul leading Hunter, second ability: your servants near you pick up your Blood Trail. They go after the trailed
 * mob first, and their hits keep its trail fresh.
 */
public final class BoneHounds extends PairAbility<BoneHounds.Config> {
  private static final MarkStyle TRACE = new MarkStyle(new Rgb(150, 24, 24), 0.8F, 1.5F, false, true);
  private static final int TRACE_TICKS = 25;
  /** How long a servant holds to the trailed mob after one scan; the scan runs once a second. */
  private static final long HUNT_MILLIS = 2_000L;

  private final ServantWindows windows = new ServantWindows();

  public BoneHounds(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_foot"));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile learner : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = learner.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> hunt(player));
      }
    }
  }

  private void hunt(PlayerRef player) {
    int level = getActiveLevel(player);
    TragoulSkeletalServant pack = ServantRaises.pack();
    if (level <= 0 || pack == null) {
      return;
    }
    EntityRef prey = prey(player);
    if (!(prey instanceof LivingRef quarry) || quarry.isDead()) {
      return;
    }
    double range = byLevel(getConfig().rangeByLevel, level);
    List<MobRef> hounds = new ArrayList<>();
    List<MobRef> chasers = new ArrayList<>();
    for (MobRef servant : pack.servants(player.uuid())) {
      if (!servant.isValid() || !servant.location().sameWorld(player.location())
          || servant.location().distanceSquared(player.location()) > range * range) {
        continue;
      }
      chasers.add(servant);
      LivingRef target = servant.target();
      if (target == null || !target.uuid().equals(quarry.uuid())) {
        hounds.add(servant);
      }
    }
    trace(player, chasers, quarry);
    keepHunting(pack, chasers, quarry);
    if (hounds.isEmpty()) {
      return;
    }
    if (windows.isOpen(player)) {
      loose(pack, hounds, quarry);
    } else {
      fire(player, null, quarry.location(), false, new Pack(hounds, quarry));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Pack pack = context(Pack.class);
    TragoulSkeletalServant servants = ServantRaises.pack();
    if (pack == null || servants == null) {
      return Outcome.MISSED;
    }
    loose(servants, pack.hounds(), pack.quarry());
    windows.open(use.player(), getConfig().windowTicks);
    return Outcome.lasting(use.player(), getConfig().windowTicks);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void onBite(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof MobRef servant) || !(e.entity() instanceof LivingRef victim) || victim.isDead()) {
      return;
    }
    UUID ownerId = TragoulSkeletalServant.getServantOwnerId(servant);
    PlayerRef owner = ownerId == null ? null : AdaptApi.platform().host().player(ownerId);
    int level = owner == null ? 0 : getActiveLevel(owner);
    EntityRef prey = level <= 0 ? null : prey(owner);
    HunterWounds wounds = owner == null ? null : wounds(owner);
    if (prey != null && wounds != null && prey.uuid().equals(victim.uuid())) {
      wounds.mark(owner, victim, getConfig().renewTicks, byLevel(getConfig().rangeByLevel, level) + 8D,
          getConfig().maxTracked);
    }
  }

  /** Owner-only lines from each servant to the trailed mob, redrawn each scan. */
  private static void trace(PlayerRef player, List<MobRef> chasers, LivingRef quarry) {
    Loc to = quarry.location().add(0D, quarry.height() * 0.5D, 0D);
    for (MobRef hound : chasers) {
      TragoulCues.markLine(TragOulDeclarations.MARK_CHANNEL_HOUNDS, hound.uuid().toString(), player,
          hound.location().add(0D, hound.height() * 0.6D, 0D), to, TRACE, TRACE_TICKS);
    }
  }

  /**
   * Sends the servants after the trailed mob as an order, since a free servant drops every target that is no monster on
   * its own next pulse. A servant told to hold its place or sent after another mob is left to that.
   */
  private static void loose(TragoulSkeletalServant pack, List<MobRef> hounds, LivingRef quarry) {
    for (MobRef hound : hounds) {
      ServantOrder order = pack.order(hound);
      if (order.mode() == ServantOrder.Mode.HOLD || (order.commanded() && !quarry.equals(order.target()))) {
        continue;
      }
      pack.order(hound, order.command(quarry, System.currentTimeMillis() + HUNT_MILLIS));
      AdaptApi.scheduler().runEntity(hound, () -> {
        if (hound.isValid() && quarry.isValid() && !quarry.isDead()) {
          hound.setTarget(quarry);
        }
      });
    }
  }

  /** Renews the order of every servant already on the trail, so it lasts as long as the trail does. */
  private static void keepHunting(TragoulSkeletalServant pack, List<MobRef> chasers, LivingRef quarry) {
    long until = System.currentTimeMillis() + HUNT_MILLIS;
    for (MobRef hound : chasers) {
      ServantOrder order = pack.order(hound);
      if (quarry.equals(order.target())) {
        pack.order(hound, order.command(quarry, until));
      }
    }
  }

  private static @Nullable EntityRef prey(PlayerRef player) {
    StalkersTrail stalker = PairAbility.owned(StalkersTrail.ID, StalkersTrail.class);
    EntityRef prey = stalker == null || !stalker.isEnabled() ? null : stalker.trailedPrey(player);
    if (prey != null) {
      return prey;
    }
    HunterWounds wounds = trailWounds(player);
    return wounds == null ? null : wounds.nearestPrey(player);
  }

  /** The wounds the player's trail lives in: Stalker's Trail when it stands in, else Blood Trail. */
  private static @Nullable HunterWounds wounds(PlayerRef player) {
    StalkersTrail stalker = PairAbility.owned(StalkersTrail.ID, StalkersTrail.class);
    if (stalker != null && stalker.isEnabled() && stalker.getActiveLevel(player) > 0) {
      return stalker.wounds;
    }
    return trailWounds(player);
  }

  private static @Nullable HunterWounds trailWounds(PlayerRef player) {
    HunterBloodTrail trail = PairAbility.owned(HunterBloodTrail.ID, HunterBloodTrail.class);
    return Mutations.workingLevel(trail, player) <= 0 ? null : trail.wounds;
  }

  private record Pack(List<MobRef> hounds, LivingRef quarry) {
  }

  @ConfigDescription("Servants near you hunt the mob your Blood Trail follows, and their hits keep its trail fresh.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from you within which servants pick up the trail, at levels 1, 2 and 3.", impact = "Higher values send servants from further away.")
    double[] rangeByLevel = {20D, 30D, 40D};
    @ConfigDoc(value = "Ticks a servant's hit renews the trail for.", impact = "Higher values keep trails alive longer.")
    long renewTicks = 200L;
    @ConfigDoc(value = "Most trails a renewal keeps tracked.", impact = "Lower values cap the trails kept.")
    int maxTracked = 64;
    @ConfigDoc(value = "Ticks the ability stays active after it fires before its cue may play again.", impact = "Higher values play the cue less often.")
    int windowTicks = 100;
  }
}
