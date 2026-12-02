package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasisField;
import art.arcane.adapt.content.adaptation.chronos.ChronosTime;
import art.arcane.adapt.content.adaptation.chronos.TemporalFreezeRegistry;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFinds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Chronos leading Excavation, third ability: a shovel dig in grave soil can disturb a grave, and what rises from it is
 * held in time for a moment. Grave Digger is fused away once both lines are mutated, so the ability digs its own graves.
 */
public final class StalledGraves extends PairAbility<StalledGraves.Config> {
  private static final Id CUE = Id.adapt("chronos/stalled_graves");

  private static final DataKey<Byte> GRAVE_MOB = DataKey.adapt("excavation_grave_mob", DataCodecs.BYTE);
  private static final Id ZOMBIE = Id.minecraft("zombie");
  private static final Id SKELETON = Id.minecraft("skeleton");
  private static final int HOLD_SLOWNESS = 6;
  private static final int HOLD_JUMP_LOCK = -6;

  public StalledGraves(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rotten_flesh"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(getConfig().graveChance, 1), 1);
    statLore(v, Format.duration(byLevel(getConfig().heldTicksByLevel, level) * 50D, 1), 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (!ExcavationFinds.isGraveSoil(e.block().type()) || !ItemKinds.isShovel(player.inventory().mainHand())
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.block().location(), Mutations.farmed(e.block()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockBreakEvent e = context(BlockBreakEvent.class);
    ThreadLocalRandom random = ThreadLocalRandom.current();
    if (e == null || random.nextDouble() >= getConfig().graveChance) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Loc spawnAt = e.block().location().add(0.5D, 0D, 0.5D);
    EntityRef risen = spawnAt.world().spawn(random.nextBoolean() ? ZOMBIE : SKELETON, spawnAt,
        (EntityRef spawned) -> spawned.data().set(GRAVE_MOB, (byte) 1));
    if (!(risen instanceof LivingRef living)) {
      return Outcome.MISSED;
    }
    int heldTicks = byLevel(getConfig().heldTicksByLevel, use.level());
    hold(player, living, heldTicks);
    cue(spawnAt.add(0D, 1D, 0D), FxCue.of(CUE), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> {
      cueFx.particle(Particles.SOUL, 6, 0D, 0.6D, 0D, 0.3D, 0.01D);
      ChronosCues.marksRig(this, spawnAt, FxKind.AESTHETIC, player, 1.2D, 0.7D);
    });
    return Outcome.lasting(living, heldTicks);
  }

  /** Stills the risen mob, then lets it loose on the digger once the hold runs out. */
  void hold(PlayerRef player, LivingRef living, int heldTicks) {
    if (ChronosTime.freeze(living, heldTicks)) {
      living.teleport(living.location().add(0D, -0.9D, 0D), TeleportCause.PLUGIN);
      ChronosFidelity.accent(this, living, ChronosCues.ROOT, FxArgs.EMPTY, player);
      AdaptApi.scheduler().runEntity(living, () -> {
        ChronosTime.release(living);
        if (!living.isDead()) {
          living.teleport(living.location().add(0D, 0.9D, 0D), TeleportCause.PLUGIN);
          if (living instanceof MobRef mob && player.isOnline()) {
            mob.setTarget(player);
          }
        }
      }, heldTicks);
      return;
    }
    TemporalFreezeRegistry.Lease lease = TemporalFreezeRegistry.acquire(living);
    living.setAi(false);
    ChronosStasisField.applyStasis(this, living, HOLD_SLOWNESS, HOLD_JUMP_LOCK, heldTicks);
    AdaptApi.scheduler().runEntity(living, () -> {
      TemporalFreezeRegistry.release(living, lease, null);
      if (living instanceof MobRef mob && player.isOnline() && !living.isDead()) {
        mob.setTarget(player);
      }
    }, heldTicks, () -> TemporalFreezeRegistry.forget(living.uuid()));
  }

  @ConfigDescription("Shovel digs in grave soil can raise a grave mob that comes up held in time.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a shovel dig in grave soil disturbs a grave.", impact = "Higher values raise graves more often.")
    double graveChance = 0.01D;
    @ConfigDoc(value = "Ticks a risen mob is held at levels 1, 2 and 3.", impact = "Higher values give more free hits.")
    int[] heldTicksByLevel = {80, 120, 160};

    public Config() {
      cooldownMillisByLevel = new long[]{45_000L, 45_000L, 45_000L};
    }
  }
}
