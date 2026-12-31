package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.api.hold.HoldSpec;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosRoot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Excavation leading Hunter, first ability: a block you dig with a shovel while a hostile is near becomes a pit. The
 * first hostile to step in is held for a moment and starts leaving a glowing blood trail. Each pit watches its own
 * cell a few times a second until it springs or closes.
 */
public final class PitSnare extends PairAbility<PitSnare.Config> {
  private static final Id GLOWING = Id.minecraft("glowing");
  private static final Rgb BLOOD = new Rgb(170, 20, 20);
  private final Map<UUID, AtomicInteger> open = new ConcurrentHashMap<>();

  public PitSnare(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("pointed_dripstone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdTicksByLevel, level) * 50D, 1), 1);
    statLore(v, byLevel(getConfig().pitsByLevel, level), 2);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level > 0 && Digging.shovelDig(e)
        && open.computeIfAbsent(player.uuid(), (UUID id) -> new AtomicInteger()).get() < byLevel(getConfig().pitsByLevel, level)
        && hostileNear(player)) {
      fire(player, null, e.block().location(), false, e.block());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef pit = context(BlockRef.class);
    PlayerRef player = use.player();
    if (pit == null) {
      return Outcome.MISSED;
    }
    AtomicInteger count = open.computeIfAbsent(player.uuid(), (UUID id) -> new AtomicInteger());
    count.incrementAndGet();
    int hold = byLevel(getConfig().holdTicksByLevel, use.level());
    AtomicInteger checks = new AtomicInteger(getConfig().pitTicks / Math.max(1, getConfig().checkTicks));
    AtomicReference<TaskHandle> task = new AtomicReference<>();
    Box cell = new Box(pit.x(), pit.y(), pit.z(), pit.x() + 1D, pit.y() + 1.5D, pit.z() + 1D);
    AdaptApi.scheduler().runAt(pit.location(), () -> arm(pit), 1L);
    task.set(AdaptApi.scheduler().repeatAt(pit.location(), () -> {
      LivingRef caught = caught(player, pit, cell);
      if (caught != null) {
        if (!sink(caught, pit, hold)) {
          ChronosRoot.root(caught, hold, 6);
        }
        if (!ExcavationFidelity.outline(getId().toString(), player, caught, BLOOD, getConfig().trailTicks)) {
          caught.addEffect(EffectInstance.of(GLOWING, getConfig().trailTicks, 0).withParticles(false));
        }
        spring(pit, hold);
        ExcavationFidelity.cue(this, pit.center(), "pit_snare", FxArgs.EMPTY, FxPriority.COMBAT, FxKind.AESTHETIC, player,
            (FxEmitter emitter) -> emitter.particle(Particles.DAMAGE_INDICATOR, 6, 0, 0.5D, 0, 0.3D, 0.02D));
      }
      if (caught != null || checks.decrementAndGet() <= 0) {
        if (caught == null && HunterFidelity.SNARE.is(pit)) {
          HunterFidelity.SNARE.remove(pit);
        }
        count.decrementAndGet();
        TaskHandle handle = task.get();
        if (handle != null) {
          handle.cancel();
        }
      }
    }, getConfig().checkTicks, getConfig().checkTicks));
    return Outcome.INSTANT;
  }

  /** Lays the registered snare in the open pit where content is registered; the pit works the same without it. */
  private void arm(BlockRef pit) {
    if (HunterFidelity.registered() && pit.isAir()) {
      HunterFidelity.SNARE.place(pit, getConfig().pitTicks);
    }
  }

  /** Shuts the pit's snare on the catch and clears it once the hold ends. */
  private static void spring(BlockRef pit, int hold) {
    if (!HunterFidelity.SNARE.is(pit)) {
      return;
    }
    HunterFidelity.SNARE.setState(pit, "sprung", 1);
    AdaptApi.scheduler().runAt(pit.location(), () -> {
      if (HunterFidelity.SNARE.is(pit)) {
        HunterFidelity.SNARE.remove(pit);
      }
    }, Math.max(1, hold));
  }

  /** Holds the caught mob sunk to the waist in the pit for {@code ticks}, where real holds exist. */
  private static boolean sink(LivingRef caught, BlockRef pit, int ticks) {
    HoldPort holds = HoldPort.current();
    if (!holds.available()) {
      return false;
    }
    Loc waist = new Loc(pit.world(), pit.x() + 0.5D, pit.y() - caught.height() * 0.45D, pit.z() + 0.5D);
    return holds.beginFixed(caught, waist, HoldSpec.builder(Double.MAX_VALUE)
        .breakFree(HoldSpec.BreakFree.NEVER)
        .targetMayAct()
        .maxTicks(Math.max(1, ticks))
        .build()).isPresent();
  }

  private LivingRef caught(PlayerRef owner, BlockRef pit, Box cell) {
    for (EntityRef entity : pit.world().entitiesIn(cell, (EntityRef candidate) -> candidate instanceof LivingRef)) {
      if (entity instanceof LivingRef living && Digging.hostile(living) && canDamageTarget(owner, living)) {
        return living;
      }
    }
    return null;
  }

  private boolean hostileNear(PlayerRef player) {
    double radius = getConfig().hostileRadius;
    for (EntityRef entity : player.world().nearbyEntities(player.location().position(), radius, radius, radius)) {
      if (entity instanceof LivingRef living && Digging.hostile(living)) {
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("Shovel digs with a hostile near become pits that hold the first hostile to step in.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks a caught hostile is held at levels 1, 2 and 3.", impact = "Higher values hold it longer.")
    int[] holdTicksByLevel = {50, 80, 120};
    @ConfigDoc(value = "Most open pits at once at levels 1, 2 and 3.", impact = "Higher values let you dig more traps.")
    int[] pitsByLevel = {2, 4, 6};
    @ConfigDoc(value = "Blocks around you a hostile must be within for a dig to make a pit.", impact = "Higher values make pits from farther fights.")
    double hostileRadius = 12D;
    @ConfigDoc(value = "Ticks a pit stays open before it closes unsprung.", impact = "Higher values keep traps waiting longer.")
    int pitTicks = 1200;
    @ConfigDoc(value = "Ticks between checks of a pit's cell.", impact = "Lower values spring sooner at a small cost.")
    int checkTicks = 5;
    @ConfigDoc(value = "Ticks the caught hostile glows as its blood trail.", impact = "Higher values keep it marked longer.")
    int trailTicks = 200;
  }
}
