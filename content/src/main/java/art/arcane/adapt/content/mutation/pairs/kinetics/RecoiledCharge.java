package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.field.Anchor;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.AnchorSpec;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation.MeleeContext;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsChargeLance;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.chronos.RecallKit;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import art.arcane.adapt.platform.value.Vec3;
import java.util.Map;
import java.util.UUID;

/** Kinetics leading Chronos, third ability: after a Charge Lance hit, a clock click takes you back to where the charge began. */
public final class RecoiledCharge extends PairAbility<RecoiledCharge.Config> {
  private static final Id CUE_ECHO = Id.adapt("kinetics/charge_echo");
  private static final Id CUE_REWIND = Id.adapt("kinetics/charge_rewind");
  private static final Id CLOCK = Id.minecraft("clock");
  private final Map<UUID, KineticsKit.Run> runs = playerState();
  private final Map<UUID, Loc> starts = playerState();
  private final Map<UUID, Mark> marks = playerState();

  public RecoiledCharge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("compass"));
    requires(KineticsChargeLance.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    if (getActiveLevel(p) <= 0) {
      return;
    }
    KineticsKit.track(runs, e);
    if (KineticsKit.speed(runs, p) < getConfig().minSpeed) {
      starts.put(p.uuid(), e.to());
    } else {
      starts.putIfAbsent(p.uuid(), e.from());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    runs.remove(e.player().uuid());
    starts.remove(e.player().uuid());
    marks.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSpear);
    if (combat == null || KineticsKit.learned(KineticsChargeLance.ID, combat.attacker()) <= 0
        || KineticsKit.speed(runs, combat.attacker()) < getConfig().minSpeed) {
      return;
    }
    Loc start = starts.get(combat.attacker().uuid());
    if (start != null) {
      long window = byLevel(getConfig().windowMillisByLevel, getActiveLevel(combat.attacker()));
      marks.put(combat.attacker().uuid(), new Mark(start, System.currentTimeMillis() + window));
      if (AnchorPort.current().available()) {
        AnchorPort.current().place(start, new AnchorSpec(getId(), combat.attacker().uuid().toString(),
            KineticsKit.cue(CUE_ECHO, this), (int) (window / 50L), false));
      }
    }
  }

  /**
   * Runs before every other clock ability and acts only inside a marked charge's window; a click it takes has its
   * item use denied, which later clock handlers read as taken.
   */
  @Handle(priority = EventPriority.LOWEST)
  public void on(PlayerInteractEvent e) {
    if (e.action().isRightClick() && !RecallKit.clickTaken(e) && e.item() != null && CLOCK.equals(e.item().type())
        && recoil(e.player())) {
      e.setCancelled(true);
    }
  }

  /** Takes the player back to where a marked charge began, inside its window. */
  private boolean recoil(PlayerRef p) {
    if (marks.isEmpty()) {
      return false;
    }
    Mark mark = marks.get(p.uuid());
    return mark != null && mark.until() >= System.currentTimeMillis() && fire(p, null, mark.start(), false, mark);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Mark mark = marks.remove(p.uuid());
    if (mark == null || context(Mark.class) == null || !mark.start().sameWorld(p.location())) {
      return Outcome.MISSED;
    }
    Loc back = mark.start().withRotation(p.location().yaw(), p.location().pitch());
    Vec3 offset = back.position().subtract(p.location().position());
    cue(p.location(), new FxCue(CUE_REWIND, KineticsKit.args(this).number("dx", offset.x()).number("dy", offset.y())
        .number("dz", offset.z()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p, (FxEmitter fx) -> {
        });
    AnchorPort.current().find(getId(), p.uuid().toString()).ifPresent((Anchor anchor) -> anchor.remove());
    if (!MotionPush.blink(p, offset)) {
      p.teleport(back, TeleportCause.PLUGIN);
    }
    return Outcome.INSTANT;
  }

  private record Mark(Loc start, long until) {
  }

  @ConfigDescription("After a Charge Lance hit, a clock click takes you back to where the charge began.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time after the hit the clock still works at levels 1, 2 and 3, in milliseconds.", impact = "Higher values leave longer to recall.")
    long[] windowMillisByLevel = {2_000L, 3_000L, 4_000L};
    @ConfigDoc(value = "Run speed that counts as a charge, in blocks per tick; as Charge Lance counts it.", impact = "Higher values need a faster run.")
    double minSpeed = 0.18D;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
