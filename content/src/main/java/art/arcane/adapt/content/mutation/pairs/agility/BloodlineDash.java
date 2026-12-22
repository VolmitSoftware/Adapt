package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Trag'Oul, first ability: an air dash through creatures drains health from each and heals you for it,
 * and a dash that drained enough of them gives the charge straight back.
 */
public final class BloodlineDash extends PairAbility<BloodlineDash.Config> {
  private static final Id CUE = Id.adapt("agility/bloodline_drain");
  private static final Rgb BLOOD = new Rgb(150, 18, 24);
  private static final long PIP_HOLD_TICKS = 30L;
  private static final Id HEARTBEAT = Id.minecraft("entity.warden.heartbeat");
  private static final double PLAIN_CLEARANCE = 1.5D;
  private final AgilityMoves.DashSpotter dashes = new AgilityMoves.DashSpotter(this, this::watchesDash, this::onDash);
  private final Map<UUID, Long> refilledAt = playerState();

  public BloodlineDash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().drainByLevel, level), 1), 1);
    statLore(v, Format.f(byLevel(getConfig().creaturesByLevel, level)), 2);
    statLore(v, Format.f(byLevel(getConfig().refillAfterByLevel, level)), 3);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerInteractEvent e) {
    dashes.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerInteractEvent e) {
    dashes.after(e);
  }

  private boolean watchesDash(PlayerRef player) {
    return getActiveLevel(player) > 0;
  }

  private void onDash(PlayerRef player) {
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int level = use.level();
    double drain = byLevel(getConfig().drainByLevel, level);
    int[] drained = {0};
    PathSweep.follow(player, getConfig().sweepTicks, getConfig().reach, byLevel(getConfig().creaturesByLevel, level),
        () -> !player.isOnGround(), (LivingRef target) -> {
          if (!(target instanceof MobRef mob) || TargetRules.claimed(mob) || !TargetRules.harmable(this, player, mob)
              || getActiveDamageLevel(player, target) <= 0 || Mutations.farmed(player, target)) {
            return false;
          }
          double before = target.health();
          target.damage(drain, player);
          double taken = Math.min(drain, before - target.health());
          if (taken <= 0D) {
            return false;
          }
          restore(player, taken);
          if (MarkPort.current().renders(player)) {
            MarkPort.current().line(getId().toString(), target.uuid().toString(), player,
                target.location().add(0D, target.height() / 2D, 0D), player.location().add(0D, 0.9D, 0D),
                MarkStyle.outline(BLOOD), getConfig().threadTicks);
          }
          Vec3 toDasher = player.location().position().subtract(target.location().position());
          cue(target.location(), new FxCue(CUE, FxArgs.builder().id("ability", getId()).number("dx", toDasher.x()).number("dy", toDasher.y()).number("dz", toDasher.z()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
            Loc from = target.location().add(0D, 1D, 0D);
            Looks.tetherRig(this, from, shortOf(from, player.location().add(0D, 1D, 0D)), 9, BLOOD, FxKind.AESTHETIC, player);
            if (drained[0] == 0) {
              fx.sound(HEARTBEAT, 0.3F, 1.3F);
            }
          });
          int needed = Math.min(byLevel(getConfig().refillAfterByLevel, level), byLevel(getConfig().creaturesByLevel, level));
          showPips(player, Math.min(++drained[0], needed), needed);
          if (drained[0] == needed) {
            refill(player, level);
          }
          return true;
        });
    return Outcome.INSTANT;
  }

  static void restore(PlayerRef player, double taken) {
    CrimsonTide tide = owned(CrimsonTide.ID, CrimsonTide.class);
    if (tide != null && tide.getActiveLevel(player) > 0) {
      tide.siphon(player, taken, false);
    } else {
      player.heal(taken);
    }
  }

  private void showPips(PlayerRef player, int count, int needed) {
    FxArgs pips = FxArgs.builder().integer(HudWidgets.COUNT, count).integer(HudWidgets.MAX, needed)
        .color(HudWidgets.COLOR, BLOOD).flag(HudWidgets.PULSE, count == needed).build();
    if (ScreenPort.current().hud(player, HudWidgets.PIPS, pips) && count == 1) {
      AdaptApi.scheduler().runEntity(player, () -> ScreenPort.current().clearHud(player, HudWidgets.PIPS),
          getConfig().sweepTicks + PIP_HOLD_TICKS);
    }
  }

  private void refill(PlayerRef player, int level) {
    long now = AgilityMoves.now();
    if (now - refilledAt.getOrDefault(player.uuid(), Long.MIN_VALUE / 2) >= byLevel(getConfig().refillTicksByLevel, level)
        && AgilityMoves.refundAirCharges(player, 1)) {
      refilledAt.put(player.uuid(), now);
    }
  }

  /** The point {@link #PLAIN_CLEARANCE} short of {@code to} along the beam from {@code from}, so a dasher never stands in it. */
  static Loc shortOf(Loc from, Loc to) {
    Vec3 span = to.position().subtract(from.position());
    double length = span.length();
    if (length <= PLAIN_CLEARANCE) {
      return from;
    }
    return from.add(span.multiply((length - PLAIN_CLEARANCE) / length));
  }

  @ConfigDescription("An air dash through creatures drains them to heal you, and a big drain gives the charge back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health drained from each creature at levels 1, 2 and 3.", impact = "Higher values heal more per dash.")
    double[] drainByLevel = {3D, 4.5D, 6D};
    @ConfigDoc(value = "Creatures one dash drains at levels 1, 2 and 3.", impact = "Higher values drain more of a crowd.")
    int[] creaturesByLevel = {3, 4, 5};
    @ConfigDoc(value = "Creatures drained in one dash that give the charge back at levels 1, 2 and 3.", impact = "Lower values refill more easily.")
    int[] refillAfterByLevel = {3, 3, 3};
    @ConfigDoc(value = "Least ticks between two refills at levels 1, 2 and 3.", impact = "Lower values refill more often.")
    long[] refillTicksByLevel = {80L, 80L, 80L};
    @ConfigDoc(value = "Ticks after the dash it still drains creatures.", impact = "Higher values reach further along the dash.")
    int sweepTicks = 10;
    @ConfigDoc(value = "How close a creature must come to be drained, in blocks.", impact = "Higher values drain wider.")
    double reach = 1.4D;
    @ConfigDoc(value = "Ticks a blood thread from a drained creature stays drawn.", impact = "Higher values keep the threads up longer.")
    int threadTicks = 12;
  }
}
