package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Excavation, second ability: Slipstream's run builds faster on sand, gravel, dirt paths and mud, and
 * landing on soft ground while you sprint is cushioned as Soft Fall cushions it.
 */
public final class DuneRunner extends PairAbility<DuneRunner.Config> {
  private static final Id CUE = Id.adapt("agility/dune_plume");
  private static final String SLOT = "dune-runner";
  private final Map<UUID, Long> sampledAt = playerState();
  private final Map<UUID, Boolean> running = playerState();

  public DuneRunner(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sand"));
    requires(Slipstream.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().fasterByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!player.isSprinting()) {
      running.remove(player.uuid());
      return;
    }
    long now = AgilityMoves.now();
    if (!player.isOnGround()
        || now - sampledAt.getOrDefault(player.uuid(), Long.MIN_VALUE / 2) < getConfig().sampleTicks) {
      return;
    }
    int level = getActiveLevel(player);
    Slipstream stream = AgilityMoves.slipstream();
    int streamLevel = AgilityMoves.level(stream, player);
    if (level <= 0 || streamLevel <= 0 || !onSoftGround(player)) {
      return;
    }
    sampledAt.put(player.uuid(), now);
    double bonus = AgilityMoves.runBonus(player);
    double extra = Math.min(stream.getMaximumSpeedBonus(streamLevel) - bonus,
        bonus * byLevel(getConfig().fasterByLevel, level));
    if (extra <= 0.001D) {
      return;
    }
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.MOVEMENT_SPEED, extra,
        AttributeOperation.ADD_MULTIPLIED_TOTAL, getConfig().sampleTicks * 2L);
    if (running.put(player.uuid(), true) == null) {
      fire(player, null, player.location(), false);
    } else {
      plume(player, false);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.cause() != DamageCause.FALL || !(e.entity() instanceof PlayerRef player) || !player.isSprinting()
        || getActiveLevel(player) <= 0 || !onSoftGround(player)) {
      return;
    }
    e.setDamage(e.damage() * (1D - getConfig().cushion));
  }

  @Override
  public Outcome run(BlockUse use) {
    plume(use.player(), true);
    return Outcome.INSTANT;
  }

  private void plume(PlayerRef player, boolean first) {
    Id ground = player.world().blockAt(player.location()).relative(BlockFace.DOWN).type();
    cue(player.location(), new FxCue(CUE, FxArgs.builder().id("ability", getId()).id("block", ground)
        .number("dx", -player.velocity().x()).number("dz", -player.velocity().z()).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> {
          if (first) {
            fx.burst(Particles.CLOUD, 4, 0.3D);
          }
        });
  }

  private static boolean onSoftGround(PlayerRef player) {
    return ExcavationSoftFall.isSoftGround(player.world().blockAt(player.location()).relative(BlockFace.DOWN).type());
  }

  @ConfigDescription("Slipstream's run builds faster on soft ground, and sprinting landings there are cushioned.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much faster the run builds on soft ground at levels 1, 2 and 3, as a share.", impact = "Higher values reach top speed sooner on beaches and deserts.")
    double[] fasterByLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "Share of fall damage taken off a sprinting landing on soft ground.", impact = "Higher values make soft landings safer.")
    double cushion = 0.5D;
    @ConfigDoc(value = "Ticks between ground checks while you sprint.", impact = "Lower values follow the ground closer but cost more.")
    long sampleTicks = 5L;
  }
}
